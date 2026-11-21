package es.uclm.go.client;

import es.uclm.go.common.protocol.Protocol;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Servidor que el cliente propone la primera vez que se abre: la dirección, el puerto y si se cifra.
 * Sale de {@code servidor-por-defecto.properties} (dentro del JAR), para poder dejar el programa listo
 * para el servidor de casa sin tocar código. El jugador puede escribir otro en el login, y entonces se
 * recuerda el suyo.
 *
 * @param servidor dirección (nombre o IP)
 * @param puerto   puerto TCP
 * @param cifrada  si la casilla «Conexión cifrada» sale marcada
 */
public record ServidorPorDefecto(String servidor, int puerto, boolean cifrada) {

    // Constantes
    private static final String FICHERO = "/es/uclm/go/client/servidor-por-defecto.properties";
    private static final String LOCAL = "localhost";
    private static final int PUERTO_MAXIMO = 65535;

    // Metodos
    /** @return el servidor del fichero; si falta o está mal escrito, localhost en el puerto normal y sin cifrar */
    public static ServidorPorDefecto cargar() {
        try (InputStream in = ServidorPorDefecto.class.getResourceAsStream(FICHERO)) {
            if (in == null) {
                return porOmision();
            }
            Properties p = new Properties();
            p.load(in);
            return interpretar(p);
        } catch (IOException e) {
            return porOmision();
        }
    }

    /** Lee las tres propiedades; lo que no sea válido se sustituye por lo normal. */
    static ServidorPorDefecto interpretar(Properties p) {
        String servidor = p.getProperty("servidor", "").trim();
        if (servidor.isEmpty()) {
            servidor = LOCAL;
        }
        int puerto = Protocol.PUERTO_POR_DEFECTO;
        try {
            int leido = Integer.parseInt(p.getProperty("puerto", "").trim());
            if (leido >= 1 && leido <= PUERTO_MAXIMO) {
                puerto = leido;
            }
        } catch (NumberFormatException e) {
            // se queda el puerto normal
        }
        boolean cifrada = Boolean.parseBoolean(p.getProperty("cifrada", "false").trim());
        return new ServidorPorDefecto(servidor, puerto, cifrada);
    }

    private static ServidorPorDefecto porOmision() {
        return new ServidorPorDefecto(LOCAL, Protocol.PUERTO_POR_DEFECTO, false);
    }
}
