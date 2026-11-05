package es.uclm.go.client.gui;

import es.uclm.go.common.protocol.Mensaje;

/**
 * Una ventana del cliente que recibe los mensajes del servidor mientras es la "pantalla actual"
 * (primero el login, luego la sala y, durante una partida, la ventana de juego).
 * ClienteGo llama siempre a estos métodos desde el hilo de Swing, así que pueden tocar
 * los componentes directamente.
 */
public interface PantallaCliente {

    // Metodos
    /**
     * Ha llegado un mensaje del servidor.
     *
     * @param mensaje el mensaje
     */
    void recibir(Mensaje mensaje);

    /** Se ha perdido la conexión con el servidor. */
    void conexionPerdida();
}
