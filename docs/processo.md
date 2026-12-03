# Processo: Git, CI, CD e dependências

## Git e branches

- **`main`** tem sempre código que compila e passa todas as verificações.
- Cada trabalho é feito num **branch próprio**, criado a partir do `main` atualizado:
  `feat/...` para funcionalidades (por exemplo `feat/etapa-4-check-docker`), `fix/...` para
  correções (`fix/junit5-template`). O Dependabot cria os seus (`dependabot/...`).
- O branch entra no `main` por **Pull Request**, só depois de a CI passar, com **"Create a merge
  commit"** (não squash): o histórico mostra os commits individuais e o ponto de integração.
- Os branches **não são apagados** depois do merge: fazem parte do histórico entregue.
- **O histórico nunca é reescrito** (sem `push --force`, sem rebase de commits publicados). Erros
  corrigem-se com commits novos (por exemplo a reversão do JUnit 6 em `a85786d`).

## Commits

Mensagens em português, no formato *Conventional Commits*:

```
<tipo>(<âmbito>): <resumo no imperativo/descritivo>

<corpo: porquê da alteração, quando não é óbvio>
```

| Tipo | Uso | Exemplo do histórico |
|---|---|---|
| `feat` | Funcionalidade nova | `feat(agent): ferramentas do agente com PathGuard, diff e autorização explícita` |
| `fix` | Correção | `fix(template): repor JUnit 5.11.3, alinhado com a harness e com a decisão do grupo` |
| `build` | Build, plugins, dependências | `build: Checkstyle falha por failOnViolation, permitindo recolher todos os relatórios` |
| `ci` | Workflows e Dependabot | `ci(dependabot): ignorar atualizações de versão principal` |
| `docs` | Documentação | `docs: …` |
| `chore` | Outras tarefas | `chore: projeto gerado pelo Perseus` (commit inicial dos projetos gerados) |

Cada commit é pequeno e coerente, e **compila e passa os testes sozinho**: antes de cada PR,
cada commit foi verificado isoladamente (extraído com `git archive` para uma pasta limpa e
`./mvnw verify`). Assim qualquer ponto do histórico pode ser usado com `git checkout` ou
`git bisect`.

Os commits são sempre feitos por pessoas do grupo: nem o Perseus (exceto o commit inicial do
`perseus new`, só se o utilizador responder "s") nem o agente Gemini fazem commits.

## Integração contínua (`.github/workflows/ci.yml`)

Corre em **cada push e Pull Request**:

| Job | O que faz |
|---|---|
| `verify (perseus)` | `./mvnw -B verify` da harness: Enforcer, Checkstyle, compilação, 210+ testes, JaCoCo, SpotBugs |
| `verify (template)` | O mesmo para o template, que é testado como projeto independente |
| `e2e` | Teste de ponta a ponta com o Docker real do runner: compila o Perseus, `perseus doctor`, `perseus new`, `perseus check` (tem de passar), estraga um teste e volta a correr `perseus check` (tem de falhar com código 1), e confirma que não ficaram contentores |

- Os relatórios (JaCoCo, Checkstyle, SpotBugs, Surefire) ficam disponíveis como artefactos de cada
  execução, mesmo quando falha.
- O job `e2e` usa uma cache das dependências Maven do contentor (`actions/cache`), com chave
  calculada a partir do `template/pom.xml` e do `docker/Dockerfile`.
- **A CI não usa nenhuma chave da Gemini API**: o agente é testado com um modelo falso.
- Permissões mínimas: `contents: read`.

## Entrega contínua (`.github/workflows/release.yml`)

Quando o grupo cria e envia uma tag `vX.Y.Z`:

```bash
git tag -a v1.0.0 -m "Perseus 1.0.0"
git push origin v1.0.0
```

o workflow:

1. corre `./mvnw verify` da harness e do template;
2. confirma que a tag corresponde à versão do `pom.xml` (`v1.0.0` ↔ `<version>1.0.0</version>`);
   se não corresponder, falha e não publica nada;
3. cria a distribuição com `scripts/package-release.sh`: `perseus-<versão>.zip` com o lançador, o
   jar e as bibliotecas, o template, o Dockerfile, as instruções do agente e a documentação
   (tirados do Git, por isso nunca inclui `.env` ou ficheiros locais), mais o ficheiro `.sha256`;
4. publica uma **Release** no GitHub com esses ficheiros e notas geradas a partir dos PRs.

É **entrega contínua** (*Continuous Delivery*): cada versão fica pronta a descarregar e usar, mas
não há instalação automática em nenhum servidor (*Continuous Deployment*), porque o Perseus é uma
ferramenta que cada utilizador corre na sua máquina.

Para usar uma Release:

```bash
sha256sum -c perseus-1.0.0.zip.sha256   # confirma que o ficheiro descarregado está íntegro
unzip perseus-1.0.0.zip && cd perseus-1.0.0
./perseus doctor
```

## Dependências e Dependabot (`.github/dependabot.yml`)

- Todas as versões estão fixas: dependências, plugins Maven (o Enforcer exige
  `requirePluginVersions`, incluindo os plugins implícitos do Maven), a imagem Docker (por digest)
  e as GitHub Actions.
- O Dependabot verifica semanalmente o Maven da harness, o Maven do template e as GitHub Actions,
  e abre PRs que passam pela CI como qualquer outro.
- **Ignora atualizações de versão principal** (por exemplo JUnit 5 → 6): podem trazer mudanças
  incompatíveis e são decisões do grupo. Esta regra foi criada depois de um PR do Dependabot ter
  mudado o template para JUnit 6, contra a decisão do grupo (revertido em `a85786d`).
- Regra do grupo para dependências novas: só com justificação (por exemplo a Gson, em
  [agente-gemini.md](agente-gemini.md)) e com uma versão publicada há pelo menos duas semanas.
