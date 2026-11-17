package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.client.ConexionListener;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Protocol.Comando;

import javax.swing.SwingUtilities;
import java.io.IOException;

/**
 * El cliente conectado: la conexión, el nombre del jugador y la pantalla que recibe ahora los
 * mensajes. Es el único oyente de la conexión y reparte cada mensaje a la pantalla actual en el
 * hilo de Swing. Como invokeLater respeta el orden de llegada, si una pantalla cambia la pantalla
 * actual al recibir un mensaje (el login al recibir LOGIN_OK), los mensajes siguientes ya le
 * llegan a la nueva sin perderse ninguno.
 * <p>
 * Si la conexión se corta después de haber entrado, no se rinde a la primera: un hilo aparte
 * vuelve a conectar y a entrar con el mismo nombre y contraseña, con esperas cada vez más
 * largas, mientras dure el plazo. La pantalla actual se entera con reconectando() y, si sale
 * bien, con reconectado(); si se acaba el plazo, con conexionPerdida(). El servidor espera a un
 * jugador desconectado, así que quien vuelve a tiempo sigue con su partida.
 */
public final class ClienteGo implements ConexionListener {

    /** Cómo va el intento de volver a entrar con la conexión nueva. */
    private enum Intento { NINGUNO, PENDIENTE, DENTRO, FALLIDO }

    // Constantes
    /**
     * Cuánto se sigue intentando reconectar: lo que tarda el servidor en notar que nos hemos
     * ido (hasta entonces contesta "ya está conectado") más lo que nos espera en la partida.
     */
    private static final long PLAZO_MS = Protocol.TIEMPO_SIN_NOTICIAS_MS + Protocol.PLAZO_RECONEXION_S * 1000L;
    private static final long ESPERA_INICIAL_MS = 500;
    private static final long ESPERA_MAXIMA_MS = 8000;
    /** Cuánto se espera la respuesta al LOGIN de un intento antes de darlo por fallido. */
    private static final long ESPERA_RESPUESTA_MS = 5000;

    // Atributos
    private volatile Conexion conexion;
    private final String nombre;
    private final String contrasena;    // null = no se intenta reconectar
    private final String servidor;
    private final int puerto;
    private PantallaCliente pantalla;   // solo se lee y se cambia en el hilo de Swing
    private final Object cerrojo = new Object();   // protege lo que sigue, que usan varios hilos
    private boolean dentro;             // ya hemos entrado alguna vez (ha llegado LOGIN_OK)
    private boolean cerrado;            // hemos cerrado nosotros: nada de reconectar
    private Thread reconector;          // null si no se está reconectando
    private Intento intento = Intento.NINGUNO;
    private boolean cortadaAlVolver;    // la conexión nueva se ha cortado nada más entrar
    private long plazoMs = PLAZO_MS;
    private long esperaInicialMs = ESPERA_INICIAL_MS;

    // Constructores
    /**
     * Crea el cliente y empieza a leer lo que llega del servidor. Si se corta la conexión, no
     * intenta reconectar (no sabe la contraseña).
     *
     * @param conexion la conexión ya abierta
     * @param nombre   el nombre con el que entra el jugador
     * @param servidor la dirección del servidor (para mostrarla)
     * @param puerto   el puerto del servidor (para mostrarlo)
     * @param primera  la pantalla que recibe los primeros mensajes (el login)
     */
    public ClienteGo(Conexion conexion, String nombre, String servidor, int puerto, PantallaCliente primera) {
        this(conexion, nombre, null, servidor, puerto, primera);
    }

    /**
     * Crea el cliente y empieza a leer lo que llega del servidor.
     *
     * @param conexion   la conexión ya abierta
     * @param nombre     el nombre con el que entra el jugador
     * @param contrasena su contraseña, para volver a entrar si se corta la conexión
     * @param servidor   la dirección del servidor
     * @param puerto     el puerto del servidor
     * @param primera    la pantalla que recibe los primeros mensajes (el login)
     */
    public ClienteGo(Conexion conexion, String nombre, String contrasena, String servidor, int puerto,
                     PantallaCliente primera) {
        this.conexion = conexion;
        this.nombre = nombre;
        this.contrasena = contrasena;
        this.servidor = servidor;
        this.puerto = puerto;
        this.pantalla = primera;
        conexion.empezarALeer(this);   // lo último: a partir de aquí pueden llegar mensajes
    }

    // Metodos
    /**
     * Llega desde el HiloLector: lo pasa al hilo de Swing y allí a la pantalla actual. La
     * respuesta al saludo (HELLO) no es cosa de ninguna pantalla: si la versión no fuera la
     * nuestra, el servidor habría contestado con ERROR. Mientras se está volviendo a entrar,
     * la respuesta al LOGIN tampoco: se la queda el hilo que reconecta.
     */
    @Override
    public void mensajeRecibido(Mensaje mensaje) {
        Comando comando = mensaje.getComando();
        if (comando == Comando.HELLO) {
            return;
        }
        synchronized (cerrojo) {
            if (intento == Intento.PENDIENTE) {
                if (comando == Comando.LOGIN_OK) {
                    intento = Intento.DENTRO;
                    // Aquí, y no en el hilo que reconecta: así la pantalla se entera antes de
                    // que le lleguen los mensajes que vienen detrás (PLAYERS, START...)
                    SwingUtilities.invokeLater(() -> pantalla.reconectado());
                } else if (comando == Comando.LOGIN_ERROR || comando == Comando.ERROR) {
                    intento = Intento.FALLIDO;   // por ejemplo, el servidor aún nos cree conectados
                }
                cerrojo.notifyAll();
                return;
            }
            if (comando == Comando.LOGIN_OK) {
                dentro = true;
            }
        }
        SwingUtilities.invokeLater(() -> pantalla.recibir(mensaje));
    }

