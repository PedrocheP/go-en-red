package es.uclm.go.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/** Un cliente mínimo para los tests: se conecta por socket, envía líneas y espera respuestas. */
final class ClienteDePrueba implements AutoCloseable {

    // Constantes
    /** Tiempo máximo de espera de una respuesta, para que un test roto no se quede colgado. */
    private static final int ESPERA_MAXIMA_MS = 3000;

    // Atributos
    private final Socket socket;
    private final BufferedReader entrada;
    private final PrintWriter salida;

    // Constructores
    /** Se conecta y envía el saludo con la versión actual del protocolo, como un cliente de verdad. */
    ClienteDePrueba(int puerto) throws IOException {
        this(puerto, true);
    }

    /**
     * @param saludar false para conectarse sin enviar HELLO (como un cliente antiguo)
     */
    ClienteDePrueba(int puerto, boolean saludar) throws IOException {
        socket = new Socket("localhost", puerto);
        socket.setSoTimeout(ESPERA_MAXIMA_MS);
        entrada = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        salida = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);
        if (saludar) {
            enviar("HELLO|" + es.uclm.go.common.protocol.Protocol.VERSION);
        }
    }

    // Metodos
    void enviar(String linea) {
        salida.print(linea + "\n");
        salida.flush();
    }

    /**
     * Lee líneas hasta encontrar una que empiece por el prefijo y la devuelve.
     *
     * @throws AssertionError si no llega a tiempo o se cierra la conexión
     */
    String esperar(String prefijo) throws IOException {
        try {
            String linea;
            while ((linea = entrada.readLine()) != null) {
                if (linea.startsWith(prefijo)) {
                    return linea;
                }
            }
        } catch (SocketTimeoutException e) {
            throw new AssertionError("No ha llegado ninguna línea que empiece por " + prefijo);
        }
        throw new AssertionError("Se cerró la conexión esperando " + prefijo);
    }

    /** @return true si el servidor ha cerrado la conexión (readLine devuelve null) */
    boolean conexionCerrada() throws IOException {
        try {
            while (entrada.readLine() != null) {
                // descartamos lo que quedara pendiente hasta llegar al cierre
            }
            return true;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true;   // conexión reiniciada: también está cerrada
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
