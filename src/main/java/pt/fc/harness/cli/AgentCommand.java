package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import pt.fc.harness.agent.Agent;
import pt.fc.harness.agent.AgentException;
import pt.fc.harness.agent.AgentLog;
import pt.fc.harness.agent.AgentTools;
import pt.fc.harness.agent.Approver;
import pt.fc.harness.agent.GeminiSettings;
import pt.fc.harness.agent.PathGuard;
import pt.fc.harness.agent.QuotaExceededException;
import pt.fc.harness.quality.QualityChecker;

/**
 * Comando {@code agent}: pede ao Gemini para realizar uma tarefa num projeto, usando apenas as
 * ferramentas do Perseus. Cada escrita de ficheiro precisa de autorização do utilizador.
 */
@Command(
        name = "agent",
        mixinStandardHelpOptions = true,
        description = {
            "Pede ao Gemini (Free Tier) para realizar uma tarefa no projeto.",
            "O Gemini só pode listar, ler e escrever ficheiros do projeto (cada escrita pede autorização),",
            "correr testes e verificações em Docker e consultar o git (status/diff). Nunca faz commits.",
            "Precisa da variável GOOGLE_API_KEY ou GEMINI_API_KEY; GEMINI_MODEL escolhe o modelo.",
            "Códigos de saída: 0 concluído, 1 erro do agente, 2 uso ou configuração incorretos,",
            "4 quota gratuita atingida."})
final class AgentCommand implements Callable<Integer> {

    static final int EXIT_DONE = 0;
    static final int EXIT_ERROR = 1;
    static final int EXIT_USAGE = 2;
    static final int EXIT_QUOTA = 4;

    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "PROJETO", description = "Pasta do projeto.")
    private Path project;

    @Parameters(index = "1..*", arity = "1..*", paramLabel = "PEDIDO",
            description = "O que o Gemini deve fazer (entre aspas).")
    private List<String> request;

    private final Context context;
    private final BufferedReader in;
    private final boolean interactive;

    AgentCommand(Context context, BufferedReader in, boolean interactive) {
        this.context = context;
        this.in = in;
        this.interactive = interactive;
    }

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        String task = String.join(" ", request).strip();
        GeminiSettings settings;
        PathGuard guard;
        String systemPrompt;
        try {
            if (task.isEmpty()) {
                throw new IllegalArgumentException("O pedido não pode ser vazio.");
            }
            settings = GeminiSettings.fromEnvironment(context.env());
            guard = new PathGuard(QualityChecker.requireMavenProject(project));
            systemPrompt = context.home().systemPrompt();
        } catch (AgentException | IllegalArgumentException | IllegalStateException e) {
            err.println(e.getMessage());
            return EXIT_USAGE;
        } catch (IOException | UncheckedIOException e) {
            err.println("Não foi possível abrir o projeto: " + e.getMessage());
            return EXIT_USAGE;
        }

        Consumer<String> progress = message -> {
            out.println("» " + message);
            out.flush();
        };
        try (AgentLog log = AgentLog.open(guard.root(), Clock.systemDefaultZone())) {
            AgentTools tools = new AgentTools(guard, context.runner(), context::qualityChecker,
                    approver(out), progress);
            Agent agent = new Agent(context.models().apply(settings), tools, systemPrompt, log, progress);
            progress.accept("Gemini " + settings.model() + " (Free Tier) a trabalhar em " + guard.root());
            progress.accept("O pedido e os ficheiros lidos são enviados à Google; no Free Tier podem ser usados"
                    + " para melhorar os produtos Google.");
            progress.accept("Registo da sessão: " + guard.relative(log.file()));
            int code = runAgent(agent, task, out, err);
            if (log.failed()) {
                err.println("Aviso: o registo da sessão ficou incompleto (erro ao escrever "
                        + guard.relative(log.file()) + ").");
            }
            return code;
        } catch (IOException e) {
            err.println("Erro: " + e.getMessage());
            return EXIT_ERROR;
        }
    }

    private static int runAgent(Agent agent, String task, PrintWriter out, PrintWriter err) {
        try {
            String answer = agent.run(task);
            out.println();
            out.println(answer);
            return EXIT_DONE;
        } catch (QuotaExceededException e) {
            err.println(e.getMessage());
            return EXIT_QUOTA;
        } catch (AgentException e) {
            err.println(e.getMessage());
            return EXIT_ERROR;
        } catch (IOException e) {
            err.println("Erro de comunicação com a Gemini API: " + e.getMessage());
            return EXIT_ERROR;
        }
    }

    /** Pergunta ao utilizador antes de cada escrita; sem terminal interativo recusa sempre. */
    private Approver approver(PrintWriter out) {
        return question -> {
            out.println();
            out.println(question);
            if (!interactive) {
                out.println("Sem terminal interativo: alteração recusada.");
                out.flush();
                return false;
            }
            return Confirmation.ask("Autorizar?", in, out);
        };
    }
}
