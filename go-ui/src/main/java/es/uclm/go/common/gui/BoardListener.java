package es.uclm.go.common.gui;

import es.uclm.go.common.model.Point;

/**
 * Quien quiera enterarse de los clics en el tablero implementa esta interfaz.
 * El BoardPanel solo avisa de qué intersección se ha pulsado; qué hacer con ella
 * lo decide quien escucha (la partida local, la ventana de red, la IA...).
 */
public interface BoardListener {

    // Metodos
    /**
     * Se llama cuando el usuario hace clic sobre una intersección del tablero.
     *
     * @param p intersección pulsada (siempre dentro del tablero)
     */
    void alPulsar(Point p);
}
