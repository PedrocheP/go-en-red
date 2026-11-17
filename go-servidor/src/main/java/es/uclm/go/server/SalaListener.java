package es.uclm.go.server;

import java.util.List;
import java.util.Map;

/**
 * Quien quiere enterarse de lo que pasa en la Sala (la ventana del servidor).
 * La Sala llama a estos métodos desde los hilos de los clientes y dentro de su cerrojo,
 * así que quien los implemente debe terminar enseguida y no llamar de vuelta a la Sala.
 * Una ventana Swing, además, debe pasar el trabajo a su hilo con SwingUtilities.invokeLater.
 */
public interface SalaListener {

    // Metodos
    /**
     * Ha cambiado algo: alguien ha entrado o salido, o ha cambiado alguna partida.
     *
     * @param conectados cada jugador conectado con su estado (SALA, JUGANDO o MIRANDO), en orden de llegada
     * @param partidas   la foto de las partidas abiertas
     */
    void salaCambiada(Map<String, String> conectados, List<ResumenPartida> partidas);

    /**
     * Ha ocurrido algo que merece quedar en el registro de actividad.
     *
     * @param texto lo que ha pasado, por ejemplo "ana ha entrado (desde 192.168.1.23)"
     */
    void registrar(String texto);

    /**
     * @return true si quiere recibir en cada ResumenPartida una copia del tablero (para dibujar
     *         las partidas en directo). Por defecto no: copiar todos los tableros en cada cambio
     *         cuesta, y un servidor sin ventana no los necesita.
     */
    default boolean conTableros() {
        return false;
    }
}
