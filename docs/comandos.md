# Comandos do Perseus

Todos os comandos correm através do lançador `./perseus` (que define `PERSEUS_HOME`, a pasta onde
estão `template/`, `docker/` e `prompts/`). `./perseus <comando> --help` mostra a ajuda de cada um.

| Comando | Para quê | Precisa de Docker | Precisa de chave |
|---|---|---|---|
| `perseus new` | Criar um projeto a partir do template | Não | Não |
| `perseus check` | Verificar a qualidade de um projeto | **Sim** | Não |
| `perseus doctor` | Diagnosticar o ambiente | Não (mas verifica-o) | Não |
| `perseus agent` | Pedir uma tarefa ao Gemini | Só se o Gemini pedir testes/verificações | **Sim** |
| `perseus` (sem argumentos) | Terminal interativo | — | — |

## Terminal interativo

```
$ ./perseus
perseus 1.0.0. Escreve 'help' para ver os comandos e 'exit' ou 'q' para sair.
perseus> new --name Demo
perseus> check workspace/Demo
perseus> q
```

Aceita os mesmos comandos, sem o prefixo `perseus`. Os argumentos com espaços vão entre aspas
(`agent workspace/Demo "explica o projeto"`).

| Tecla / palavra | Efeito |
|---|---|
| ↑ / ↓ | Percorre os comandos já escritos nesta sessão |
| ← / → | Move o cursor para corrigir a linha |
| Ctrl+C | Apaga a linha que se está a escrever (durante um comando, interrompe o Perseus) |
| `exit` ou `q` (ou Ctrl+D) | Sai do terminal interativo |

O histórico fica só em memória e desaparece ao sair: não é gravado em disco, porque os pedidos ao
agente podem conter informação do projeto. A edição de linha usa a biblioteca JLine e só existe
num terminal real; em scripts (entrada redirecionada) as linhas são lidas tal como chegam. As variáveis de
ambiente (chave, modelo) têm de estar definidas **antes** de abrir o terminal interativo (ou no
`.env`).

## `perseus new`

```
perseus new --name NOME [--group-id GROUP_ID] [--dir PASTA]
```

| Opção | Omissão | Regras |
|---|---|---|
| `--name` | (obrigatória) | Começa por letra; letras, dígitos, `_` e `-`; até 50 caracteres. É o nome da pasta criada |
| `--group-id` | `com.example` | Segmentos Java válidos em minúsculas, sem palavras reservadas (ex.: `pt.fc.grupo1`) |
| `--dir` | `workspace` | Pasta onde o projeto é criado (relativa à pasta atual) |

Exemplo: `perseus new --name Loja-Online --group-id pt.fc.grupo1` cria
`workspace/Loja-Online` com `artifactId` `loja-online` e pacote `pt.fc.grupo1.lojaonline`.

O que faz:

1. Copia o template (sem `target/`; recusa links simbólicos), mudando o `groupId`, `artifactId`
   e o pacote das classes de exemplo.
2. Corre `git init --initial-branch=main` no projeto.
3. **Pergunta** se deve fazer o commit inicial (`chore: projeto gerado pelo Perseus`). A resposta
   por omissão é "não". Sem terminal interativo (scripts, CI) nunca faz o commit e mostra o
   comando para o fazer à mão.

Se a criação falhar a meio, a pasta parcial é apagada.

| Código | Significado |
|---|---|
| 0 | Projeto criado (mesmo que o git tenha falhado: é mostrado um aviso) |
| 1 | A pasta já existe ou não foi possível copiar o template |
| 2 | Opções inválidas (por exemplo nome com espaços) |

## `perseus check`

```
perseus check PROJETO
```

Corre `mvn clean verify` **dentro de Docker** e mostra uma secção por ferramenta: Checkstyle,
testes JUnit, cobertura JaCoCo e SpotBugs. Mostra **todos** os problemas de uma vez (o Maven não
pára na primeira falha) e, para cada um, o ficheiro e a linha. Na primeira execução constrói a
imagem `perseus-runner` e descarrega as dependências (cerca de 1–2 minutos); depois cerca de 50 s.

| Código | Significado |
|---|---|
| 0 | Passou: o Maven terminou bem e nenhuma verificação falhou |
| 1 | Falhou: pelo menos uma verificação falhou, o build falhou ou excedeu 15 minutos |
| 2 | A pasta não existe ou não tem `pom.xml` |
| 3 | Problema com o Docker (não instalado, serviço parado, Dockerfile em falta, imagem não construída) |

Detalhes em [docker-e-qualidade.md](docker-e-qualidade.md).

## `perseus doctor`

Diagnostica o ambiente **sem fazer pedidos ao Gemini** e sem mostrar a chave:

```
[OK]     Java 21
[OK]     git version 2.53.0
[OK]     Template em /…/perseus/template
[OK]     Docker 29.1.3 (serviço a correr)
[AVISO]  Imagem perseus-runner:1167f6b1112a ainda não existe; é construída no primeiro 'perseus check'.
[OK]     Instruções do agente (prompts/gemini-system.md)
[AVISO]  Chave da Gemini API não definida (GOOGLE_API_KEY ou GEMINI_API_KEY): 'new', 'check' e 'doctor' funcionam; 'agent' não.
[OK]     Modelo gemini-3.8-flash (Free Tier)
Tudo pronto: 'new' e 'check' podem ser usados.
```

- `[FALTA]`: falta algo essencial para `new` ou `check` (Java ≥ 21, Git, template, Dockerfile,
  Docker a correr). Código de saída 1.
- `[AVISO]`: não impede `new`/`check` (imagem ainda por construir, chave ou modelo do agente).
  Código de saída 0.

## `perseus agent`

```
perseus agent PROJETO "PEDIDO"
```

Pede ao Gemini para realizar uma tarefa no projeto. O Gemini só pode usar as ferramentas do
Perseus (listar, ler e escrever ficheiros, correr testes e verificações em Docker, `git status` e
`git diff`). **Cada escrita mostra as diferenças e só é feita se o utilizador responder `s`.**
Sem terminal interativo as escritas são sempre recusadas. O Gemini nunca faz commits.

```
» Gemini gemini-3.8-flash (Free Tier) a trabalhar em /…/workspace/Demo
» Registo da sessão: .perseus/logs/agent-20261202-153759.log
» Gemini pediu read_file {"path":"src/main/java/com/example/demo/App.java"}
» Gemini pediu write_file {"content":"...","path":"src/main/java/com/example/demo/App.java"}

O Gemini quer alterar o ficheiro src/main/java/com/example/demo/App.java:
  (7 linhas sem alterações)
+     /**
+      * Soma dois números inteiros.
...
Autorizar? [s/N]
```

| Variável | Uso |
|---|---|
| `GOOGLE_API_KEY` ou `GEMINI_API_KEY` | Chave da Gemini API (obrigatória; `GOOGLE_API_KEY` tem prioridade) |
| `GEMINI_MODEL` | Modelo (opcional; omissão `gemini-3.8-flash`; só modelos do Free Tier) |

| Código | Significado |
|---|---|
| 0 | O Gemini terminou a tarefa |
| 1 | Erro da API, de rede, ou o limite de 15 pedidos foi atingido |
| 2 | Chave não configurada, modelo fora do Free Tier, pasta sem `pom.xml` ou pedido vazio |
| 4 | Quota gratuita atingida: o Perseus parou os pedidos |

Detalhes em [agente-gemini.md](agente-gemini.md).
