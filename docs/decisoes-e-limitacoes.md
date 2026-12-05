# Decisões, limitações e uso de IA

## Decisões do grupo

| # | Decisão | Alternativas consideradas | Porquê |
|---|---|---|---|
| 1 | CLI chamada `perseus`, com comandos (`new`, `check`, `doctor`, `agent`) e terminal interativo | `harness` | Nome próprio do projeto; o terminal interativo facilita demonstrações |

| 2 | Java 21 + Maven Wrapper 3.9.9; picocli para a CLI | Gradle; parsing manual | Requisito do enunciado (Java); o wrapper evita instalar Maven; picocli dá ajuda, validação e códigos de saída |

| 3 | Template separado (`template/`), projeto Maven normal com valores concretos | Template com marcadores (`${...}`) | O template compila e é testado na CI tal como está; não se mistura com o código da harness |

| 4 | `perseus new` **pergunta** se faz o commit inicial (omissão "não"; nunca sem terminal) | Commit automático; nunca fazer commit | Não criar commits sem aprovação; dar a escolha ao utilizador |

| 5 | Verificações: Checkstyle, JUnit 5, JaCoCo (60%/50%), **SpotBugs** e Enforcer | Só Checkstyle e testes | SpotBugs foi mantido e explicado: deteta erros de comportamento que o Checkstyle não vê |

| 6 | Checkstyle `JavadocMethod` na API pública | Sem regras de Javadoc | Num teste real o Gemini escreveu tags de Javadoc inválidas que nenhuma verificação apanhou |

| 7 | **Maven só em Docker** (sem opção `--local`) | Maven local como alternativa |

| 8 | Imagem própria fixada por digest, utilizador sem privilégios, contentor com `--cap-drop ALL`, `--read-only` e limites | Imagem oficial tal como está | Reprodutibilidade e isolamento do código dos testes (ver [docker-e-qualidade.md](docker-e-qualidade.md)) |

| 9 | `check` em modo diagnóstico (todas as ferramentas correm) | `mvn verify` normal | Mostrar todos os problemas de uma vez, por ferramenta, com ficheiro e linha |

| 10 | `perseus doctor` | Só mensagens de erro em cada comando | Diagnóstico rápido do ambiente, sem gastar quota do Gemini |

| 11 | Agente Gemini **só no Free Tier**; modelo por omissão `gemini-3.8-flash`, configurável com `GEMINI_MODEL` dentro de uma lista do Free Tier | Modelos pagos; mudar de modelo automaticamente | Requisito: sem custos. Nunca mudar de modelo sozinho |

| 12 | REST (`java.net.http`) + Gson em vez do SDK `google-genai` | SDK oficial | Uma dependência em vez de ~15; cada campo enviado é visível e explicável; a versão do SDK estava no limite de antiguidade |

| 13 | Interactions API `v1` com `store: false` | `generateContent` (legacy) | API recomendada pela Google; a conversa não fica guardada no servidor |

| 14 | O Gemini **não faz commits** nem executa comandos; 7 ferramentas fixas | Ferramenta de shell ou de commit | Requisitos de segurança: nenhuma execução arbitrária; commits só pelo utilizador |

| 15 | Autorização explícita (com diff) para cada escrita | Escrever e mostrar depois | Requisito: autorização para operações destrutivas; o utilizador revê antes |

| 16 | Logs do agente em `.perseus/logs`, fora do Git | Logs no repositório | Rastreabilidade local sem poluir o histórico |

| 17 | Chave só por variável de ambiente; `.env` local lido pelo lançador (sem o executar) | Chave em ficheiro de configuração do Perseus | Requisito: credenciais fora do código e do Git; conveniência sem risco |

| 18 | JUnit 5 (5.11.3) na harness e no template; Dependabot ignora versões principais | JUnit 6 | Coerência entre harness e template; mudanças principais são decisão do grupo |

| 19 | PRs com "Create a merge commit", branches mantidos, histórico nunca reescrito | Squash; apagar branches | O enunciado pede o histórico completo com branches; cada commit fica rastreável |

| 20 | CD por tag `v*` que publica uma Release | Sem CD; deploy automático | A ferramenta é distribuída a utilizadores, não instalada num servidor |
| 21 | Setas e histórico no terminal interativo com a **JLine 4.7.0** | Implementar à mão; `rlwrap` | O Java não lê teclas como ↑ sem pôr o terminal em modo "raw", o que exige código nativo ou o comando `stty`; a JLine é a biblioteca padrão para isto (usada pelo Maven), sem outras dependências além dos seus 3 módulos. Versão 4.7.0 e não 4.7.1, que tinha menos de duas semanas |
| 22 | Ajuda (`help`, `-h`, `-V`) toda em português | Manter os textos do picocli em inglês | Coerência com o resto da interface. Os textos gerados pelo picocli são traduzidos em `Ajuda.properties`; o `help` é um comando próprio porque o do picocli tem o parâmetro `COMMAND` fixo em inglês |

