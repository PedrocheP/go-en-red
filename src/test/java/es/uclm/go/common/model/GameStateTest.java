package es.uclm.go.common.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de GameState.copiar. */
class GameStateTest {

    @Test
    void laCopiaTieneLoMismoYEsIndependiente() {
        GameState g = new GameState(9, 6.5);
        GoRules.jugar(g, Piedra.NEGRA, new Point(1, 0));
        GoRules.jugar(g, Piedra.BLANCA, new Point(0, 0));
        GoRules.jugar(g, Piedra.NEGRA, new Point(0, 1));   // captura
        GoRules.pasar(g, Piedra.BLANCA);

        GameState copia = g.copiar();

        assertEquals(g.getTablero().toString(), copia.getTablero().toString());
        assertEquals(Piedra.NEGRA, copia.getTurno());
        assertEquals(1, copia.getCapturas(Piedra.NEGRA));
        assertEquals(1, copia.getPasesConsecutivos());
        assertEquals(g.getNumeroJugada(), copia.getNumeroJugada());
        assertEquals(6.5, copia.getKomi());

        GoRules.jugar(copia, Piedra.NEGRA, new Point(4, 4));   // cambiar la copia no toca el original
        assertEquals(Piedra.VACIA, g.getTablero().get(new Point(4, 4)));
        assertEquals(Piedra.NEGRA, g.getTurno());
    }

    @Test
    void laCopiaConservaElHistorialParaElKo() {
        // Ko: negras (1,0) (0,1) (1,2) y blancas (2,0) (3,1) (2,2); blancas juegan (1,1) y negras capturan en (2,1)
        GameState g = new GameState(9, 7.5);
        int[][] jugadas = {{1, 0}, {2, 0}, {0, 1}, {3, 1}, {1, 2}, {2, 2}, {8, 8}, {1, 1}, {2, 1}};
        for (int[] j : jugadas) {
            assertTrue(GoRules.jugar(g, g.getTurno(), new Point(j[0], j[1])).esValida());
        }

        GameState copia = g.copiar();

        assertFalse(GoRules.esLegal(copia, Piedra.BLANCA, new Point(1, 1)), "La copia debe saber que es ko");
    }
}
