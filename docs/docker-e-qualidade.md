# Docker, Maven e verificações de qualidade

## Porque o Maven corre só em Docker

Decisão do grupo: o Perseus **nunca** executa o Maven diretamente na máquina para verificar um
projeto. Usa sempre um contentor, por três razões:

1. **Reprodutível:** todos (e a CI) usam exatamente o mesmo JDK, Maven e sistema, fixados por
   digest. "Na minha máquina funciona" deixa de ser um problema.
2. **Isolado:** o código dos testes (escrito por nós ou pelo Gemini) corre num contentor sem
   privilégios, com limites de recursos e acesso só à pasta do projeto.
3. **Simples para o utilizador:** basta ter Docker; não é preciso instalar Maven.

Não se usa Docker Compose nem Docker-in-Docker: a harness corre no host e chama o `docker` CLI.

## A imagem `perseus-runner` (`docker/Dockerfile`)

```dockerfile
FROM maven:3.9.9-eclipse-temurin-21@sha256:3a4ab327…
RUN groupadd --gid 10001 perseus && useradd --uid 10001 --gid perseus … perseus
ENV MAVEN_CONFIG="" HOME=/tmp
ENTRYPOINT []
USER perseus
WORKDIR /workspace
```

| Linha | Porquê |
|---|---|
| `maven:3.9.9-eclipse-temurin-21` | Mesmas versões que o projeto usa: Maven 3.9.9 (o do Maven Wrapper) e JDK 21 |
| `@sha256:…` (digest) | Uma tag pode ser republicada com outro conteúdo; o digest identifica uma imagem exata |
| utilizador `perseus` (uid 10001) | A imagem oficial corre como root; o contentor corre sem privilégios |
| `MAVEN_CONFIG=""`, `HOME=/tmp`, `ENTRYPOINT []` | A imagem base aponta para `/root/.m2` e tem um script de arranque que escreve em `/root`, a que um utilizador normal não acede |

**Nome da imagem:** `perseus-runner:<12 primeiros caracteres do SHA-256 do Dockerfile>`. Se o
Dockerfile mudar, o nome muda e o `check` reconstrói a imagem automaticamente; nunca se usa uma
imagem desatualizada sem dar por isso. `perseus doctor` mostra o nome atual.

## O contentor: `docker run`, opção a opção

```
docker run --rm --name perseus-<uuid> --user <uid>:<gid>
  --cap-drop ALL --security-opt no-new-privileges
  --memory 2g --cpus 2 --pids-limit 512
  --read-only --tmpfs /tmp:rw,exec,size=512m
  --mount type=bind,source=<projeto>,target=/workspace
  --mount type=bind,source=~/.cache/perseus/m2,target=/m2
  --workdir /workspace perseus-runner:<hash>
  mvn -B -Dmaven.repo.local=/m2 <argumentos>
```

| Opção | Efeito |
|---|---|
| `--rm` | O contentor é apagado no fim |
| `--name perseus-<uuid>` | Nome único, para o poder parar em caso de tempo limite |
| `--user <uid>:<gid>` | Corre com o dono da pasta do projeto: os ficheiros de `target/` ficam do utilizador e não do root. Se a pasta pertencer ao root, o Perseus recusa |
| `--cap-drop ALL` | Retira todas as capacidades especiais do kernel Linux |
| `--security-opt no-new-privileges` | Impede ganhar privilégios (setuid, sudo) |
| `--memory 2g --cpus 2 --pids-limit 512` | Um teste com ciclo infinito ou "fork bomb" não bloqueia a máquina |
| `--read-only` | O sistema de ficheiros do contentor é só de leitura |
| `--tmpfs /tmp:…,exec` | `/tmp` em memória, apagado no fim. `exec` é necessário porque o Maven carrega uma biblioteca nativa (jansi) a partir de `/tmp` |
| `--mount …:/workspace` | O contentor só vê a pasta deste projeto |
| `--mount …:/m2` | Cache das dependências Maven no host (`~/.cache/perseus/m2`), para não descarregar tudo em cada `check` |

Os argumentos são passados ao `docker` como lista (via `ProcessBuilder`), **sem shell**: um nome
de pasta com `;` ou `$(...)` não é interpretado. Caminhos com vírgulas são recusados (a sintaxe de
`--mount` usa vírgulas).

**Tempo limite:** 15 minutos para o Maven e para construir a imagem. Matar o processo
`docker run` não pára o contentor (ele corre no serviço Docker), por isso o Perseus faz
`docker rm --force perseus-<uuid>` quando o tempo acaba. A saída guardada é limitada a 200 000
caracteres.

## As verificações (template e harness)

O `pom.xml` do template (e o da harness) define as verificações, todas executadas por
`mvn verify`:

