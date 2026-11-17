package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de IAPuct con la red de verdad (la incluida). Se limita el número de visitas, no el
 * tiempo, para que no dependan de la velocidad del ordenador.
 */
class IAPuctTest {

    // Metodos
    private static IAPuct nueva(int visitas, int hilos) {
        return new IAPuct(RedNeuronal.incluida(), visitas, "Prueba", hilos, false, new Random(1),
                new IAHeuristica());
    }

    @Test
    void capturaElGrupoEnAtari() {
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA,
                ".........",
                ".........",
                ".........",
                ".XXXXXX..",
                "XOOOOOO..",
                ".XXXXXX..",
                ".........",
                ".........",
                ".........");
        assertEquals(Optional.of(new Point(7, 4)), nueva(200, 1).decidir(g, 60_000));
    }

    @Test
    void juegaUnaPartidaEnteraSinJugadasIlegales() {
        GameState g = new GameState(9, 7.5);
        IAPuct negras = nueva(40, 2);
        IAPuct blancas = nueva(40, 1);
        for (int i = 0; i < 300 && g.getPasesConsecutivos() < 2; i++) {
            IAPuct ia = g.getTurno() == Piedra.NEGRA ? negras : blancas;
            Optional<Point> j = ia.decidir(g, 60_000);
            if (j.isEmpty()) {
                GoRules.pasar(g, g.getTurno());
            } else {
                assertTrue(GoRules.esLegal(g, g.getTurno(), j.get()), "jugada ilegal " + j.get());
                GoRules.jugar(g, g.getTurno(), j.get());
            }
            assertTrue(ia.getProbabilidad() >= 0 && ia.getProbabilidad() <= 1);
        }
        assertEquals(2, g.getPasesConsecutivos(), "la partida termina con dos pases");
    }

    @Test
    void cuentaLasVisitasDeLaRaiz() {
        IAPuct ia = nueva(100, 1);
        assertNull(ia.getVisitasRaiz());
        ia.decidir(new GameState(9, 7.5), 60_000);
        int[] v = ia.getVisitasRaiz();
        assertNotNull(v);
        assertEquals(82, v.length);
        int suma = 0;
        for (int x : v) {
            suma += x;
        }
        assertEquals(99, suma, "la raíz se evalúa una vez sin bajar; el resto son bajadas");
        assertEquals(100, ia.getVisitas());
    }

    @Test
    void conRuidoTambienJuegaLegal() {
        IAPuct ia = IAPuct.paraEntrenar(RedNeuronal.incluida(), 30, new Random(3));
        GameState g = new GameState(9, 7.5);
        Optional<Point> j = ia.decidir(g, 60_000);
        assertTrue(j.isPresent() && GoRules.esLegal(g, Piedra.NEGRA, j.get()));
    }

    @Test
    void pasaSiElRivalHaPasadoYYaGana() {
        // Partida acabada: negras 45, blancas 36 + 7,5. Blancas pasan; negras ganan pasando
        GameState g = PosicionesDePrueba.desde(Piedra.BLANCA,
                "....XO...",
                "....XO...",
                "XXXXXOOOO",
                "....XO...",
                "....XO...",
                "....XO...",
                "XXXXXOOOO",
                "....XO...",
                "....XO...");
        GoRules.pasar(g, Piedra.BLANCA);
        assertEquals(Optional.empty(), nueva(50, 1).decidir(g, 60_000));
    }

    @Test
    void enOtroTamanoJuegaLaDeRespaldo() {
        IAPuct ia = nueva(50, 1);
        GameState g = new GameState(13, 6.5);
        Optional<Point> j = ia.decidir(g, 1000);
        assertTrue(j.isPresent());
        assertNull(ia.getVisitasRaiz());
    }

    @Test
    void necesitaAlMenosUnHilo() {
        assertThrows(IllegalArgumentException.class,
                () -> new IAPuct(RedNeuronal.incluida(), 10, "x", 0, false, new Random(), new IAHeuristica()));
    }

    @Test
    void elNivelExpertaSeLlamaAsi() {
        assertEquals("Experta", IAPuct.experta(1).getNombre());
    }
}
