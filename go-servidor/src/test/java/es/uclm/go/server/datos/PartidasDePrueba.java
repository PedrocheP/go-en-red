package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.protocol.Protocol;

import java.time.LocalDateTime;
import java.util.List;

/** Crea partidas terminadas sencillas para los tests de los repositorios. */
final class PartidasDePrueba {

    // Constructores
    private PartidasDePrueba() {
    }

    // Metodos
    /**
     * Una partida 9x9 sin movimientos. Si hay ganador, termina por ABANDONO;
     * si es empate (VACIA), termina por PUNTOS 10 a 10.
     */
    static PartidaTerminada terminada(String negras, String blancas, Piedra ganador) {
        boolean empate = ganador == Piedra.VACIA;
        LocalDateTime ahora = LocalDateTime.now();
        return new PartidaTerminada(negras, blancas, ganador,
                empate ? Protocol.MOTIVO_PUNTOS : Protocol.MOTIVO_ABANDONO, 9, 7.5,
                empate ? new Score(10, 10) : null, ahora, ahora, List.of());
    }
}
