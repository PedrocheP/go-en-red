package es.uclm.go.server.datos;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EloTest {

    @Test
    void conElMismoEloSeEsperaUnEmpate() {
        assertEquals(0.5, Elo.esperado(1200, 1200));
    }

    @Test
    void conElMismoEloQuienGanaSube16YQuienPierdeBaja16() {
        assertEquals(1216, Elo.nuevo(1200, 1200, Elo.VICTORIA));
        assertEquals(1184, Elo.nuevo(1200, 1200, Elo.DERROTA));
    }

    @Test
    void unEmpateEntreIgualesNoCambiaNada() {
        assertEquals(1200, Elo.nuevo(1200, 1200, Elo.EMPATE));
    }

    @Test
    void ganarAUnoMasFuerteDaMasPuntosQueGanarAUnoMasDebil() {
        int contraFuerte = Elo.nuevo(1200, 1600, Elo.VICTORIA) - 1200;
        int contraDebil = Elo.nuevo(1200, 800, Elo.VICTORIA) - 1200;

        assertTrue(contraFuerte > 16);
        assertTrue(contraDebil < 16);
        assertTrue(contraDebil >= 0);
    }

    @Test
    void enUnEmpateElMasDebilSube() {
        assertTrue(Elo.nuevo(1100, 1300, Elo.EMPATE) > 1100);
        assertTrue(Elo.nuevo(1300, 1100, Elo.EMPATE) < 1300);
    }
}
