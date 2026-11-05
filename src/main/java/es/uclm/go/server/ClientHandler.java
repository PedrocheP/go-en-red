package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Hilo que atiende a un cliente: lee sus mensajes línea a línea y se los pasa a la Sala.
 * Hay un ClientHandler por cada cliente conectado. Para enviarle mensajes, cualquier hilo
 * puede llamar a enviar(), que está sincronizado para que no se mezclen dos líneas.
 */
public final class ClientHandler extends Thread implements Participante {

    // Atributos
    private final Socket socket;
    private final BufferedReader entrada;
    private final PrintWriter salida;
    private final Sala sala;
    private volatile String nombre;   // null hasta que entra con LOGIN

    // Constructores
    /**
     * Prepara la lectura y la escritura del socket, en UTF-8. El hilo empieza con start().
     *
     * @param socket la conexión con el cliente
     * @param sala   la sala del servidor
     * @throws IOException si no se pueden abrir los canales del socket
     */
    public ClientHandler(Socket socket, Sala sala) throws IOException {
        super("Cliente " + socket.getRemoteSocketAddress());
        this.socket = socket;
        this.sala = sala;
        this.entrada = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.salida = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    // Metodos
    /** Bucle del hilo: lee líneas hasta que el cliente se despide o se corta la conexión. */
    @Override
    public void run() {
        try {
            String linea;
            boolean seguir = true;
            while (seguir && (linea = entrada.readLine()) != null) {
                seguir = procesarLinea(linea);
            }
        } catch (IOException e) {
            // La conexión se ha cortado (el cliente cerró la ventana, se cayó la red...)
        } finally {
            synchronized (sala) {
                if (nombre != null) {
                    sala.salir(this);
                }
            }
            cerrar();
        }
    }

    /**
     * Procesa una línea recibida. Si tiene un formato incorrecto, responde ERROR
     * y la conexión sigue abierta.
     *
     * @return false si el cliente se despide (BYE)
     */
    private boolean procesarLinea(String linea) {
        try {
            Mensaje m = Mensaje.parsear(linea);
            if (m.getComando() == Comando.BYE) {
                return false;
            }
            if (nombre == null && m.getComando() == Comando.LOGIN) {
                // Sin el cerrojo: Sala.entrar() lo coge solo en los pasos rápidos (ver su Javadoc)
                String candidato = m.getCampo(0);
                if (sala.entrar(this, candidato, m.getResto(1))) {
                    nombre = candidato;
                }
                return true;
            }
            synchronized (sala) {   // el cerrojo único: los mensajes se procesan de uno en uno
                if (nombre == null) {
                    procesarSinEntrar(m);
                } else {
                    sala.procesar(this, m);
                }
            }
        } catch (IllegalArgumentException e) {
            enviar(new Mensaje(Comando.ERROR, "Mensaje no válido: " + e.getMessage()));
        }
        return true;
    }

    /** Antes de entrar solo se admite PING (LOGIN se atiende antes, fuera del cerrojo). */
    private void procesarSinEntrar(Mensaje m) {
        if (m.getComando() == Comando.PING) {
            enviar(new Mensaje(Comando.PONG));
        } else {
            enviar(new Mensaje(Comando.ERROR, "Primero tienes que entrar con tu nombre y contraseña."));
        }
    }

    /**
     * Envía un mensaje a este cliente. Si la conexión ya está cerrada, no hace nada.
     *
     * @param mensaje el mensaje
     */
    @Override
    public synchronized void enviar(Mensaje mensaje) {
        salida.print(mensaje.toLinea() + "\n");   // siempre "\n", también en Windows
        salida.flush();
    }

    /** Cierra la conexión. Si el hilo estaba esperando una línea, readLine() termina y el hilo acaba. */
    public void cerrar() {
        try {
            socket.close();
        } catch (IOException e) {
            // ya estaba cerrado: no hay nada más que hacer
        }
    }

    // Getters
    /** @return el nombre con el que ha entrado, o null si aún no ha hecho LOGIN */
    @Override
    public String getNombre() {
        return nombre;
    }

    @Override
    public String getDireccion() {
        return socket.getInetAddress().getHostAddress();
    }
}