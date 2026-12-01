package pt.fc.harness.quality;

import java.util.List;

/**
 * Resultado de um {@code perseus check}: uma secção por ferramenta e o resultado do Maven.
 *
 * @param sections uma secção por verificação (Checkstyle, testes, cobertura, SpotBugs)
 * @param mavenExitCode código de saída do Maven no contentor
 * @param timedOut {@code true} se o Maven excedeu o tempo limite
 * @param mavenErrors linhas {@code [ERROR]} do Maven, para diagnóstico quando algo falha
 */
public record CheckReport(List<Section> sections, int mavenExitCode, boolean timedOut, List<String> mavenErrors) {

    /** Estado de uma verificação. */
    public enum Status {
        /** A verificação correu e passou. */
        PASS("OK"),
        /** A verificação correu e falhou. */
        FAIL("FALHOU"),
        /** Não há relatório: o build parou antes ou a ferramenta não está configurada. */
        NOT_RUN("NÃO CORREU");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        /**
         * Texto mostrado ao utilizador.
         *
         * @return por exemplo "OK"
         */
        public String label() {
            return label;
        }
    }

    /**
     * Resultado de uma ferramenta.
     *
     * @param name nome da ferramenta, por exemplo "Testes (JUnit)"
     * @param status estado
     * @param summary resumo numa linha
     * @param details problemas concretos (ficheiro, linha, mensagem), limitados em número
     */
    public record Section(String name, Status status, String summary, List<String> details) {

        /**
         * Copia a lista para o relatório ser imutável.
         */
        public Section {
            details = List.copyOf(details);
        }
    }

    /**
     * Copia as listas para o relatório ser imutável.
     */
    public CheckReport {
        sections = List.copyOf(sections);
        mavenErrors = List.copyOf(mavenErrors);
    }

    /**
     * O projeto passa se o Maven terminou com sucesso e nenhuma verificação falhou.
     * Uma ferramenta que não correu com o Maven bem-sucedido significa que não está configurada:
     * aparece no relatório mas não reprova o projeto.
     *
     * @return {@code true} se o projeto passa todas as verificações
     */
    public boolean passed() {
        return !timedOut && mavenExitCode == 0 && sections.stream().noneMatch(s -> s.status() == Status.FAIL);
    }

    /**
     * Texto legível do relatório, usado pela CLI (e, na etapa do agente, enviado ao Gemini).
     *
     * @return o relatório formatado
     */
    public String format() {
        StringBuilder text = new StringBuilder();
        for (Section section : sections) {
            text.append(String.format("  [%-10s] %-18s %s%n", section.status().label(), section.name(),
                    section.summary()));
            for (String detail : section.details()) {
                text.append("                 - ").append(detail).append(System.lineSeparator());
            }
        }
        if (timedOut) {
            text.append("O Maven excedeu o tempo limite e o contentor foi terminado.").append(System.lineSeparator());
        }
        // Os erros do Maven só aparecem quando nenhuma secção explica a falha (ex.: erro de compilação);
        // caso contrário repetiriam o que as secções já mostram.
        boolean explained = sections.stream().anyMatch(s -> s.status() == Status.FAIL);
        if (!passed() && !explained && !mavenErrors.isEmpty()) {
            text.append("Erros do Maven:").append(System.lineSeparator());
            mavenErrors.forEach(line -> text.append("  ").append(line).append(System.lineSeparator()));
        }
        text.append("Resultado: ").append(passed() ? "PASSOU" : "FALHOU").append(System.lineSeparator());
        return text.toString();
    }
}
