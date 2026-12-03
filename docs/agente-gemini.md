# Agente Gemini

`perseus agent PROJETO "PEDIDO"` pede ao Gemini para realizar uma tarefa num projeto. O Gemini
**não executa nada**: só pode pedir uma das 7 ferramentas do Perseus, que valida o pedido e o
executa com código Java fixo.

## Free Tier: sem custos

Requisito do projeto: não gastar dinheiro com APIs. O Perseus garante-o em duas camadas:

1. **Chave de um projeto sem faturação.** A chave é criada no Google AI Studio sem ativar
   faturação. Um projeto sem conta de faturação fica sempre no Free Tier: modelos pagos respondem
   com erro e nunca há cobrança. **Esta é a proteção principal: nunca ativem a faturação.**
2. **Lista de modelos do Free Tier no código** (`GeminiSettings.FREE_TIER_MODELS`, verificada na
   página de preços oficial em 2026-12-02):

   | Modelo | |
   |---|---|
   | `gemini-3.8-flash` | omissão (decisão do grupo) |
   | `gemini-4-hydrogen` | |
   | `gemini-3.6-flash` | |
   | `gemini-3.5-flash-lite` | |
   | `gemini-3.1-flash-lite` | |
   | `gemini-2.5-flash-lite` | |

   `GEMINI_MODEL` com outro modelo (por exemplo `gemini-4-carbon`, que não tem Free Tier) é
   recusado **antes de qualquer pedido**. O Perseus **nunca muda de modelo sozinho**.

### Quota

O Free Tier tem limites de pedidos por minuto e por dia. Quando a API responde **429
(RESOURCE_EXHAUSTED)**:

- o agente **pára imediatamente** (o pedido não é repetido);
- não muda de modelo nem ativa faturação;
- mostra a mensagem da API e sai com o código **4**.

Para gastar menos quota: no máximo **15 pedidos** por execução, resultados das ferramentas
cortados a 20 000 caracteres, e as instruções pedem ao Gemini para não repetir leituras.

Um **503** ("high demand") é um problema temporário da Google: o Perseus mostra a mensagem e pára;
pode-se repetir mais tarde ou escolher manualmente outro modelo da lista com `GEMINI_MODEL`.

### Privacidade

O pedido, as instruções e o conteúdo dos ficheiros que o Gemini lê são enviados à Google. **No
Free Tier, a Google pode usar estes dados para melhorar os seus produtos** (no plano pago não).
O Perseus avisa disto em cada execução. Por isso:

- o agente nunca lê ficheiros `.env` nem as pastas `.git`, `target` e `.perseus`;
- os pedidos usam `store: false`: a Google não guarda a conversa para pedidos seguintes (sem isto,
  no Free Tier as interações ficam guardadas 1 dia);
- não usem o agente em código confidencial.

## Chave da API

Lida **só** de variáveis de ambiente: `GOOGLE_API_KEY` ou `GEMINI_API_KEY` (por esta ordem, como
nos SDKs da Google). Nunca é escrita em ficheiros do Perseus, em logs ou no Git, e nunca é
mostrada (`doctor` diz apenas em que variável está; o `toString` da configuração esconde-a).

Para não a escrever em cada terminal, o lançador `./perseus` lê um ficheiro `.env` local:

```bash
cp .env.example .env && chmod 600 .env     # e editar a chave
```

- o `.env` está no `.gitignore`: um `git pull`/`push` nunca o transfere;
- o lançador **não executa** o `.env` (não faz `source`): lê só `GEMINI_API_KEY`,
  `GOOGLE_API_KEY` e `GEMINI_MODEL` e ignora tudo o resto;
- uma variável já definida no terminal tem prioridade;
- se o ficheiro puder ser lido por outros utilizadores, o lançador avisa (`chmod 600`).

Sem chave, `perseus agent` explica como a configurar e sai com código 2, sem fazer pedidos. Os
outros comandos funcionam sem chave.

## Ligação à API

`GeminiClient` usa o `java.net.http` do JDK e a **Interactions API** (`POST
https://generativelanguage.googleapis.com/v1/interactions`, versão estável), a API recomendada
pela Google; a antiga `generateContent` está marcada como legacy.

- A chave vai no cabeçalho `x-goog-api-key`, nunca no URL (os URLs aparecem em logs de proxies).
- Sem redirecionamentos; tempo limite de 20 s para ligar e 180 s por pedido.
- Os erros são traduzidos: 429 → quota; 400 `API_KEY_INVALID`/401/403 → chave inválida; 402 →
  pagamento pedido (nunca ativado); 404 → modelo; 5xx → tentar mais tarde. Mensagens longas da API
  são cortadas e a chave é removida delas.

Porque não o SDK oficial (`google-genai`): traz cerca de 15 bibliotecas indiretas (Guava, Kotlin,
OkHttp, Protobuf, Google Auth…), e com REST cada campo enviado está no nosso código e pode ser
explicado. A única dependência acrescentada foi a Gson (JSON).

## O ciclo de function calling

```
1. Pedido: instruções (prompts/gemini-system.md) + pedido do utilizador + declarações das 7 ferramentas
2. Resposta do Gemini:
     só texto            → resposta final, fim
     function_call(s)    → o Perseus valida e executa cada uma
3. Novo pedido com o histórico completo: passos do modelo (sem alterações) + function_result(s)
4. Repete até à resposta final, a um erro ou a 15 pedidos
```

