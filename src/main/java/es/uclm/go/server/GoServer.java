package es.uclm.go.server;

import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.common.protocol.Protocol;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/**
 * El servidor del juego: escucha en un puerto y, por cada cliente que se conecta,
 * arranca un ClientHandler. La aceptación de conexiones va en su propio hilo para que
 * quien llama a iniciar() (por ejemplo, la ventana del servidor) no se quede bloqueado.
 */
public final class GoServer {

    // Atributos
    private final int puerto;
    private final int tiempoSinNoticiasMs;
    private final Sala sala;
    private final List<ClientHandler> clientes = new ArrayList<>();
    private ServerSocket servidor;          // null hasta iniciar()
    private volatile boolean activo;

    // Constructores
    /**
     * @param puerto      el puerto en el que escuchar (0 = el sistema elige uno libre)
     * @param repositorio los datos de los jugadores registrados
     */
    public GoServer(int puerto, RepositorioJugadores repositorio) {
        this(puerto, repositorio, Protocol.TIEMPO_SIN_NOTICIAS_MS);
    }

    /**
     * Igual que el anterior, pero eligiendo cuánto silencio se aguanta (los tests usan poco tiempo).
     *
     * @param puerto              el puerto en el que escuchar (0 = el sistema elige uno libre)
     * @param repositorio         los datos de los jugadores registrados
     * @param tiempoSinNoticiasMs si un cliente no envía nada en este tiempo, se le desconecta
     */
    public GoServer(int puerto, RepositorioJugadores repositorio, int tiempoSinNoticiasMs) {
        this.puerto = puerto;
        this.tiempoSinNoticiasMs = tiempoSinNoticiasMs;
        this.sala = new Sala(repositorio);
    }

    // Metodos
    /**
     * Abre el puerto y arranca el hilo que acepta conexiones.
     *
     * @throws IOException si no se puede abrir el puerto (por ejemplo, porque ya está en uso)
     * @throws IllegalStateException si el servidor ya estaba iniciado
     */
    public void iniciar() throws IOException {
        if (activo) {
            throw new IllegalStateException("El servidor ya está iniciado.");
        }
        servidor = new ServerSocket(puerto);
        activo = true;
        Thread aceptador = new Thread(this::aceptarConexiones, "Aceptador de conexiones");
        aceptador.setDaemon(true);   // no impide que el programa termine
        aceptador.start();
    }

    /** Bucle del hilo aceptador: espera clientes hasta que se detiene el servidor. */
    private void aceptarConexiones() {
        while (activo) {
            try {
                Socket socket = servidor.accept();   // se queda esperando aquí
                socket.setSoTimeout(tiempoSinNoticiasMs);   // readLine() falla si el cliente se queda mudo
                ClientHandler cliente = new ClientHandler(socket, sala);
                synchronized (clientes) {
                    if (!activo) {        // se ha detenido justo mientras llegaba este cliente
                        cliente.cerrar();
                        return;
                    }
                    clientes.removeIf(c -> !c.isAlive());   // olvidamos los que ya terminaron
                    clientes.add(cliente);
                }
                cliente.start();
            } catch (IOException e) {
                // Si se ha detenido el servidor, accept() falla al cerrar el puerto: salimos.
                // Si no, ha fallado una conexión concreta y seguimos esperando otras.
            }
        }
    }

    /** Cierra el puerto y desconecta a todos los clientes. */
    public void detener() {
        if (!activo) {
            return;
        }
        synchronized (clientes) {   // así el aceptador no puede añadir a nadie mientras cerramos
            activo = false;
            for (ClientHandler c : clientes) {
                c.cerrar();
            }
            clientes.clear();
        }
        try {
            servidor.close();   // desbloquea el accept() del hilo aceptador
        } catch (IOException e) {
            // ya estaba cerrado
        }
    }

    // Getters
    /** @return el puerto en el que escucha (el real si se pidió el 0 y ya está iniciado) */
    public int getPuerto() {
        return servidor == null ? puerto : servidor.getLocalPort();
    }

    public Sala getSala() {
        return sala;
    }

    public boolean estaActivo() {
        return activo;
    }
}