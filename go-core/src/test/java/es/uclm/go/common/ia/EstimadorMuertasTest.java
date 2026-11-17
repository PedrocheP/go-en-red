package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de EstimadorMuertas. */
class EstimadorMuertasTest {

    @Test
    void marcaLasPiedrasMuertasDeUnaPartidaTerminada() {
        // Cuatro zonas de 12 a 16 casillas. Muertas: blancas en (1,1), (1,6) y (1,7) dentro
        // de las negras, y negras en (6,2) y (7,6) dentro de las blancas
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA,
                "...XO....",
                ".O.XO....",
                "...XO.X..",
                "...XO....",
                "XXXXOOOOO",
                "...XO....",
                ".O.XO..X.",
                ".O.XO....",
                "...XO....");

        Set<Point> muertas = EstimadorMuertas.estimar(g, 1000, new Random(1));

        assertEquals(Set.of(new Point(1, 1), new Point(1, 6), new Point(1, 7),
                new Point(6, 2), new Point(7, 6)), muertas);
    }

    @Test
    void sinPiedrasMuertasNoMarcaNinguna() {
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA,
                "...XO....",
                "...XO....",
                "...XO....",
                "...XO....",
                "XXXXOOOOO",
                "...XO....",
                "...XO....",
                "...XO....",
                "...XO....");

        Set<Point> muertas = EstimadorMuertas.estimar(g, 1000, new Random(1));

        assertTrue(muertas.isEmpty(), "Ha marcado como muertas: " + muertas);
    }
}