- **Manual, por desenho:** a API REST não executa funções; devolve pedidos `function_call` com um
  `id`, e o Perseus responde com `function_result` com o mesmo `call_id`.
- **Sem estado no servidor** (`store: false`): o Perseus reenvia o histórico em cada pedido. Os
  passos do modelo são reenviados exatamente como chegaram (os passos `thought` têm uma assinatura
  que a API valida).
- **Erros das ferramentas voltam para o modelo** (ferramenta desconhecida, argumento inválido,
  escrita recusada) com `is_error: true`, para ele poder corrigir ou explicar.

## As 7 ferramentas

| Ferramenta | O que faz | Limites e proteções |
|---|---|---|
| `list_files` | Lista ficheiros e pastas | Ignora `.git`, `target`, `.perseus`; não segue links; até 300 entradas, profundidade 8 |
| `read_file` | Lê um ficheiro | PathGuard; até 100 KB; só texto UTF-8; nunca `.env` |
| `write_file` | Cria ou substitui um ficheiro | PathGuard; até 100 000 caracteres; **diff + autorização explícita**; escrita com `NOFOLLOW_LINKS` |
| `run_tests` | `mvn clean test` | Só em Docker, com as proteções do contentor |
| `run_checks` | `mvn clean verify` (o mesmo que `perseus check`) | Só em Docker |
| `git_status` | `git status --short --branch` | Comando fixo, só leitura |
| `git_diff` | `git diff [-- caminho]` | `--no-ext-diff --no-textconv`: o git não executa programas configurados |

Não existe nenhuma ferramenta de shell nem de commit: **o Gemini não executa comandos arbitrários
e não faz commits** (decisão do grupo; os commits são sempre do utilizador). Todos os argumentos
são validados: tipo, argumentos obrigatórios, e **argumentos desconhecidos são recusados**.

### Autorização explícita

Antes de cada `write_file`, o utilizador vê as diferenças e decide:

```
O Gemini quer alterar o ficheiro src/main/java/com/example/demo/App.java:
  (7 linhas sem alterações)
+
+     /**
+      * Soma dois números inteiros.
...
  (1 linhas sem alterações)
Autorizar? [s/N]
```

Só `s` ou `sim` autorizam; Enter ou qualquer outra resposta recusam. Sem terminal interativo
(scripts, CI), todas as escritas são recusadas.

### PathGuard: acesso limitado ao projeto

Cada caminho pedido pelo Gemini tem de:

1. ser **relativo** (`/etc/passwd` e `~/…` são recusados);
2. depois de normalizado, ficar **dentro da pasta do projeto** (bloqueia `../`);
3. não passar por nenhum **link simbólico**, verificado componente a componente (um link podia
   apontar para fora do projeto);
4. não estar em `.git` (um hook escrito pelo Gemini correria no próximo commit do utilizador, fora
   do Docker), `.perseus` (logs) ou `target` (gerado pelo Maven);
5. não ser um ficheiro de segredos (`.env`, `.env.local`…; `.env.example` é permitido).

A pasta do projeto é resolvida para o caminho real no início; antes de escrever, o caminho é
validado de novo, depois de criar as pastas intermédias.

## Instruções de sistema: `prompts/gemini-system.md`

Lidas do disco **em cada execução** (`PerseusHome.systemPrompt()`) e enviadas no campo
`system_instruction`. Alterar o ficheiro muda o comportamento sem recompilar. Definem o papel
(assistente de um projeto Java 21/Maven, respostas em português), o método de trabalho (ler antes
de alterar, correr `run_tests` depois de alterar e `run_checks` no fim, não desativar verificações
nem baixar limiares), os limites (sem commits, sem segredos) e o formato da resposta final.

As instruções **orientam** o modelo, mas a segurança não depende delas: mesmo que o Gemini as
ignore, as ferramentas continuam limitadas pelo código.

## Registo da sessão

Cada execução cria `<projeto>/.perseus/logs/agent-<data-hora>.log` com o pedido, cada ferramenta
pedida e os argumentos, os resultados, os erros e a resposta final. A chave nunca chega ao log. A
pasta `.perseus/` está no `.gitignore` do template e da harness (decisão do grupo: os logs não vão
para o Git). Se o log não puder ser escrito, o agente continua e avisa no fim.

## Testes sem chave

Os testes usam `FakeModel` (respostas pré-definidas) e um transporte HTTP simulado, incluindo
respostas de erro reais copiadas da API. A CI nunca precisa de uma chave. Além disso, o grupo
testou o agente com uma chave real do Free Tier: leitura do projeto, escrita com autorização
(aceite e recusada) e `run_checks`.

## Exemplo real

Pedido: *"acrescenta à classe App um método soma(int a, int b) com Javadoc e um teste, e no fim
corre run_checks"*. O Gemini fez 9 pedidos em cerca de 2,5 minutos: `list_files`, dois
`read_file`, `write_file` (autorizado), `run_tests`, `write_file` do teste (autorizado),
`run_tests`, `run_checks` e a resposta final.

Este teste revelou que o Gemini escreveu `@primeiro` em vez de `@param a` no Javadoc e que nenhuma
verificação o detetou. Resultado: foi acrescentada a regra `JavadocMethod` ao Checkstyle e as
instruções foram corrigidas. **A harness só garante o que verifica**, e por isso cada alteração
passa pela revisão do utilizador.