## Limitações conhecidas

### Docker e `check`
- Cada `check` demora cerca de 50 s (arranque da JVM no contentor e SpotBugs em esforço máximo);
  o primeiro demora cerca de 80 s e precisa de internet.
- O contentor tem **acesso à rede** (o Maven descarrega dependências), por isso o código dos
  testes também tem. Desligar a rede exigiria ter todas as dependências pré-carregadas.
- Pertencer ao grupo `docker` dá, na prática, poderes de root na máquina: é uma característica do
  Docker, não do Perseus.
- O alvo é **Linux** (incluindo a CI). Em sistemas sem dono Unix da pasta (Windows) o contentor
  usa o utilizador da imagem e pode haver problemas de permissões; não foi testado.
- Caminhos de projeto com vírgulas são recusados (sintaxe do `--mount`).
- O tempo limite de 15 minutos não é configurável.
- O Docker pode mostrar o aviso "legacy builder is deprecated" ao construir a imagem; não afeta o
  resultado.

### Agente
- Uma tarefa por execução: não há conversa contínua entre execuções.
- `write_file` substitui o ficheiro inteiro: ficheiros grandes gastam mais tokens.
- `git_diff` não mostra ficheiros novos ainda não adicionados ao Git.
- A lista de modelos do Free Tier foi verificada em 2026-12-02; se a Google mudar o Free Tier, a
  lista tem de ser atualizada no código.
- Um 503 (modelo sobrecarregado) não é repetido automaticamente.
- As instruções de sistema orientam o modelo mas não garantem qualidade: o Gemini pode escrever
  código que passa nas verificações e está errado. Cada escrita deve ser revista.
- No Free Tier os dados enviados podem ser usados pela Google.

### Geral
- O histórico do terminal interativo não é guardado entre sessões (decisão de privacidade).
- As mensagens de erro de uso geradas pelo picocli (por exemplo "Unmatched argument", "Missing
  required option") continuam em inglês; a ajuda está toda em português.
- Depois de um `git pull` é preciso recompilar (`./mvnw -q package -DskipTests`): o lançador corre
  o jar de `target/`, que não está no Git.
- `perseus new` cria apenas projetos a partir do template incluído (Java 21, Maven).

## Uso de IA no desenvolvimento

O professor autorizou o uso de IA no projeto. Usámos duas ferramentas com papéis diferentes:

| | Claude Code (Anthropic) | Gemini (Google) |
|---|---|---|
| Papel | **Ferramenta de desenvolvimento** usada pelo grupo para escrever o Perseus | **Parte da solução**: o agente integrado no Perseus (`perseus agent`) |
| Onde | Na nossa máquina, durante o desenvolvimento | Chamado pelo Perseus, através da Gemini API (Free Tier) |
| Custo | — | Nenhum: só Free Tier |

### Como trabalhámos com o Claude Code

- O trabalho foi dividido em **7 etapas**. Em cada uma, o Claude Code propunha a solução, o grupo
  discutia e tomava as decisões (as da tabela acima), e só depois avançava para a etapa seguinte.
- No fim de cada etapa, o Claude Code apresentava um relatório: ficheiros, justificação técnica,
  comandos de teste realmente executados e os seus resultados, problemas encontrados e alterações
  no Git.
- **Nenhum commit foi feito sem aprovação do grupo.** Os commits foram propostos, aprovados e
  verificados um a um (cada commit compila e passa os testes sozinho). Os push, Pull Requests e
  merges foram feitos pelos membros do grupo.
- Decidimos **não** acrescentar a linha `Co-Authored-By` aos commits; em vez disso, o uso de IA é
  descrito nesta secção.

### Como validámos o que a IA produziu

- Todo o código passa pelas mesmas verificações que exigimos aos projetos gerados: Checkstyle,
  testes, cobertura mínima e SpotBugs, na nossa máquina e na CI.
- Cada funcionalidade foi testada também em condições reais: Docker real, API real do Gemini com
  uma chave do Free Tier, e um teste de ponta a ponta na CI.
- Os testes reais revelaram erros que os testes simulados não apanhavam, e que foram corrigidos e
  documentados: a linha errada nos bugs do SpotBugs, o formato real dos erros da Gemini API, e o
  Javadoc inválido escrito pelo Gemini.
- O grupo reviu e decidiu sobre propostas da IA que contrariavam decisões anteriores (por exemplo,
  a atualização para JUnit 6 proposta pelo Dependabot foi revertida).

### Responsabilidade

O grupo é responsável por todo o código entregue e deve conseguir explicar cada decisão e cada
parte da implementação na discussão oral.
