package es.uclm.go.server;

import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * El servidor del juego: escucha en un puerto y, por cada cliente que se conecta,
 * arranca un ClientHandler (con sus dos hilos virtuales, uno para leer y otro para escribir).
 * La aceptación de conexiones va en su propio hilo para que quien llama a iniciar()
 * (por ejemplo, la ventana del servidor) no se quede bloqueado.
 */
public final class GoServer {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(GoServer.class);

    /** Al detener, cuánto se espera a que cada cliente termine de salir de la sala. */
    private static final long ESPERA_FIN_CLIENTE_MS = 1000;

    /** Clientes conectados a la vez que se admiten como mucho. */
    public static final int MAXIMO_CONEXIONES = 500;

    // Atributos
    private final int puerto;
    private final int tiempoSinNoticiasMs;
    private final Sala sala;
    private final GuardadorPartidas guardador;
    private final List<ClientHandler> clientes = new ArrayList<>();
    private final List<BotResidente> bots = new ArrayList<>();
    private ServerSocket servidor;          // null hasta iniciar()
    private volatile boolean activo;
    private int maximoConexiones = MAXIMO_CONEXIONES;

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
        this.guardador = GuardadorPartidas.enSegundoPlano(repositorio);
        this.sala = new Sala(repositorio, guardador);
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
        LOG.info("Servidor iniciado en el puerto {}", getPuerto());
    }

    /** Bucle del hilo aceptador: espera clientes hasta que se detiene el servidor. */
    private void aceptarConexiones() {
        while (activo) {
            try {
                Socket socket = servidor.accept();   // se queda esperando aquí
                socket.setSoTimeout(tiempoSinNoticiasMs);   // readLine() falla si el cliente se queda mudo
                // Sin el algoritmo de Nagle: cada mensaje sale en el momento. Con él, un mensaje
                // pequeño esperaba a que el cliente confirmara el anterior (hasta 40 ms por jugada)
                socket.setTcpNoDelay(true);
                ClientHandler cliente = new ClientHandler(socket, sala);
                synchronized (clientes) {
                    if (!activo) {        // se ha detenido justo mientras llegaba este cliente
                        cliente.cerrar();
                        return;
                    }
                    clientes.removeIf(c -> !c.estaVivo());   // olvidamos los que ya terminaron
                    if (clientes.size() >= maximoConexiones) {
                        LOG.warn("Servidor lleno ({} clientes): se rechaza a {}", clientes.size(),
                                socket.getRemoteSocketAddress());
                        rechazarPorLleno(socket);
                        continue;
                    }
                    clientes.add(cliente);
                }
                cliente.iniciar();
            } catch (IOException e) {
                // Si se ha detenido el servidor, accept() falla al cerrar el puerto: salimos.
                // Si no, ha fallado una conexión concreta y seguimos esperando otras.
                if (activo) {
                    LOG.warn("No se pudo atender una conexión nueva: {}", e.toString());
                }
            }
        }
    }

    /** Dice al cliente que no cabe nadie más y cierra su conexión. */
    private static void rechazarPorLleno(Socket socket) {
        try (socket) {
            String linea = new Mensaje(Comando.ERROR, "El servidor está lleno. Inténtalo más tarde.").toLinea() + "\n";
            socket.getOutputStream().write(linea.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // se ha ido antes de que se lo dijéramos
        }
    }

    /**
     * Mete en la sala un bot residente de cada nivel, para que siempre haya alguien con quien
     * jugar. Usa la base de datos (los bots tienen cuenta y Elo), así que puede tardar: mejor
     * llamarlo fuera del hilo de Swing.
     *
     * @return cuántos bots han entrado
     */
    public int anadirBots() {
        int dentro = 0;
        for (BotResidente.Nivel nivel : BotResidente.Nivel.values()) {
            BotResidente bot = new BotResidente(nivel, sala);
            if (bot.iniciar()) {
                synchronized (bots) {
                    bots.add(bot);
                }
                dentro++;
            }
        }
        LOG.info("{} bots residentes en la sala", dentro);
        return dentro;
    }

    /**
     * Indica cuántos clientes se admiten a la vez. Hay que llamarlo antes de iniciar().
     *
     * @param maximo el número máximo de clientes conectados
     */
    public void setMaximoConexiones(int maximo) {
        this.maximoConexiones = maximo;
    }

    /**
     * Cierra el puerto, desconecta a todos los clientes y espera a que se guarden las partidas
     * pendientes (las que estaban a medias terminan por desconexión). Un servidor detenido
     * no se puede volver a iniciar: hay que crear otro.
     */
    public void detener() {
        if (!activo) {
            return;
        }
        List<ClientHandler> cerrados;
        synchronized (clientes) {   // así el aceptador no puede añadir a nadie mientras cerramos
            activo = false;
            for (ClientHandler c : clientes) {
                c.cerrar();
            }
            cerrados = new ArrayList<>(clientes);
            clientes.clear();
        }
        for (ClientHandler c : cerrados) {
            c.esperarFin(ESPERA_FIN_CLIENTE_MS);   // que le dé tiempo a entregar su partida al guardador
        }
        sala.cerrar();        // ya no queda nadie: se anulan las tareas programadas
        synchronized (bots) {
            bots.forEach(BotResidente::cerrar);
        }
        guardador.cerrar();
        try {
            servidor.close();   // desbloquea el accept() del hilo aceptador
        } catch (IOException e) {
            // ya estaba cerrado
        }
        LOG.info("Servidor detenido");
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