package es.uclm.go.server;

import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.common.protocol.Tls;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLSocket;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.InetAddress;
import java.net.ProtocolException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * El servidor del juego: escucha en un puerto y, por cada cliente que se conecta,
 * arranca un ClientHandler (con sus dos hilos virtuales, uno para leer y otro para escribir).
 * La aceptación de conexiones va en su propio hilo para que quien llama a iniciar()
 * (por ejemplo, la ventana del servidor) no se quede bloqueado.
 * <p>
 * Con TLS ({@link #setTls}), el cifrado y el texto en claro comparten puerto: un hilo virtual
 * por conexión mira el primer byte y, si es un saludo TLS, cifra la conexión antes de dársela
 * al ClientHandler. Así el aceptador nunca espera a que un cliente hable.
 * <p>
 * Con el PROXY protocol ({@link #setProxyProtocol}), detrás de un reenvío TCP (Tailscale Funnel), cada
 * conexión tiene que empezar por la cabecera que pone el proxy con la IP de verdad del jugador
 * ({@link CabeceraProxy}), antes incluso del primer byte que decide si es TLS. Solo se acepta si la
 * conexión viene de este equipo o de una red privada (el proxy, Docker); si no, o si falta la
 * cabecera, la conexión se cierra: así nadie puede inventarse su IP para saltarse el límite de
 * contraseñas incorrectas.
 */
public final class GoServer {

    /** Qué conexiones admite el servidor. */
    public enum ModoTls {
        /** Solo en claro (como en la práctica). */
        NO,
        /** Cifradas y en claro, por el mismo puerto. */
        ADMITIDO,
        /** Solo cifradas: a quien llega en claro se le explica y se le cierra la conexión. */
        OBLIGATORIO
    }

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(GoServer.class);

    /** Al detener, cuánto se espera a que cada cliente termine de salir de la sala. */
    private static final long ESPERA_FIN_CLIENTE_MS = 1000;

    /** Clientes conectados a la vez que se admiten como mucho. */
    public static final int MAXIMO_CONEXIONES = 500;

    /** Cuánto se espera el primer byte (y el saludo TLS) de una conexión nueva; también la cabecera PROXY. */
    static final int ESPERA_SALUDO_MS = 10_000;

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
    private ModoTls modoTls = ModoTls.NO;
    private CertificadoServidor certificado;   // null si no hay TLS
    private volatile boolean proxyProtocol;   // se lee en los hilos de cada conexión
    private volatile Predicate<InetAddress> esDelProxy = SaludoWebSocket::esDelProxy;
    private volatile int esperaSaludoMs = ESPERA_SALUDO_MS;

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
                if (modoTls == ModoTls.NO && !proxyProtocol) {
                    atender(socket, socket.getInputStream(), socket.getInetAddress().getHostAddress());
                } else {
                    Thread.ofVirtual().name("Saludo " + socket.getRemoteSocketAddress())
                            .start(() -> prepararConexion(socket));
                }
            } catch (IOException e) {
                // Si se ha detenido el servidor, accept() falla al cerrar el puerto: salimos.
                // Si no, ha fallado una conexión concreta y seguimos esperando otras.
                if (activo) {
                    LOG.warn("No se pudo atender una conexión nueva: {}", e.toString());
                }
            }
        }
    }

    /**
     * Atiende una conexión TCP ya preparada (en claro o cifrada).
     *
     * @param entrada   lo que envía el cliente (puede llevar delante un byte ya leído)
     * @param direccion la IP del jugador (la de la conexión o la que ha dicho el proxy)
     */
    private void atender(Socket socket, InputStream entrada, String direccion) throws IOException {
        atender(new CanalSocket(socket, entrada, direccion, ClientHandler.LONGITUD_MAXIMA_LINEA));
    }

    /**
     * Crea el ClientHandler de un canal ya preparado y lo arranca, salvo que el servidor esté
     * lleno o se haya detenido mientras tanto. Por aquí pasan todos los clientes, lleguen por
     * TCP o por WebSocket (los entrega {@link ServidorWeb}): así cuentan todos para el máximo de
     * conexiones y detener() los cierra. No espera a la red salvo para rechazar a alguien (una
     * línea corta, que cabe en el búfer del socket).
     *
     * @param canal por dónde se habla con el cliente, con su tiempo de espera ya puesto
     */
    void atender(CanalLineas canal) {
        ClientHandler cliente = new ClientHandler(canal, sala);
        synchronized (clientes) {
            if (!activo) {        // se ha detenido justo mientras llegaba este cliente
                cliente.cerrar();
                return;
            }
            clientes.removeIf(c -> !c.estaVivo());   // olvidamos los que ya terminaron
            if (clientes.size() >= maximoConexiones) {
                LOG.warn("Servidor lleno ({} clientes): se rechaza a {}", clientes.size(), canal.getOrigen());
                rechazar(canal, "El servidor está lleno. Inténtalo más tarde.");
                return;
            }
            clientes.add(cliente);
        }
        cliente.iniciar();
    }

    /**
     * Lo que se hace con una conexión nueva antes de dársela al ClientHandler, en su propio hilo
     * virtual (el cliente o el proxy pueden tardar): con el PROXY protocol, leer la cabecera y, con
     * TLS, ver si la conexión va cifrada. Si algo falla, la conexión se cierra.
     */
    private void prepararConexion(Socket socket) {
        try {
            String direccion = socket.getInetAddress().getHostAddress();
            if (proxyProtocol) {
                Optional<String> real = direccionDelProxy(socket);
                if (real.isEmpty()) {
                    cerrar(socket);
                    return;
                }
                direccion = real.get();
            }
            if (modoTls == ModoTls.NO) {
                socket.setSoTimeout(tiempoSinNoticiasMs);
                atender(socket, socket.getInputStream(), direccion);
            } else {
                distinguirTls(socket, direccion);
            }
        } catch (IOException e) {
            // No ha dicho nada a tiempo, la cabecera o el saludo TLS han fallado, o se ha ido
            LOG.debug("Conexión descartada antes de empezar ({}): {}", socket.getRemoteSocketAddress(), e.toString());
            cerrar(socket);
        }
    }

    /**
     * Con el PROXY protocol: lee la cabecera que el proxy pone delante de todo, con un plazo total
     * (la espera del saludo), para saber de qué IP viene de verdad el jugador. Solo se le hace caso
     * si la conexión viene del proxy (este equipo o una red privada); a cualquier otra no se la
     * atiende, porque podría traer una cabecera inventada.
     *
     * @return la IP del jugador (la de la conexión si la cabecera dice que no la sabe), o vacío si
     *         no se debe atender la conexión: no viene del proxy o su cabecera no es válida
     */
    private Optional<String> direccionDelProxy(Socket socket) throws IOException {
        InetAddress remota = socket.getInetAddress();
        if (!esDelProxy.test(remota)) {
            LOG.warn("Conexión rechazada: con el PROXY protocol solo se admite al proxy (llega de {})",
                    socket.getRemoteSocketAddress());
            return Optional.empty();
        }
        try {
            Optional<InetAddress> real = CabeceraProxy.leer(new EntradaConPlazo(socket, esperaSaludoMs));
            return Optional.of(real.orElse(remota).getHostAddress());
        } catch (ProtocolException e) {
            LOG.warn("Conexión rechazada desde {}: {}", socket.getRemoteSocketAddress(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Con TLS: lee el primer byte de la conexión. Si empieza un saludo TLS, cifra la conexión
     * (devolviéndole ese byte al motor TLS); si no, es un cliente en claro y el byte se le
     * devuelve delante de lo demás.
     *
     * @param direccion la IP del jugador (la de la conexión o la que ha dicho el proxy)
     */
    private void distinguirTls(Socket socket, String direccion) throws IOException {
        socket.setSoTimeout(esperaSaludoMs);
        InputStream entrada = socket.getInputStream();
        int primero = entrada.read();
        if (primero < 0) {
            socket.close();
            return;
        }
            InputStream leido = new ByteArrayInputStream(new byte[]{(byte) primero});
        if (primero == Tls.PRIMER_BYTE_TLS) {
            SSLSocket cifrado = (SSLSocket) certificado.getContexto().getSocketFactory()
                    .createSocket(socket, leido, true);
            cifrado.setUseClientMode(false);
            cifrado.setEnabledProtocols(new String[]{Tls.PROTOCOLO});
            cifrado.startHandshake();
            cifrado.setSoTimeout(tiempoSinNoticiasMs);
            atender(cifrado, cifrado.getInputStream(), direccion);
        } else if (modoTls == ModoTls.OBLIGATORIO) {
            LOG.info("Conexión en claro rechazada (el servidor exige TLS): {}", socket.getRemoteSocketAddress());
            rechazar(new CanalSocket(socket, entrada, direccion, ClientHandler.LONGITUD_MAXIMA_LINEA),
                    "Este servidor solo admite conexiones cifradas: marca «Conexión cifrada» al entrar.");
        } else {
            socket.setSoTimeout(tiempoSinNoticiasMs);
            atender(socket, new SequenceInputStream(leido, entrada), direccion);
        }
    }

    private static void cerrar(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignorada) {
            // ya estaba cerrada
        }
    }

    /** Le dice al cliente por qué no se le atiende (lleno, sin cifrar...) y cierra su conexión. */
    private static void rechazar(CanalLineas canal, String motivo) {
        try {
            canal.escribirLinea(new Mensaje(Comando.ERROR, motivo).toLinea());
            // Aún no hay escritor propio: el WebSocket envía aquí su cierre 1013, y no solo corta la conexión
            canal.despedirse(CanalWebSocket.CIERRE_REINTENTAR);
            canal.atenderEncargos();
            canal.vaciar();
        } catch (IOException e) {
            // se ha ido antes de que se lo dijéramos
        } finally {
            canal.cerrar();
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
     * Activa el cifrado TLS. Hay que llamarlo antes de iniciar().
     *
     * @param certificado el certificado del servidor (null solo si el modo es NO)
     * @param modo        qué conexiones se admiten
     * @throws IllegalArgumentException si se pide TLS sin certificado
     */
    public void setTls(CertificadoServidor certificado, ModoTls modo) {
        if (modo != ModoTls.NO && certificado == null) {
            throw new IllegalArgumentException("Para usar TLS hace falta un certificado.");
        }
        this.certificado = certificado;
        this.modoTls = modo;
    }

    /**
     * Activa el PROXY protocol: cada conexión tiene que empezar por la cabecera (versión 1 o 2) que
     * pone el proxy delante, y solo se admiten las que vienen de este equipo o de una red privada.
     * Para usarlo detrás de {@code tailscale funnel --tcp ... --proxy-protocol 2}; quien se conecte sin
     * pasar por el proxy no podrá entrar. Hay que llamarlo antes de iniciar().
     *
     * @param activado si se exige la cabecera
     */
    public void setProxyProtocol(boolean activado) {
        this.proxyProtocol = activado;
    }

    /**
     * Para los tests: qué direcciones cuentan como el proxy (por defecto, las de este equipo y las de
     * las redes privadas). Hay que llamarlo antes de iniciar().
     */
    void setEsDelProxy(Predicate<InetAddress> esDelProxy) {
        this.esDelProxy = esDelProxy;
    }

    /** Para los tests: cuánto se espera la cabecera PROXY y el primer byte. Antes de iniciar(). */
    void setEsperaSaludoMs(int esperaMs) {
        this.esperaSaludoMs = esperaMs;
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

    /** @return cuánto silencio se aguanta a un cliente (los del WebSocket, igual que los de TCP) */
    int getTiempoSinNoticiasMs() {
        return tiempoSinNoticiasMs;
    }

    public ModoTls getModoTls() {
        return modoTls;
    }

    /** @return si se exige la cabecera del PROXY protocol */
    public boolean isProxyProtocol() {
        return proxyProtocol;
    }

    /** @return la huella del certificado, o "" si no hay TLS */
    public String getHuella() {
        return certificado == null ? "" : certificado.getHuella();
    }

    public boolean estaActivo() {
        return activo;
    }
}
