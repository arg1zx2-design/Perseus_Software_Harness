# Arquitetura

O Perseus é uma aplicação de linha de comandos em Java 21, compilada com Maven para um jar
(`target/perseus.jar`) com as bibliotecas em `target/lib/`. Tem três dependências de execução:
**picocli** (interface de linha de comandos), **Gson** (JSON dos pedidos à Gemini API) e **JLine**
(setas e histórico no terminal interativo). Tudo o
resto usa a biblioteca padrão do JDK (`ProcessBuilder`, `java.net.http`, `javax.xml`, NIO).

## Visão geral

```mermaid
flowchart LR
    U[Utilizador] -->|./perseus| L[Lançador bash<br/>PERSEUS_HOME, .env]
    L --> CLI[cli: Main, Shell,<br/>new / check / doctor / agent]
    CLI --> P[project:<br/>template → projeto]
    CLI --> Q[quality:<br/>Maven em Docker,<br/>relatórios]
    CLI --> A[agent:<br/>ciclo Gemini,<br/>ferramentas]
    P --> G[git:<br/>git init / commit]
    A --> Q
    A --> G
    A -->|HTTPS| API[(Gemini API<br/>Free Tier)]
    Q -->|docker run| D[(Contentor<br/>perseus-runner)]
    P --> E[exec:<br/>ProcessRunner sem shell]
    Q --> E
    G --> E
```

## Pacotes

| Pacote | Classes | Responsabilidade |
|---|---|---|
| `cli` | `Main`, `PerseusCommand`, `AjudaCommand`, `Shell`, `LineSource` (`TerminalLineSource` com JLine, `ReaderLineSource` sem), `ArgSplitter`, `NewCommand`, `CheckCommand`, `DoctorCommand`, `AgentCommand`, `Confirmation`, `Context`, `VersionProvider` | Interface com o utilizador: comandos, ajuda em português (`Ajuda.properties` e `AjudaCommand`), terminal interativo, perguntas sim/não, códigos de saída. Não tem lógica de negócio |
| `project` | `ProjectSpec`, `ProjectGenerator`, `PerseusHome` | Validação do nome/groupId/pacote, cópia e adaptação do template, localização da instalação (`template/`, `docker/`, `prompts/`) |
| `quality` | `DockerMavenRunner`, `QualityChecker`, `ReportParser`, `CheckReport`, `DockerException` | Único sítio onde o Maven é executado (sempre em Docker); leitura dos relatórios XML/CSV das ferramentas de qualidade |
| `agent` | `Agent`, `AgentTools`, `PathGuard`, `GeminiClient`, `GeminiSettings`, `ModelClient`, `ModelResponse`, `Approver`, `LineDiff`, `AgentLog`, exceções | Agente Gemini: ciclo de function calling, ferramentas, proteção de caminhos, cliente HTTP, logs |
| `exec` | `ProcessRunner`, `SystemProcessRunner`, `ProcessResult` | Execução de processos externos (git, docker) **sem shell**: lista de argumentos, tempo limite, saída limitada |
| `git` | `GitClient` | `git init` e o commit inicial (só a pedido do utilizador) |

### Regras de dependência

- `cli` depende de todos os outros; nenhum depende de `cli`.
- `agent` reutiliza `quality` (ferramentas `run_tests`/`run_checks`) e `exec` (git), em vez de
  executar comandos por conta própria.
- Todos os processos externos passam por `ProcessRunner`. Nos testes é substituído por versões
  simuladas (`FakeProcessRunner`, `ScriptedProcessRunner`), por isso os testes unitários não
  precisam de Docker, git real ou rede.
- O modelo também está atrás de uma interface (`ModelClient`): os testes usam `FakeModel`, por isso
  **nenhum teste precisa de uma chave da Gemini API** (requisito da CI).

### Injeção de dependências

Sem frameworks: o `Main.main` cria um `Context` com as implementações reais (`SystemProcessRunner`,
variáveis de ambiente, cache Maven em `~/.cache/perseus/m2`, `GeminiClient`) e passa-o aos
comandos. `Main.run(args, io, context)` é o ponto de entrada testável: os testes passam um
`Context` com versões falsas e leitores/escritores em memória.

## Fluxo: `perseus new`

```mermaid
sequenceDiagram
    participant U as Utilizador
    participant N as NewCommand
    participant S as ProjectSpec
    participant G as ProjectGenerator
    participant Git as GitClient
    U->>N: new --name Demo
    N->>S: validar nome, groupId, pacote
    N->>G: copiar template/ → workspace/Demo
    Note over G: muda groupId, artifactId e pacote;<br/>ignora target/; recusa links simbólicos;<br/>apaga a pasta parcial se falhar
    N->>Git: git init --initial-branch=main
    N->>U: Criar o commit inicial? [s/N]
    U-->>N: s
    N->>Git: git add --all && git commit
```

O template é um projeto Maven normal e independente (`template/`), com valores concretos
(`com.example`, `app`) em vez de marcadores: compila e é testado na CI tal como está, e o
`ProjectGenerator` substitui esses valores.

## Fluxo: `perseus check`

```mermaid
sequenceDiagram
    participant C as CheckCommand
    participant Q as QualityChecker
    participant D as DockerMavenRunner
    participant R as ReportParser
    C->>Q: check(projeto)
    Q->>Q: existe pom.xml?
    Q->>D: docker version (serviço a correr?)
    Q->>D: imagem perseus-runner:<hash> existe?
    D-->>Q: não → docker build
    Q->>D: docker run … mvn clean verify (modo diagnóstico)
    Q->>R: ler target/ (Checkstyle, Surefire, JaCoCo, SpotBugs)
    R-->>C: CheckReport (4 secções + erros do Maven)
    C->>C: imprime; código 0/1
```

## Fluxo: `perseus agent`

```mermaid
sequenceDiagram
    participant A as Agent
    participant M as GeminiClient
    participant T as AgentTools
    participant U as Utilizador
    A->>M: instruções + pedido + 7 ferramentas
    M-->>A: function_call read_file(path)
    A->>T: execute (PathGuard valida)
    T-->>A: conteúdo
    A->>M: histórico + function_result
    M-->>A: function_call write_file(path, content)
    A->>T: execute
    T->>U: diff + Autorizar? [s/N]
    U-->>T: s
    T-->>A: ficheiro alterado
    A->>M: histórico + function_result
    M-->>A: model_output (resposta final)
```

O ciclo termina quando o Gemini responde só com texto, com um erro (429 pára de imediato) ou ao
fim de 15 pedidos.

## Testes

| Tipo | Onde | Como |
|---|---|---|
| Unitários | `src/test/java` (210+ testes) | JUnit 5, sem rede, Docker ou chave: processos e modelo simulados; relatórios de exemplo copiados de execuções reais |
| Integração de processos | `SystemProcessRunnerTest` | Processos reais (`echo`, `sleep`, `head`): argumentos sem shell, tempo limite e saída limitada |
| Ponta a ponta | Job `e2e` da CI | `perseus new` + `perseus check` com o Docker real do runner, incluindo um projeto com um teste errado (tem de falhar) |
| Manual | Gemini real | Testado pelo grupo com uma chave do Free Tier (leitura, escrita com autorização, `run_checks`) |

Cobertura atual da harness: cerca de 93% das linhas e 87% dos ramos (mínimo exigido pelo build:
60% e 50%).
