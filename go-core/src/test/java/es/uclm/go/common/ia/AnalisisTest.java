package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalisisTest {

    /** Una fila blanca de 6 piedras en atari entre dos filas negras: su única salida es (7,4). */
    private static final String[] FILA_EN_ATARI = {
            ".........",
            ".........",
            ".........",
            ".XXXXXX..",
            "XOOOOOO..",
            ".XXXXXX..",
            ".........",
            ".........",
            "........."};

    @Test
    void conUnGrupoBlancoQueSePuedeCapturarGananLasNegrasYLaMejorEsCapturarlo() {
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA, FILA_EN_ATARI);

        Analisis a = Analisis.analizar(g, 1000);

        assertEquals(new Point(7, 4), a.getMejor().orElseThrow());
        assertTrue(a.getProbabilidadNegras() > 0.7, "Las negras deberían ir ganando: " + a.getProbabilidadNegras());
        assertTrue(a.getSimulaciones() > 0);
        assertEquals(g.getNumeroJugada(), a.getNumeroJugada());
    }

    @Test
    void laProbabilidadSiempreEsLaDeLasNegrasAunqueLesToqueALasBlancas() {
        GameState g = PosicionesDePrueba.desde(Piedra.BLANCA, FILA_EN_ATARI);

        Analisis a = Analisis.analizar(g, 1000);

        // Aunque juegue blancas, su fila sigue en apuros: las negras van muy por delante (sale 0,85-0,93).
        // Si se devolviera la de quien tiene el turno, saldría al revés (por debajo de 0,15).
        // No se mira qué jugada elige: aquí las blancas pierden hagan lo que hagan, y entre unas 10 000
        // y 40 000 simulaciones (lo que hace con la máquina cargada, con JaCoCo) la búsqueda duda de
        // verdad entre (7,4) y otras; con menos de 5 000 o más de 80 000 elige siempre (7,4)
        assertTrue(a.getMejor().isPresent());
        assertTrue(a.getProbabilidadNegras() > 0.6, "Las negras deberían ir ganando: " + a.getProbabilidadNegras());
    }

    @Test
    void unaPartidaTerminadaNoSePiensaElResultadoEsSeguro() {
        GameState g = new GameState(9, 7.5);
        GoRules.abandonar(g, Piedra.NEGRA);

        Analisis a = Analisis.analizar(g, 5000);

        assertEquals(0.0, a.getProbabilidadNegras());
        assertEquals(0, a.getSimulaciones());
        assertTrue(a.getMejor().isEmpty());
    }

    @Test
    void elMapaQueDevuelveEsUnaCopia() {
        Analisis a = Analisis.analizar(new GameState(9, 7.5), 200);

        a.getPropiedad()[0][0] = 42;

        assertTrue(a.getPropiedad()[0][0] <= 1);
    }
}