| Fase | Ferramenta | Regra | Relatório |
|---|---|---|---|
| validate | Enforcer | Java ≥ 21, Maven ≥ 3.9, **todos os plugins com versão fixa** | consola |
| validate | Checkstyle 10.20.1 | `config/checkstyle.xml`: imports, nomes, chavetas, espaços, linhas ≤ 120, tags do Javadoc público | `target/checkstyle-result.xml` |
| test | JUnit 5 (Surefire) | Todos os testes passam; **falha se não houver testes** | `target/surefire-reports/` |
| verify | JaCoCo | Cobertura ≥ 60% das linhas e ≥ 50% dos ramos (propriedades no `pom.xml`) | `target/site/jacoco/` |
| verify | SpotBugs (esforço máximo) | Nenhum bug de prioridade média ou alta | `target/spotbugsXml.xml` |

O SpotBugs analisa o bytecode à procura de erros prováveis: valores nulos, recursos não fechados,
comparação de strings com `==`, `equals` sem `hashCode`, exposição de objetos internos, etc. Foi
mantido por decisão do grupo, porque complementa o Checkstyle (estilo do código fonte) com
análise de comportamento.

A harness tem uma única exceção ao SpotBugs, justificada em `config/spotbugs-exclude.xml`.

## Modo de diagnóstico do `perseus check`

Um `mvn verify` normal pára na primeira falha: com uma violação de Checkstyle, os testes nem
correm. O `check` usa:

```
mvn clean verify -Dcheckstyle.failOnViolation=false -Dmaven.test.failure.ignore=true -Djacoco.haltOnFailure=false
```

- As três propriedades fazem o Maven **registar a falha e continuar**, para o relatório mostrar
  todos os problemas de uma vez. O SpotBugs é o último passo, por isso não precisa de propriedade.
- `clean` apaga relatórios antigos, para nunca serem confundidos com os atuais.
- Quem decide se passou é o Perseus, a ler cada relatório.
- O `./mvnw verify` normal **continua a falhar** na primeira violação (por isso o POM não usa
  `failsOnError` no Checkstyle: fixá-lo no POM impediria a propriedade de linha de comandos).

A ferramenta `run_tests` do agente usa `mvn clean test` sem Checkstyle (cerca de metade do tempo).

## Leitura dos relatórios (`ReportParser`)

| Secção | Fonte | Falha se |
|---|---|---|
| Estilo (Checkstyle) | `<error severity="error">` em `checkstyle-result.xml` | ≥ 1 violação |
| Testes (JUnit) | `TEST-*.xml` do Surefire | falhas ou erros > 0, **ou 0 testes** |
| Cobertura (JaCoCo) | soma das colunas de `jacoco.csv`, comparada com os limiares **lidos do `pom.xml` do projeto** | abaixo do mínimo |
| Bugs (SpotBugs) | `<BugInstance>` em `spotbugsXml.xml`, com a linha do `SourceLine` principal | ≥ 1 bug |

Cada secção mostra até 10 problemas, com ficheiro e linha. Uma secção sem relatório aparece como
"NÃO CORREU": se o build falhou (por exemplo erro de compilação) são mostrados os erros do Maven;
se o build passou, significa que a ferramenta não está configurada e não reprova o projeto.

**Segurança dos relatórios:** os XML são gerados por código do projeto (que pode ter sido escrito
pelo Gemini), por isso são tratados como não confiáveis: o parser recusa qualquer `DOCTYPE`
(proteção contra XXE, recomendação da OWASP), o que impede um relatório malicioso de ler ficheiros
da máquina.

## Exemplo: projeto com problemas

```
  [FALHOU    ] Estilo (Checkstyle) 1 violações
                 - src/main/java/com/example/app/App.java:3 Unused import - java.util.List.
  [FALHOU    ] Testes (JUnit)     2 executados, 1 falhados, 0 com erro, 0 ignorados
                 - AppTest.falha: expected: <adeus> but was: <hello>
  [FALHOU    ] Cobertura (JaCoCo) linhas 25.0% (mín. 60%), ramos 0.0% (mín. 50%)
  [FALHOU    ] Bugs (SpotBugs)    2 bugs
                 - ES_COMPARING_PARAMETER_STRING_WITH_EQ: … (com/example/app/App.java:21)
                 - RV_RETURN_VALUE_IGNORED: Return value of String.trim() ignored … (App.java:20)
Resultado: FALHOU
```

## Tempos de referência

| Situação | Tempo |
|---|---|
| Primeiro `check` (constrói a imagem e descarrega dependências) | ~80 s |
| `check` seguinte | ~50 s |
| `run_tests` do agente | ~27 s |
