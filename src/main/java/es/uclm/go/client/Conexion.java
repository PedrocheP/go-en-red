package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * La conexión del cliente con el servidor. Para enviar, cualquier hilo (por ejemplo, el de
 * Swing al pulsar un botón) llama a enviar(); para recibir, un HiloLector lee las líneas
 * y se las pasa al oyente. Un HiloLatido envía PING cada poco: así el servidor sabe que
 * seguimos ahí, y su PONG nos dice a nosotros que el servidor también.
 * <p>
 * Lo primero que se envía es el saludo (HELLO con la versión del protocolo): si el servidor
 * no habla la misma versión, contesta con un ERROR que lo explica y cierra la conexión.
 */
public final class Conexion {

    // Constantes
    /** Tiempo máximo para conectar: si el servidor no responde, no esperamos para siempre. */
    private static final int TIEMPO_MAXIMO_CONEXION_MS = 5000;

    // Atributos
    private final Socket socket;
    private final BufferedReader entrada;
    private final PrintWriter salida;
    private final int intervaloPingMs;
    private volatile boolean cerradaPorNosotros;
    private volatile boolean terminada;   // ya no sirve: cerrada por nosotros o cortada
    private HiloLatido latido;            // null hasta empezarALeer

    // Constructores
    /** Prepara la lectura y la escritura en UTF-8 de un socket ya conectado. */
    private Conexion(Socket socket, int intervaloPingMs, int tiempoSinNoticiasMs) throws IOException {
        this.socket = socket;
        this.intervaloPingMs = intervaloPingMs;
        socket.setSoTimeout(tiempoSinNoticiasMs);   // readLine() falla si el servidor se queda mudo
        this.entrada = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.salida = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    // Metodos
    /**
     * Se conecta con el servidor. Puede tardar hasta 5 segundos si el servidor no responde,
     * así que no hay que llamarlo desde el hilo de Swing (la ventana se quedaría congelada).
     *
     * @param servidor la dirección del servidor (por ejemplo "localhost" o "192.168.1.23")
     * @param puerto   el puerto
     * @return la conexión abierta (todavía sin leer: hay que llamar a empezarALeer)
     * @throws IOException si no se puede conectar
     */
    public static Conexion abrir(String servidor, int puerto) throws IOException {
        return abrir(servidor, puerto, Protocol.INTERVALO_PING_MS, Protocol.TIEMPO_SIN_NOTICIAS_MS);
    }

    /**
     * Igual que abrir(servidor, puerto), pero eligiendo los tiempos del latido (para los tests).
     *
     * @param intervaloPingMs     cada cuánto se envía PING
     * @param tiempoSinNoticiasMs si no llega nada en este tiempo, la conexión se da por perdida
     */
    static Conexion abrir(String servidor, int puerto, int intervaloPingMs, int tiempoSinNoticiasMs)
            throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(servidor, puerto), TIEMPO_MAXIMO_CONEXION_MS);
            socket.setTcpNoDelay(true);   // cada mensaje sale en el momento (sin esperar a juntar más)
            return new Conexion(socket, intervaloPingMs, tiempoSinNoticiasMs);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /**
     * Arranca el hilo que lee lo que llega del servidor y se lo pasa al oyente, envía el
     * saludo con la versión del protocolo y arranca el hilo que envía PING cada poco.
     *
     * @param oyente quien recibe los mensajes
     */
    public void empezarALeer(ConexionListener oyente) {
        latido = new HiloLatido(this, intervaloPingMs);   // se crea antes, por si el lector acaba enseguida
        new HiloLector(this, entrada, oyente).start();
        enviar(new Mensaje(Comando.HELLO, String.valueOf(Protocol.VERSION)));
        latido.start();
    }

    /**
     * Envía un mensaje al servidor. Si la conexión ya se ha cortado, no hace nada:
     * el HiloLector se dará cuenta y avisará al oyente.
     *
     * @param mensaje el mensaje
     */
    public synchronized void enviar(Mensaje mensaje) {
        salida.print(mensaje.toLinea() + "\n");
        salida.flush();
    }

    /** Se despide del servidor (BYE) y cierra la conexión. El oyente no recibe conexionPerdida. */
    public void cerrar() {
        if (cerradaPorNosotros) {
            return;
        }
        cerradaPorNosotros = true;
        enviar(new Mensaje(Comando.BYE));
        terminar();
    }

    /**
     * La conexión ya no sirve (la hemos cerrado o se ha cortado): para el latido y cierra el socket.
     * La llaman cerrar() y el HiloLector al terminar; llamarla más de una vez no hace nada malo.
     * Llamarla desde fuera es cortar la conexión sin despedirse: el oyente recibe conexionPerdida
     * (los tests lo usan para simular que se cae la red).
     */
    public void terminar() {
        terminada = true;
        if (latido != null) {
            latido.interrupt();   // lo despierta si está esperando, para que acabe ya
        }
        try {
            socket.close();
        } catch (IOException e) {
            // ya estaba cerrada
        }
    }

    // Getters
    /** @return true si la cerramos nosotros con cerrar() (para no avisar de un corte que no lo es) */
    boolean isCerradaPorNosotros() {
        return cerradaPorNosotros;
    }

    /** @return true si la conexión ya no sirve (el latido deja de enviar PING) */
    boolean isTerminada() {
        return terminada;
    }
}