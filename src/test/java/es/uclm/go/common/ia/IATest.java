package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de IAAleatoria e IAHeuristica. */
class IATest {

    /** Partida 9x9 con las jugadas indicadas como pares x, y (-1, -1 = pasar), alternando colores. */
    private static GameState posicion(int... xy) {
        GameState g = new GameState(9, 7.5);
        for (int i = 0; i < xy.length; i += 2) {
            if (xy[i] < 0) {
                GoRules.pasar(g, g.getTurno());
            } else {
                GoRules.jugar(g, g.getTurno(), new Point(xy[i], xy[i + 1]));
            }
        }
        return g;
    }

    // IAAleatoria

    @Test
    void laAleatoriaSoloJuegaJugadasLegalesYNoRellenaSusOjos() {
        // Negras se rodean un ojo en (0,0) con (1,0) y (0,1); las blancas juegan lejos
        GameState g = posicion(1, 0, 8, 8, 0, 1, 8, 7);
        IAAleatoria ia = new IAAleatoria(new Random(1));

        for (int i = 0; i < 200; i++) {
            Point p = ia.decidir(g, 0).orElseThrow();
            assertTrue(GoRules.esLegal(g, Piedra.NEGRA, p));
            assertTrue(!p.equals(new Point(0, 0)), "Ha rellenado su propio ojo");
        }
    }

    // IAHeuristica

    @Test
    void laHeuristicaCapturaCuandoPuede() {
        // La piedra blanca de (4,4) solo tiene libre (4,5): las negras pueden capturarla
        GameState g = posicion(3, 4, 4, 4, 5, 4, 0, 8, 4, 3, 8, 0);

        Optional<Point> jugada = new IAHeuristica(new Random(1)).decidir(g, 0);

        assertEquals(new Point(4, 5), jugada.orElseThrow());
    }

    @Test
    void laHeuristicaSalvaSuGrupoEnAtari() {
        // La piedra negra de (4,4) solo tiene libre (4,5): saliendo por ahí tendrá tres libertades
        GameState g = posicion(4, 4, 3, 4, 8, 8, 5, 4, 8, 7, 4, 3);

        Optional<Point> jugada = new IAHeuristica(new Random(1)).decidir(g, 0);

        assertEquals(new Point(4, 5), jugada.orElseThrow());
    }

    @Test
    void meterseEnAtariSinCapturarPuntuaMal() {
        // Blancas en (1,0): si las negras juegan en la esquina (0,0) se quedan con una sola libertad
        GameState g = posicion(8, 8, 1, 0);
        TableroRapido t = TableroRapido.desde(g);
        IAHeuristica ia = new IAHeuristica(new Random(1));

        double esquina = ia.valorar(t, t.casilla(0, 0), TableroRapido.NEGRA, new IAHeuristica.Zonas(t));

        assertTrue(esquina < 0, "Valor de meterse en atari: " + esquina);
    }

    @Test
    void siElRivalPasaYVaGanandoPasaParaTerminar() {
        GameState g = posicion(4, 4, -1, -1);   // negras juegan, blancas pasan: le toca a negras

        assertTrue(new IAHeuristica(new Random(1)).decidir(g, 0).isEmpty());
    }

    @Test
    void laHeuristicaGanaALaAleatoriaSinJugarNuncaIlegal() {
        int victorias = 0;
        for (int i = 0; i < 10; i++) {
            JugadorIA facil = new IAHeuristica(new Random(i));
            JugadorIA aleatoria = new IAAleatoria(new Random(100 + i));
            boolean facilConNegras = i % 2 == 0;
            Piedra ganador = facilConNegras ? Enfrentamiento.jugar(9, facil, aleatoria, 0)
                    : Enfrentamiento.jugar(9, aleatoria, facil, 0);
            if (ganador == (facilConNegras ? Piedra.NEGRA : Piedra.BLANCA)) {
                victorias++;
            }
        }
        assertTrue(victorias >= 9, "La heurística solo ha ganado " + victorias + " de 10");
    }
}
