package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pruebas de EntradaRed: cada plano marca lo que dice su descripción, desde el punto de vista del que juega. */
class EntradaRedTest {

    // Constantes
    private static final int N = 81;

    // Metodos
    private static float plano(float[] e, int plano, int x, int y) {
        return e[plano * N + y * 9 + x];
    }

    @Test
    void tableroVacioJueganNegras() {
        float[] e = EntradaRed.desde(new GameState(9, 7.5));
        assertEquals(EntradaRed.PLANOS * N, e.length);
        float suma = 0;
        for (int p = 0; p < 8; p++) {
            for (int c = 0; c < N; c++) {
                suma += e[p * N + c];
            }
        }
        assertEquals(0, suma, "sin piedras, ni ilegales, ni última jugada");
        assertEquals(1, plano(e, 8, 4, 4), "juegan negras");
        assertEquals(1, plano(e, 9, 0, 8), "plano de unos");
    }

    @Test
    void lasPiedrasSeVenDesdeElQueJuega() {
        GameState g = new GameState(9, 7.5);
        GoRules.jugar(g, Piedra.NEGRA, new Point(2, 3));
        float[] e = EntradaRed.desde(g);   // juegan blancas
        assertEquals(0, plano(e, 0, 2, 3), "no es suya");
        assertEquals(1, plano(e, 1, 2, 3), "es del rival");
        assertEquals(1, plano(e, 7, 2, 3), "es la última jugada");
        assertEquals(0, plano(e, 8, 0, 0), "juegan blancas");
    }

    @Test
    void marcaAtarisLibertadesEIlegales() {
        // Blancas en (1,0) rodeada por tres negras: atari. La esquina (0,0), suicidio para blancas
        GameState g = PosicionesDePrueba.desde(Piedra.BLANCA,
                ".OX......",
                "XX.......",
                ".........",
                ".........",
                ".........",
                ".........",
                ".........",
                ".........",
                ".......XO");
        float[] e = EntradaRed.desde(g);
        assertEquals(1, plano(e, 0, 1, 0), "propia");
        assertEquals(1, plano(e, 3, 1, 0), "propia en atari");
        assertEquals(1, plano(e, 2, 0, 0), "esquina ilegal (suicidio)");
        assertEquals(1, plano(e, 6, 7, 8), "la negra de abajo tiene dos libertades");
        assertEquals(1, plano(e, 3, 8, 8), "la blanca de la esquina, en atari");
        assertEquals(0, plano(e, 5, 8, 8));
    }

    @Test
    void trasUnPaseNoHayUltimaJugada() {
        GameState g = new GameState(9, 7.5);
        GoRules.jugar(g, Piedra.NEGRA, new Point(4, 4));
        GoRules.pasar(g, Piedra.BLANCA);
        float[] e = EntradaRed.desde(g);
        float suma = 0;
        for (int c = 0; c < N; c++) {
            suma += e[7 * N + c];
        }
        assertEquals(0, suma);
    }
}
