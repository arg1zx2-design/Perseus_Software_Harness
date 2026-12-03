package pt.fc.harness.cli;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;
import pt.fc.harness.agent.AgentException;
import pt.fc.harness.agent.GeminiSettings;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.quality.DockerException;
import pt.fc.harness.quality.DockerMavenRunner;

/**
 * Comando {@code doctor}: diagnostica o ambiente (não o código) e diz o que falta para usar o Perseus.
 * Não faz pedidos ao Gemini e nunca mostra o valor da chave de API.
 */
@Command(
        name = "doctor",
        mixinStandardHelpOptions = true,
        description = {
            "Diagnostica o ambiente e diz o que falta para usar o Perseus.",
            "Verifica Java, Git, template, Docker, imagem de execução e, para o agente,",
            "instruções do Gemini, chave da Gemini API e modelo.",
            "Código de saída: 0 se o essencial está presente, 1 se falta algo."})
final class DoctorCommand implements Callable<Integer> {

    static final int MIN_JAVA = 21;
    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(10);

    @Spec
    private CommandSpec spec;

    private final Context context;
    private final int javaFeatureVersion;
    private PrintWriter out;
    private boolean missing;

    DoctorCommand(Context context, int javaFeatureVersion) {
        this.context = context;
        this.javaFeatureVersion = javaFeatureVersion;
    }

    @Override
    public Integer call() {
        out = spec.commandLine().getOut();
        missing = false;
        checkJava();
        checkGit();
        checkTemplate();
        checkDocker();
        checkPrompt();
        checkApiKey();
        checkModel();
        out.println(missing
                ? "Faltam requisitos (ver [FALTA] acima)."
                : "Tudo pronto: 'new' e 'check' podem ser usados.");
        return missing ? 1 : 0;
    }

    private void checkJava() {
        if (javaFeatureVersion >= MIN_JAVA) {
            ok("Java " + javaFeatureVersion);
        } else {
            fail("Java " + javaFeatureVersion + " encontrado; o Perseus precisa de Java " + MIN_JAVA + " ou superior.");
        }
    }

    private void checkGit() {
        try {
            ProcessResult git = context.runner().run(List.of("git", "--version"), Path.of(""), GIT_TIMEOUT);
            if (git.succeeded()) {
                ok(git.output().strip());
            } else {
                fail("O git existe mas não respondeu corretamente.");
            }
        } catch (IOException e) {
            fail("Git não encontrado. Instala o git para o Perseus inicializar repositórios.");
        }
    }

    private void checkTemplate() {
        try {
            ok("Template em " + context.home().templateDir());
        } catch (IllegalStateException e) {
            fail(e.getMessage());
        }
    }

    private void checkDocker() {
        DockerMavenRunner docker;
        try {
            docker = context.docker();
        } catch (IllegalStateException e) {
            fail(e.getMessage());
            return;
        }
        try {
            ok("Docker " + docker.serverVersion() + " (serviço a correr)");
        } catch (DockerException e) {
            fail(e.getMessage().lines().findFirst().orElse("Docker indisponível."));
            return;
        }
        try {
            if (docker.imageExists()) {
                ok("Imagem " + docker.image() + " presente");
            } else {
                warn("Imagem " + docker.image() + " ainda não existe; é construída no primeiro 'perseus check'.");
            }
        } catch (IOException e) {
            fail("Não foi possível consultar a imagem Docker: " + e.getMessage());
        }
    }

    private void checkPrompt() {
        try {
            context.home().systemPrompt();
            ok("Instruções do agente (prompts/gemini-system.md)");
        } catch (IllegalStateException | UncheckedIOException e) {
            warn(e.getMessage() + " O 'agent' não funciona sem este ficheiro.");
        }
    }

    /** Só diz se a chave existe e em que variável; o valor nunca é mostrado. */
    private void checkApiKey() {
        for (String variable : GeminiSettings.API_KEY_VARIABLES) {
            String value = context.env().get(variable);
            if (value != null && !value.isBlank()) {
                ok("Chave da Gemini API definida em " + variable);
                return;
            }
        }
        warn("Chave da Gemini API não definida (GOOGLE_API_KEY ou GEMINI_API_KEY):"
                + " 'new', 'check' e 'doctor' funcionam; 'agent' não.");
    }

    private void checkModel() {
        try {
            ok("Modelo " + GeminiSettings.model(context.env()) + " (Free Tier)");
        } catch (AgentException e) {
            warn(e.getMessage());
        }
    }

    private void ok(String message) {
        out.println("[OK]     " + message);
    }

    private void warn(String message) {
        out.println("[AVISO]  " + message);
    }

    private void fail(String message) {
        missing = true;
        out.println("[FALTA]  " + message);
    }
}
