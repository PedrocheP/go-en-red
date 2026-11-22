package es.uclm.go.server;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;

/**
 * Flujo de entrada con un plazo total: antes de cada lectura ajusta el tiempo de espera del socket
 * a lo que queda, así que quien envía un byte cada poco no alarga la espera sin fin. Lee del socket
 * sin búfer: lo que no se le pide se queda en el socket para quien lea después (el motor TLS, por
 * ejemplo). Lo usan la página web (la petición HTTP) y el juego (la cabecera del PROXY protocol).
 */
final class EntradaConPlazo extends InputStream {

    // Atributos
    private final Socket socket;
    private final InputStream origen;
    private final long limiteNanos;
    private boolean sinPlazo;

    // Constructores
    /**
     * @param socket  la conexión de la que se lee
     * @param plazoMs cuánto puede durar, en total, todo lo que se lea por aquí
     * @throws IOException si no se puede abrir la entrada del socket
     */
    EntradaConPlazo(Socket socket, int plazoMs) throws IOException {
        this.socket = socket;
        this.origen = socket.getInputStream();
        this.limiteNanos = System.nanoTime() + plazoMs * 1_000_000L;
    }

    // Metodos
    /**
     * A partir de ahora lee sin plazo, con el tiempo de espera que tenga el socket: tras el saludo
     * del WebSocket, la conexión dura lo que dure la partida. Se llama antes de entregarla.
     */
    void quitarPlazo() {
        sinPlazo = true;
    }

    private void ajustar() throws IOException {
        if (sinPlazo) {
            return;
        }
        long quedaMs = (limiteNanos - System.nanoTime()) / 1_000_000L;
        if (quedaMs <= 0) {
            throw new SocketTimeoutException("Se ha acabado el plazo.");
        }
        socket.setSoTimeout((int) Math.min(quedaMs, Integer.MAX_VALUE));
    }

    @Override
    public int read() throws IOException {
        ajustar();
        return origen.read();
    }

    @Override
    public int read(byte[] b, int desde, int cuantos) throws IOException {
        ajustar();
        return origen.read(b, desde, cuantos);
    }
}
