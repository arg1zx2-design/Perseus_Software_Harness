package pt.fc.harness.cli;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import picocli.CommandLine.IVersionProvider;

/**
 * Fornece a versão do Perseus a partir de {@code perseus.properties}, preenchido pelo Maven
 * com a versão do {@code pom.xml}. Assim a versão existe num único sítio.
 */
final class VersionProvider implements IVersionProvider {

    private static final String RESOURCE = "/perseus.properties";
    private static final String UNKNOWN = "desconhecida";

    /**
     * Lê a versão atual.
     *
     * @return a versão (por exemplo {@code 0.1.0}) ou "desconhecida" se o recurso não existir
     */
    static String current() {
        try (InputStream stream = VersionProvider.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                return UNKNOWN;
            }
            Properties properties = new Properties();
            properties.load(stream);
            return properties.getProperty("version", UNKNOWN);
        } catch (IOException e) {
            return UNKNOWN;
        }
    }

    @Override
    public String[] getVersion() {
        return new String[] {"perseus " + current()};
    }
}
