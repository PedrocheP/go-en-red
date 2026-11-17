package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;

/**
 * Quien recibe lo que llega del servidor. El HiloLector llama a estos métodos desde su
 * propio hilo (no desde el de Swing): una ventana debe pasarlos a Swing con invokeLater.
 */
public interface ConexionListener {

    // Metodos
    /**
     * Ha llegado un mensaje del servidor.
     *
     * @param mensaje el mensaje, ya leído y separado en campos
     */
    void mensajeRecibido(Mensaje mensaje);

    /** Se ha perdido la conexión sin que la cerráramos nosotros (servidor detenido, red caída...). */
    void conexionPerdida();
}
