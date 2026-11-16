package es.uclm.go.client.gui;

import es.uclm.go.client.Conexion;
import es.uclm.go.client.ConexionListener;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;

import javax.swing.SwingUtilities;

/**
 * El cliente conectado: la conexión, el nombre del jugador y la pantalla que recibe ahora los
 * mensajes. Es el único oyente de la conexión y reparte cada mensaje a la pantalla actual en el
 * hilo de Swing. Como invokeLater respeta el orden de llegada, si una pantalla cambia la pantalla
 * actual al recibir un mensaje (el login al recibir LOGIN_OK), los mensajes siguientes ya le
 * llegan a la nueva sin perderse ninguno.
 */
public final class ClienteGo implements ConexionListener {

    // Atributos
    private final Conexion conexion;
    private final String nombre;
    private final String servidor;
    private final int puerto;
    private PantallaCliente pantalla;   // solo se lee y se cambia en el hilo de Swing

    // Constructores
    /**
     * Crea el cliente y empieza a leer lo que llega del servidor.
     *
     * @param conexion la conexión ya abierta
     * @param nombre   el nombre con el que entra el jugador
     * @param servidor la dirección del servidor (para mostrarla)
     * @param puerto   el puerto del servidor (para mostrarlo)
     * @param primera  la pantalla que recibe los primeros mensajes (el login)
     */
    public ClienteGo(Conexion conexion, String nombre, String servidor, int puerto, PantallaCliente primera) {
        this.conexion = conexion;
        this.nombre = nombre;
        this.servidor = servidor;
        this.puerto = puerto;
        this.pantalla = primera;
        conexion.empezarALeer(this);   // lo último: a partir de aquí pueden llegar mensajes
    }

    // Metodos
    /**
     * Llega desde el HiloLector: lo pasa al hilo de Swing y allí a la pantalla actual. La
     * respuesta al saludo (HELLO) no es cosa de ninguna pantalla: si la versión no fuera la
     * nuestra, el servidor habría contestado con ERROR.
     */
    @Override
    public void mensajeRecibido(Mensaje mensaje) {
        if (mensaje.getComando() == Comando.HELLO) {
            return;
        }
        SwingUtilities.invokeLater(() -> pantalla.recibir(mensaje));
    }

    /** Llega desde el HiloLector: lo pasa al hilo de Swing y allí a la pantalla actual. */
    @Override
    public void conexionPerdida() {
        SwingUtilities.invokeLater(() -> pantalla.conexionPerdida());
    }

    /**
     * Envía un mensaje al servidor. Se puede llamar desde el hilo de Swing (al pulsar un botón).
     *
     * @param mensaje el mensaje
     */
    public void enviar(Mensaje mensaje) {
        conexion.enviar(mensaje);
    }

    /** Se despide del servidor y cierra la conexión. */
    public void cerrar() {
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
}
