# Perseus

Harness de engenharia de software para projetos Java. O Perseus é uma aplicação de linha de
comandos (Java 21) que:

- **cria** projetos Java a partir de um template com Maven, JUnit 5, JaCoCo, Checkstyle e SpotBugs;
- **verifica** a qualidade desses projetos dentro de um contentor Docker isolado e reproduzível;
- **diagnostica** o ambiente (Java, Git, Docker, chave da Gemini API);
- integra um **agente Gemini** (Free Tier) que trabalha no projeto apenas através de ferramentas
  controladas pelo Perseus, com autorização explícita para cada alteração.

As funcionalidades de engenharia de software (`new`, `check`, `doctor`) **não precisam de chave
da Gemini API**. Só o comando `agent` a usa.

## Requisitos

| Requisito | Para quê |
|---|---|
| Java 21 (JDK) | Compilar e correr o Perseus |
| Git | `perseus new` inicializa um repositório no projeto criado |
| Docker (serviço a correr; utilizador no grupo `docker`) | `perseus check` e as ferramentas `run_tests`/`run_checks` do agente: o Maven corre **só** dentro de Docker |
| Chave da Gemini API (opcional) | Apenas para `perseus agent` |

O Maven não precisa de estar instalado: o Perseus usa o Maven Wrapper (`./mvnw`) e, para os
projetos, a imagem Docker `perseus-runner`.

## Instalação

```bash
git clone <url-do-repositório> perseus
cd perseus
./mvnw -q package -DskipTests     # cria target/perseus.jar e target/lib/
./perseus doctor                  # confirma que o ambiente tem tudo
```

Também se pode descarregar o ZIP de uma Release no GitHub (`perseus-<versão>.zip`): já traz o
jar compilado; basta descompactar e correr `./perseus doctor`.

> **Depois de cada `git pull`, recompilem** (`./mvnw -q package -DskipTests`): o lançador
> `./perseus` corre o jar de `target/`, que não está no Git.

Para usar o Perseus a partir de qualquer pasta: `ln -s "$PWD/perseus" ~/.local/bin/perseus`.

## Utilização rápida

```bash
./perseus new --name Biblioteca                 # cria workspace/Biblioteca (pergunta se faz o commit inicial)
./perseus check workspace/Biblioteca             # Checkstyle, testes, cobertura e SpotBugs em Docker
./perseus agent workspace/Biblioteca "acrescenta a classe Livro com testes"   # precisa da chave
./perseus                                        # sem argumentos: terminal interativo (perseus>)
```

Exemplo de `perseus check`:

```
» Docker 29.1.3 disponível.
» A correr 'mvn clean verify' no contentor (a primeira vez descarrega as dependências)...

Verificação de /home/.../workspace/Biblioteca
  [OK        ] Estilo (Checkstyle) 0 violações
  [OK        ] Testes (JUnit)     1 executados, 0 falhados, 0 com erro, 0 ignorados
  [OK        ] Cobertura (JaCoCo) linhas 100.0% (mín. 60%), ramos sem código a medir
  [OK        ] Bugs (SpotBugs)    0 bugs
Resultado: PASSOU
```

## Chave da Gemini API (só para `perseus agent`)

1. Criar a chave em <https://aistudio.google.com/apikey>, **sem ativar faturação**.
2. Guardá-la num `.env` local, que está no `.gitignore` e nunca vai para o Git:
   ```bash
   cp .env.example .env && chmod 600 .env    # e substituir coloca-aqui-a-tua-chave pela chave
   ```
   Em alternativa: `export GEMINI_API_KEY=...` no terminal (tem prioridade sobre o `.env`).
3. `./perseus doctor` deve mostrar `[OK] Chave da Gemini API definida em GEMINI_API_KEY`.

Cada membro usa a sua própria chave. Ver [docs/agente-gemini.md](docs/agente-gemini.md) sobre o
Free Tier, quotas e privacidade.

## Documentação

| Documento | Conteúdo |
|---|---|
| [docs/comandos.md](docs/comandos.md) | Todos os comandos, opções, códigos de saída e exemplos |
| [docs/arquitetura.md](docs/arquitetura.md) | Organização do código, fluxos principais e diagramas |
| [docs/docker-e-qualidade.md](docs/docker-e-qualidade.md) | Imagem Docker, isolamento do contentor, Maven, verificações de qualidade e relatórios |
| [docs/agente-gemini.md](docs/agente-gemini.md) | Agente Gemini: ferramentas, segurança, Free Tier, quota e privacidade |
| [docs/processo.md](docs/processo.md) | Git, branches, commits, Pull Requests, CI, CD (Releases) e Dependabot |
| [docs/decisoes-e-limitacoes.md](docs/decisoes-e-limitacoes.md) | Decisões do grupo, limitações conhecidas e uso de IA no desenvolvimento |

## Estrutura do repositório

```
perseus                  lançador (bash): define PERSEUS_HOME, lê o .env e corre o jar
pom.xml                  build da harness (Java 21, picocli, Gson, JLine; JUnit, JaCoCo, Checkstyle, SpotBugs)
src/main/java/pt/fc/harness/
  cli/                   comandos (new, check, doctor, agent) e terminal interativo
  project/               geração de projetos a partir do template
  quality/               Maven em Docker e leitura dos relatórios de qualidade
  agent/                 agente Gemini: cliente HTTP, ferramentas, proteção de caminhos
  exec/, git/            execução de processos sem shell e comandos git
template/                projeto Java de partida (independente da harness)
docker/Dockerfile        imagem perseus-runner (JDK 21, Maven 3.9.9, utilizador sem privilégios)
prompts/gemini-system.md instruções de sistema do agente (lidas em cada execução)
config/                  regras do Checkstyle e exceções justificadas do SpotBugs
scripts/                 empacotamento da Release
.github/                 CI, Release e Dependabot
docs/                    documentação
```

## Desenvolvimento

```bash
./mvnw verify                    # harness: build, 210+ testes, cobertura, Checkstyle, SpotBugs
(cd template && ./mvnw verify)   # template
```

A CI corre as duas verificações e um teste de ponta a ponta (`perseus new` + `perseus check` com
Docker) em cada push e Pull Request. Ver [docs/processo.md](docs/processo.md).
