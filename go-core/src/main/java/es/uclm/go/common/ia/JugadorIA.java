package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Point;

import java.util.Optional;

/**
 * Una inteligencia artificial que juega al Go. Todas las IAs del juego cumplen esta interfaz,
 * así que el modo automático, el juego en local y los torneos de prueba pueden usar cualquiera.
 */
public interface JugadorIA {

    /**
     * Decide qué hacer en una posición. Juega el color al que le toca (estado.getTurno()).
     * No modifica el estado que recibe y nunca devuelve una jugada que GoRules no permita.
     *
     * @param estado   la partida tal como está
     * @param tiempoMs el tiempo que puede pensar, como mucho (las IAs rápidas lo ignoran)
     * @return la intersección donde jugar, o vacío para pasar
     */
    Optional<Point> decidir(GameState estado, long tiempoMs);

    /** @return el nombre de la IA para mostrarlo, por ejemplo "Fácil" */
    String getNombre();
}
