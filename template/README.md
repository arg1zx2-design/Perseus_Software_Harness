# Projeto Java

Projeto Maven gerado pelo Perseus. É independente da harness: só precisa de Java 21
(o Maven é descarregado pelo `mvnw`).

## Comandos

```bash
./mvnw verify        # compila, corre os testes e todas as verificações de qualidade
./mvnw test          # apenas compila e corre os testes
```

## Verificações incluídas no `verify`

| Ferramenta | O que verifica | Relatório |
|---|---|---|
| Enforcer | Java ≥ 21, Maven ≥ 3.9 e versões fixas de plugins | consola |
| Checkstyle | Estilo e convenções do código fonte, incluindo as tags `@param`/`@return` do Javadoc público (`config/checkstyle.xml`) | `target/checkstyle-result.xml` |
| JUnit 5 | Testes unitários | `target/surefire-reports/` |
| JaCoCo | Cobertura: mínimo de 60% de linhas e 50% de ramos (`pom.xml`) | `target/site/jacoco/index.html` |
| SpotBugs | Erros prováveis no bytecode (nulos, recursos, `equals`/`hashCode`...) | `target/spotbugsXml.xml` |

Os limiares de cobertura estão nas propriedades `jacoco.min.line.coverage` e
`jacoco.min.branch.coverage` do `pom.xml`.
