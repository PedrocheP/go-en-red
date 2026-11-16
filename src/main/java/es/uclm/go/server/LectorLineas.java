package es.uclm.go.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;

/**
 * Lee líneas de texto con un tamaño máximo. BufferedReader.readLine() no tiene límite:
 * un cliente que enviara megas y megas sin ningún salto de línea llenaría la memoria del
 * servidor. Este lector corta la conexión en cuanto una línea se pasa de larga.
 * Admite líneas terminadas en "\n" o en "\r\n".
 */
final class LectorLineas {

    // Atributos
    private final BufferedReader origen;
    private final int longitudMaxima;

    // Constructores
    /**
     * @param origen         de dónde se lee
     * @param longitudMaxima caracteres que puede tener una línea como mucho (sin contar el salto)
     */
    LectorLineas(Reader origen, int longitudMaxima) {
        this.origen = new BufferedReader(origen);
        this.longitudMaxima = longitudMaxima;
    }

    // Metodos
    /**
     * Lee la siguiente línea. Se queda esperando hasta que llega entera.
     *
     * @return la línea sin el salto final, o null si se ha cerrado la conexión
     * @throws IOException si falla la lectura o la línea supera la longitud máxima
     */
    String leerLinea() throws IOException {
        StringBuilder linea = new StringBuilder();
        int c;
        while ((c = origen.read()) != -1) {
            if (c == '\n') {
                return quitarRetorno(linea);
            }
            if (linea.length() >= longitudMaxima) {
                throw new IOException("Línea de más de " + longitudMaxima + " caracteres.");
            }
            linea.append((char) c);
        }
        // Fin de la conexión: lo que quedara a medias (sin salto de línea) no es un mensaje
        return null;
    }

    /** Quita el "\r" final de las líneas que llegan con "\r\n". */
    private static String quitarRetorno(StringBuilder linea) {
        int ultimo = linea.length() - 1;
        if (ultimo >= 0 && linea.charAt(ultimo) == '\r') {
            linea.setLength(ultimo);
        }
        return linea.toString();
    }
}
