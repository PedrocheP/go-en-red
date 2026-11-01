package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;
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
 * y se las pasa al oyente.
 */
public final class Conexion {

    // Constantes
    /** Tiempo máximo para conectar: si el servidor no responde, no esperamos para siempre. */
    private static final int TIEMPO_MAXIMO_CONEXION_MS = 5000;

    // Atributos
    private final Socket socket;
    private final BufferedReader entrada;
    private final PrintWriter salida;
    private volatile boolean cerradaPorNosotros;

    // Constructores
    /** Prepara la lectura y la escritura en UTF-8 de un socket ya conectado. */
    private Conexion(Socket socket) throws IOException {
        this.socket = socket;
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
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(servidor, puerto), TIEMPO_MAXIMO_CONEXION_MS);
            return new Conexion(socket);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    /**
     * Arranca el hilo que lee lo que llega del servidor y se lo pasa al oyente.
     *
     * @param oyente quien recibe los mensajes
     */
    public void empezarALeer(ConexionListener oyente) {
        new HiloLector(this, entrada, oyente).start();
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
}