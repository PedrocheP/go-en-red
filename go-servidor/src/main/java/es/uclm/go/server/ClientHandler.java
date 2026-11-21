package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Atiende a un cliente conectado con dos hilos virtuales:
 * <ul>
 *   <li>el <b>lector</b> lee sus mensajes línea a línea y se los pasa a la Sala;</li>
 *   <li>el <b>escritor</b> saca de una cola los mensajes para él y los escribe en el canal.</li>
 * </ul>
 * Así {@link #enviar(Mensaje)} nunca espera a la red: solo deja el mensaje en la cola. Es
 * importante porque la Sala envía con su cerrojo cogido, y escribir directamente en el socket
 * de un cliente con la red lenta dejaría parado al servidor entero. Si un cliente no lee y su
 * cola se llena, se le desconecta.
 * <p>
 * No sabe por dónde llegan las líneas: lo hace un {@link CanalLineas} (un socket TCP para el
 * programa de escritorio, un WebSocket para el navegador). Solo el escritor escribe en él; si
 * el canal necesita enviar algo por su cuenta (un pong, un cierre), lo pide con una marca en
 * la misma cola, así que no hacen falta cerrojos.
 * <p>
 * Los hilos virtuales son hilos muy ligeros que gestiona Java en lugar del sistema operativo:
 * se pueden tener miles esperando datos sin gastar apenas memoria.
 */
public final class ClientHandler implements Participante {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(ClientHandler.class);

    /** Mensajes que pueden esperar en la cola. Un espectador que llega recibe de golpe toda la partida. */
    static final int CAPACIDAD_COLA = 4096;
    /** Caracteres que puede tener como mucho una línea enviada por un cliente. */
    static final int LONGITUD_MAXIMA_LINEA = 4096;
    /** Marca en la cola: al llegar a ella el escritor envía lo pendiente y termina. */
    private static final String FIN_DE_COLA = new String("FIN");   // un objeto propio: se compara con ==
    /** Marca en la cola: al llegar a ella el escritor envía lo que el canal tenga pendiente por su cuenta. */
    private static final String ENCARGO_DEL_CANAL = new String("ENCARGO");   // igual: se compara con ==
    /** Al echar a un cliente, cuánto se espera a que el escritor le envíe el motivo. */
    private static final long ESPERA_DESPEDIDA_MS = 1000;

    // Atributos
    private final CanalLineas canal;
    private final Sala sala;
    private final BlockingQueue<String> cola;
    private final String direccion;
    private volatile String nombre;       // null hasta que entra con LOGIN
    private volatile Thread escritor;     // null hasta iniciar()
    private volatile Thread lector;       // null hasta iniciar()
    private volatile boolean cerrado;
    private boolean despedido;            // se ha ido a propósito, con BYE (solo lo usa el lector)
    private boolean saludado;             // ha enviado HELLO con una versión válida (solo lo usa el lector)
    private volatile boolean terminado;   // el lector ha acabado: ya no atiende a nadie
    private volatile boolean expulsadoPorLento;

    // Constructores
    /**
     * Atiende a un cliente por un socket TCP, en UTF-8. Empieza a atender con iniciar().
     *
     * @param socket la conexión con el cliente
     * @param sala   la sala del servidor
     * @throws IOException si no se pueden abrir los canales del socket
     */
    public ClientHandler(Socket socket, Sala sala) throws IOException {
        this(socket, socket.getInputStream(), sala, CAPACIDAD_COLA);
    }

    /**
     * Igual que el anterior, pero leyendo de otro canal: el servidor, para distinguir una
     * conexión cifrada, ya ha leído su primer byte y se lo devuelve delante.
     *
     * @param entrada lo que envía el cliente
     */
    public ClientHandler(Socket socket, InputStream entrada, Sala sala) throws IOException {
        this(socket, entrada, sala, CAPACIDAD_COLA);
    }

    /**
     * Atiende a un cliente por un canal cualquiera (un WebSocket, por ejemplo).
     *
     * @param canal por dónde se habla con el cliente
     * @param sala  la sala del servidor
     */
    public ClientHandler(CanalLineas canal, Sala sala) {
        this(canal, sala, CAPACIDAD_COLA);
    }

    /**
     * Igual que el anterior, pero eligiendo el tamaño de la cola (los tests usan una pequeña).
     *
     * @param capacidadCola cuántos mensajes pueden esperar a ser enviados
     */
    ClientHandler(Socket socket, Sala sala, int capacidadCola) throws IOException {
        this(socket, socket.getInputStream(), sala, capacidadCola);
    }

    private ClientHandler(Socket socket, InputStream entrada, Sala sala, int capacidadCola) throws IOException {
        this(new CanalSocket(socket, entrada, LONGITUD_MAXIMA_LINEA), sala, capacidadCola);
    }

    /**
     * Igual que {@link #ClientHandler(CanalLineas, Sala)}, pero eligiendo el tamaño de la cola.
     *
     * @param capacidadCola cuántos mensajes pueden esperar a ser enviados
     */
    ClientHandler(CanalLineas canal, Sala sala, int capacidadCola) {
        this.canal = canal;
        this.sala = sala;
        this.direccion = canal.getDireccion();
        this.cola = new ArrayBlockingQueue<>(capacidadCola);
        canal.setAvisoAlEscritor(this::avisarAlEscritor);
    }

    // Metodos
    /** Arranca el hilo lector y el hilo escritor. */
    public void iniciar() {
        String origen = canal.getOrigen();
        escritor = Thread.ofVirtual().name("Escritor " + origen).start(this::escribir);
        lector = Thread.ofVirtual().name("Lector " + origen).start(this::leer);
    }

    /** Bucle del lector: lee líneas hasta que el cliente se despide o se corta la conexión. */
    private void leer() {
        try {
            String linea;
            boolean seguir = true;
            while (seguir && (linea = canal.leerLinea()) != null) {
                seguir = procesarLinea(linea);
            }
        } catch (IOException e) {
            // La conexión se ha cortado (el cliente cerró la ventana, se cayó la red...),
            // lleva demasiado tiempo callado o ha enviado una línea demasiado larga
        } finally {
            if (nombre != null && despedido) {
                sala.despedir(this);   // ha cerrado el programa: si jugaba, pierde ya
            } else if (nombre != null) {
                sala.salir(this);      // se ha cortado: si jugaba, se le espera un rato
            }
            canal.despedirse();        // el WebSocket, con su cierre (si no lo ha pedido ya)
            if (canal.quedanEncargos()) {
                esperarAlEscritor();   // que salga lo pendiente: el cierre o la respuesta al del cliente
            }
            cerrar();
            terminado = true;
        }
    }

    /** Bucle del escritor: espera mensajes en la cola y los escribe en el canal. */
    private void escribir() {
        try {
            while (!cerrado) {
                String linea = cola.take();   // se queda esperando aquí
                if (linea == FIN_DE_COLA) {
                    canal.vaciar();
                    return;
                }
                if (linea == ENCARGO_DEL_CANAL) {
                    canal.atenderEncargos();
                } else {
                    canal.escribirLinea(linea);
                }
                if (cola.isEmpty()) {
                    canal.vaciar();           // si hay más esperando, se envían juntos
                }
            }
        } catch (IOException e) {
            // La conexión se ha cortado
        } catch (InterruptedException e) {
            // cerrar() nos ha despertado para que acabemos
        } finally {
            cerrar();   // el lector se entera (su lectura falla) y saca al cliente de la sala
        }
    }

    /**
     * Procesa una línea recibida. Si tiene un formato incorrecto, responde ERROR
     * y la conexión sigue abierta.
     *
     * @return false si el cliente se despide (BYE)
     */
    private boolean procesarLinea(String linea) {
        if (linea.indexOf('\n') >= 0 || linea.indexOf('\r') >= 0) {
            // Por WebSocket un mensaje puede traer saltos dentro, y por TCP un «\r» suelto. Al
            // reenviarlos (en un CHAT) partirían la línea en dos; el constructor de Mensaje ya no
            // lo deja, pero fallaría a mitad de lo que esté haciendo la Sala: mejor, a la entrada
            enviar(new Mensaje(Comando.ERROR, "Mensaje no válido: no puede llevar saltos de línea."));
            return true;
        }
        try {
            Mensaje m = Mensaje.parsear(linea);
            if (m.getComando() == Comando.BYE) {
                despedido = true;
                return false;
            }
            if (!saludado) {
                return procesarSaludo(m);
            }
            if (m.getComando() == Comando.HELLO) {
                enviar(new Mensaje(Comando.ERROR, "Ya has enviado el saludo."));
                return true;
            }
            if (nombre == null && m.getComando() == Comando.LOGIN) {
                // Sin el cerrojo: Sala.entrar() lo coge solo en los pasos rápidos (ver su Javadoc)
                String candidato = m.getCampo(0);
                if (sala.entrar(this, candidato, m.getResto(1))) {
                    nombre = candidato;
                }
                return true;
            }
            if (nombre == null) {
                procesarSinEntrar(m);
            } else {
                sala.procesar(this, m);   // la Sala coge su cerrojo cuando el mensaje lo necesita
            }
        } catch (IllegalArgumentException e) {
            // El motivo puede repetir trozos de lo recibido: sin saltos de línea, que no caben en un campo
            enviar(new Mensaje(Comando.ERROR, "Mensaje no válido: " + e.getMessage().replaceAll("[\\r\\n]", " ")));
        }
        return true;
    }

    /**
     * Lo primero que debe enviar un cliente es HELLO con la versión del protocolo que habla.
     * Si es la nuestra, se le contesta con HELLO y lo que admite el servidor. Si es otra, o
     * envía cualquier otra cosa (un cliente antiguo empieza por LOGIN), se le explica y se le echa.
     *
     * @return false si hay que cerrar la conexión
     */
    private boolean procesarSaludo(Mensaje m) {
        if (m.getComando() == Comando.PING) {
            enviar(new Mensaje(Comando.PONG));
            return true;
        }
        if (m.getComando() != Comando.HELLO) {
            // Un cliente de la versión 1 muestra el texto de LOGIN_ERROR en su ventana de entrada
            Comando respuesta = m.getComando() == Comando.LOGIN ? Comando.LOGIN_ERROR : Comando.ERROR;
            despedir(new Mensaje(respuesta, "Tu programa es de una versión anterior a la del servidor. "
                    + "Descarga la versión nueva para poder entrar."));
            return false;
        }
        int version;
        try {
            version = m.getEntero(0);
        } catch (IllegalArgumentException e) {
            despedir(new Mensaje(Comando.ERROR, "El saludo debe indicar la versión del protocolo."));
            return false;
        }
        if (version != Protocol.VERSION) {
            despedir(new Mensaje(Comando.ERROR, "El servidor usa la versión " + Protocol.VERSION
                    + " del protocolo y tu programa la " + version + ". "
                    + (version < Protocol.VERSION ? "Descarga la versión nueva del juego."
                    : "El servidor está sin actualizar.")));
            return false;
        }
        saludado = true;
        enviar(new Mensaje(Comando.HELLO, String.valueOf(Protocol.VERSION),
                String.join(Protocol.SEPARADOR_ELEMENTO, Protocol.CAPACIDADES)));
        return true;
    }

    /**
     * Envía un último mensaje y espera un momento a que el escritor lo mande de verdad; si se
     * cerrara el socket sin esperar, el mensaje se quedaría en la cola y el cliente no sabría
     * por qué se le echa. Solo lo llama el lector, justo antes de terminar.
     */
    private void despedir(Mensaje motivo) {
        LOG.info("Se rechaza a {}: {}", direccion, motivo.getResto(0));
        enviar(motivo);
        canal.despedirse();   // detrás del motivo: el escritor termina después
        esperarAlEscritor();
    }

    /**
     * Pide al escritor que envíe todo lo que haya en la cola y termine, y espera un momento a
     * que lo haga. Solo lo llama el lector, justo antes de cerrar.
     */
    private void esperarAlEscritor() {
        Thread hilo = escritor;
        if (hilo == null || !cola.offer(FIN_DE_COLA)) {
            return;
        }
        try {
            hilo.join(ESPERA_DESPEDIDA_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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
     * Deja un mensaje en la cola de este cliente; el hilo escritor lo enviará enseguida.
     * Nunca se queda esperando. Si la conexión ya está cerrada, no hace nada. Si la cola está
     * llena (el cliente no está leyendo lo que se le envía), se le desconecta.
     *
     * @param mensaje el mensaje
     */
    @Override
    public void enviar(Mensaje mensaje) {
        encolar(mensaje.toLinea());
    }

    /**
     * Lo llama el canal (desde el hilo lector) cuando tiene algo propio que enviar: deja en la
     * cola la marca para que el escritor se lo pida. Igual que enviar(), nunca espera.
     */
    private void avisarAlEscritor() {
        encolar(ENCARGO_DEL_CANAL);
    }

    /** Deja una línea (o una marca) en la cola; si está llena, desconecta al cliente. */
    private void encolar(String linea) {
        if (cerrado) {
            return;
        }
        if (!cola.offer(linea)) {
            if (!expulsadoPorLento) {
                LOG.warn("{} ({}) no lee lo que se le envía: se le desconecta", nombre, direccion);
            }
            expulsadoPorLento = true;
            cerrar();
        }
    }

    /**
     * Cierra la conexión y para los dos hilos: la lectura del lector falla al cerrarse el canal
     * y al escritor se le despierta. Llamarlo más de una vez no hace nada malo.
     */
    public void cerrar() {
        cerrado = true;
        canal.cerrar();
        Thread hilo = escritor;
        if (hilo != null) {
            hilo.interrupt();
        }
    }

    /**
     * Espera a que el lector termine de atender al cliente (y, si estaba jugando, de apuntar
     * que pierde por desconexión). Se usa al detener el servidor, después de cerrar().
     *
     * @param ms cuánto esperar como mucho
     */
    public void esperarFin(long ms) {
        Thread hilo = lector;
        if (hilo == null) {
            return;
        }
        try {
            hilo.join(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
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
        return direccion;
    }

    /** @return true mientras siga atendiendo al cliente (o aún no haya empezado) */
    public boolean estaVivo() {
        return !terminado;
    }

    /** @return true si se le desconectó porque no leía y se le llenó la cola */
    public boolean isExpulsadoPorLento() {
        return expulsadoPorLento;
    }
}
