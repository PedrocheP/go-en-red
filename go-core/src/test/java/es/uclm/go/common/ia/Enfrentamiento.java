package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.ScoreCalculator;

import java.util.Optional;
import java.util.Set;

/** Para los tests: hace jugar a dos IAs una partida completa y dice quién gana. */
final class Enfrentamiento {

    // Constructores
    private Enfrentamiento() {
    }

    // Metodos
    /**
     * Juega hasta dos pases seguidos (o un máximo de jugadas) y cuenta por área, sin piedras muertas.
     * Cada jugada se aplica con GoRules: si alguna IA propone una jugada ilegal, lanza una excepción.
     *
     * @return NEGRA, BLANCA o VACIA si empatan
     */
    static Piedra jugar(int tamano, JugadorIA negras, JugadorIA blancas, long tiempoMs) {
        GameState g = new GameState(tamano, 7.5);
        int maximo = tamano * tamano * 3;
        for (int i = 0; i < maximo && g.getPasesConsecutivos() < 2; i++) {
            Piedra turno = g.getTurno();
            JugadorIA ia = turno == Piedra.NEGRA ? negras : blancas;
            Optional<Point> decision = ia.decidir(g, tiempoMs);
            if (decision.isEmpty()) {
                GoRules.pasar(g, turno);
            } else {
                ResultadoJugada r = GoRules.jugar(g, turno, decision.get());
                if (r.getTipo() != ResultadoJugada.Tipo.OK) {
                    throw new IllegalStateException(ia.getNombre() + " ha propuesto una jugada ilegal: "
                            + decision.get() + " (" + r.getTipo() + ")");
                }
            }
        }
        return ScoreCalculator.calcular(g.getTablero(), Set.of(), g.getKomi()).getGanador();
    }
}