    /**
     * Llega desde el HiloLector cuando se corta la conexión. Si ya habíamos entrado y sabemos
     * la contraseña, se intenta reconectar; si no, se avisa a la pantalla actual.
     */
    @Override
    public void conexionPerdida() {
        synchronized (cerrojo) {
            if (cerrado) {
                return;
            }
            if (reconector != null) {
                // Se ha cortado la conexión de un intento: que el hilo que reconecta pruebe otra vez
                if (intento == Intento.PENDIENTE) {
                    intento = Intento.FALLIDO;
                    cerrojo.notifyAll();
                } else if (intento == Intento.DENTRO) {
                    cortadaAlVolver = true;   // habíamos vuelto y se ha cortado de nuevo: se sigue intentando
                }
                return;
            }
            if (dentro && contrasena != null) {
                reconector = new Thread(this::reconectar, "Reconectando con el servidor");
                reconector.setDaemon(true);
                reconector.start();
                return;
            }
        }
        SwingUtilities.invokeLater(() -> pantalla.conexionPerdida());
    }

    /**
     * Bucle del hilo que reconecta: conecta, entra y espera la respuesta; si algo falla, espera
     * (cada vez el doble, hasta un máximo) y prueba otra vez, hasta que se acabe el plazo.
     */
    private void reconectar() {
        SwingUtilities.invokeLater(() -> pantalla.reconectando());
        long limite = System.currentTimeMillis() + plazoMs;
        long espera = esperaInicialMs;
        boolean conseguido = false;
        try {
            while (!conseguido && System.currentTimeMillis() < limite) {
                Thread.sleep(espera);
                espera = Math.min(espera * 2, ESPERA_MAXIMA_MS);
                conseguido = intentarEntrar();
                synchronized (cerrojo) {
                    if (conseguido && cortadaAlVolver) {
                        conseguido = false;
                        SwingUtilities.invokeLater(() -> pantalla.reconectando());
                    }
                    cortadaAlVolver = false;
                    if (conseguido) {
                        reconector = null;   // desde aquí, otro corte arranca otra reconexión
                        intento = Intento.NINGUNO;
                    }
                }
            }
        } catch (InterruptedException e) {
            // cerrar() nos ha interrumpido: ya no hay que reconectar
        }
        boolean avisar;
        synchronized (cerrojo) {
            if (!conseguido) {
                reconector = null;
                intento = Intento.NINGUNO;
            }
            avisar = !conseguido && !cerrado;
        }
        if (avisar) {
            SwingUtilities.invokeLater(() -> pantalla.conexionPerdida());
        }
    }

    /**
     * Un intento: abre una conexión nueva, envía LOGIN y espera la respuesta.
     *
     * @return true si hemos vuelto a entrar
     */
    private boolean intentarEntrar() throws InterruptedException {
        Conexion nueva;
        try {
            nueva = Conexion.abrir(servidor, puerto, conexion.getHuellas());   // cifrada si lo era
        } catch (IOException e) {
            return false;   // el servidor sigue sin responder
        }
        synchronized (cerrojo) {
            if (cerrado) {
                nueva.cerrar();
                return false;
            }
            conexion = nueva;
            intento = Intento.PENDIENTE;
        }
        nueva.empezarALeer(this);
        nueva.enviar(new Mensaje(Comando.LOGIN, nombre, contrasena));
        synchronized (cerrojo) {
            long limite = System.currentTimeMillis() + ESPERA_RESPUESTA_MS;
            while (intento == Intento.PENDIENTE && System.currentTimeMillis() < limite) {
                cerrojo.wait(Math.max(1, limite - System.currentTimeMillis()));
            }
            if (intento == Intento.DENTRO) {
                return true;
            }
            intento = Intento.NINGUNO;
        }
        nueva.cerrar();   // no ha valido: se cierra sin avisar a nadie y se probará con otra
        return false;
    }

    /**
     * Envía un mensaje al servidor. Se puede llamar desde el hilo de Swing (al pulsar un botón).
     * Mientras se está reconectando, el mensaje se pierde.
     *
     * @param mensaje el mensaje
     */
    public void enviar(Mensaje mensaje) {
        conexion.enviar(mensaje);
    }

    /** Se despide del servidor y cierra la conexión. Si se estaba reconectando, deja de intentarlo. */
    public void cerrar() {
        synchronized (cerrojo) {
            cerrado = true;
            if (reconector != null) {
                reconector.interrupt();
            }
        }
        conexion.cerrar();
    }

    /**
     * Cambia la pantalla que recibe los mensajes. Hay que llamarlo en el hilo de Swing.
     *
     * @param pantalla la nueva pantalla actual
     */
    public void setPantalla(PantallaCliente pantalla) {
        this.pantalla = pantalla;
    }

    /**
     * Para los tests: cambia cuánto se sigue intentando reconectar y la primera espera.
     *
     * @param plazoMs         el plazo total
     * @param esperaInicialMs lo que se espera antes del primer intento
     */
    void setTiemposReconexion(long plazoMs, long esperaInicialMs) {
        synchronized (cerrojo) {
            this.plazoMs = plazoMs;
            this.esperaInicialMs = esperaInicialMs;
        }
    }

    // Getters
    public String getNombre() {
        return nombre;
    }

    public String getServidor() {
        return servidor;
    }

    public int getPuerto() {
        return puerto;
    }

    /** @return la conexión actual con el servidor (cambia cada vez que se reconecta) */
    Conexion getConexion() {
        return conexion;
    }
}
