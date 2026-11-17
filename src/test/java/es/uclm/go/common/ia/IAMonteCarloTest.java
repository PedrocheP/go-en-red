package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de IAMonteCarlo. Se limita el número de simulaciones (no el tiempo) para que los
 * resultados no dependan de lo rápido que sea el ordenador. La fuerza contra el nivel Fácil
 * se mide aparte, con partidas largas, no en los tests.
 */
class IAMonteCarloTest {

    // Constantes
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

    /**
     * Partida acabada, sin piedras muertas y con zonas pequeñas (de 6 a 12 casillas):
     * negras 45 puntos y blancas 36 + 7,5 de komi.
     */
    private static final String[] PARTIDA_ACABADA = {
            "....XO...",
            "....XO...",
            "XXXXXOOOO",
            "....XO...",
            "....XO...",
            "....XO...",
            "XXXXXOOOO",
            "....XO...",
            "....XO..."};

    // Tactica

    @Test
    void capturaElGrupoQueSePodriaEscapar() {
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA, FILA_EN_ATARI);

        for (int semilla = 0; semilla < 5; semilla++) {
            Optional<Point> jugada = nueva(semilla, 500).decidir(g, 60_000);

            assertEquals(new Point(7, 4), jugada.orElseThrow(), "Semilla " + semilla);
        }
    }

    @Test
    void sacaDelAtariSuGrupo() {
        GameState g = PosicionesDePrueba.desde(Piedra.BLANCA, FILA_EN_ATARI);

        for (int semilla = 0; semilla < 5; semilla++) {
            Optional<Point> jugada = nueva(semilla, 500).decidir(g, 60_000);

            assertEquals(new Point(7, 4), jugada.orElseThrow(), "Semilla " + semilla);
        }
    }

    @Test
    void conPatronesAprendidosAciertaIgualLaTactica() {
        for (Piedra leToca : new Piedra[] {Piedra.NEGRA, Piedra.BLANCA}) {
            GameState g = PosicionesDePrueba.desde(leToca, FILA_EN_ATARI);
            for (int semilla = 0; semilla < 5; semilla++) {
                IAMonteCarlo ia = new IAMonteCarlo(new Random(semilla), 500, "Difícil", Patrones.aprendidos());

                assertEquals(new Point(7, 4), ia.decidir(g, 60_000).orElseThrow(), leToca + ", semilla " + semilla);
            }
        }
    }

    // Pasar

    @Test
    void noPasaConLaPartidaAMedias() {
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA,
                ".........",
                ".........",
                "..O......",
                ".....X...",
                ".........",
                "...X.....",
                "......O..",
                ".........",
                ".........");

        assertTrue(nueva(1, 2000).decidir(g, 60_000).isPresent());
    }

    @Test
    void siElRivalPasaYGanaPasandoPasa() {
        GameState g = PosicionesDePrueba.desde(Piedra.BLANCA, PARTIDA_ACABADA);
        GoRules.pasar(g, Piedra.BLANCA);   // ahora le toca a negras, que ganan por 1,5

        IAMonteCarlo ia = nueva(1, 2000);

        assertTrue(ia.decidir(g, 60_000).isEmpty());
        assertTrue(ia.getProbabilidad() > 0.5, "Probabilidad: " + ia.getProbabilidad());
    }

    @Test
    void conLaPartidaDecididaPasaEnVezDeRellenarSuZona() {
        // El rival no ha pasado. Rellenar la zona propia no cambia nada en un recuento por área,
        // así que casi siempre pasa (las simulaciones al azar dejan alguna duda: 4 de 5 basta)
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA, PARTIDA_ACABADA);
        int pases = 0;

        for (int semilla = 0; semilla < 5; semilla++) {
            if (nueva(semilla, 2000).decidir(g, 60_000).isEmpty()) {
                pases++;
            }
        }

        assertTrue(pases >= 4, "Solo ha pasado " + pases + " de 5 veces");
    }

    // Funcionamiento

    @Test
    void haceComoMuchoLasSimulacionesIndicadas() {
        IAMonteCarlo ia = nueva(1, 300);

        ia.decidir(new GameState(9, 7.5), 60_000);

        assertEquals(300, ia.getSimulaciones());
    }

    @Test
    void dejaDePensarSiSeInterrumpeElHilo() throws InterruptedException {
        IAMonteCarlo ia = new IAMonteCarlo();   // sin máximo de simulaciones: un minuto entero
        AtomicReference<Optional<Point>> jugada = new AtomicReference<>();
        Thread hilo = new Thread(() -> jugada.set(ia.decidir(new GameState(9, 7.5), 60_000)));

        hilo.start();
        Thread.sleep(200);
        hilo.interrupt();
        hilo.join(2000);

        assertFalse(hilo.isAlive(), "Sigue pensando después de interrumpirla");
        assertTrue(jugada.get().isPresent(), "Al interrumpirla debe jugar lo mejor que tenga");
        assertTrue(ia.getSimulaciones() > 0);
    }

    @Test
    void nuncaJuegaIlegalYGanaALaAleatoria() {
        int victorias = 0;
        for (int i = 0; i < 4; i++) {
            JugadorIA normal = nueva(i, 300);
            JugadorIA aleatoria = new IAAleatoria(new Random(100 + i));
            boolean normalConNegras = i % 2 == 0;
            Piedra ganador = normalConNegras ? Enfrentamiento.jugar(9, normal, aleatoria, 60_000)
                    : Enfrentamiento.jugar(9, aleatoria, normal, 60_000);
            if (ganador == (normalConNegras ? Piedra.NEGRA : Piedra.BLANCA)) {
                victorias++;
            }
        }
        assertEquals(4, victorias);
    }

    // Metodos
    /** IA con semilla fija y un máximo de simulaciones por jugada. */
    private static IAMonteCarlo nueva(int semilla, int simulaciones) {
        return new IAMonteCarlo(new Random(semilla), simulaciones, "Normal");
    }

    // Varios hilos y mapa de propiedad

    @Test
    void conVariosHilosEntreTodosHacenExactamenteElMaximo() {
        IAMonteCarlo ia = new IAMonteCarlo(new Random(3), 401, "x", Patrones.uniformes(), 4);

        ia.decidir(new GameState(9, 7.5), 60_000);

        assertEquals(401, ia.getSimulaciones());
        assertEquals(4, ia.getHilos());
    }

    @Test
    void conVariosHilosTambienAciertaLaTacticaYNoJuegaIlegal() {
        IAMonteCarlo ia = new IAMonteCarlo(new Random(5), 4000, "x", Patrones.uniformes(), 4);
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA, FILA_EN_ATARI);

        assertEquals(Optional.of(new Point(7, 4)), ia.decidir(g, 60_000));

        JugadorIA aleatoria = new IAAleatoria(new Random(9));
        assertEquals(Piedra.NEGRA, Enfrentamiento.jugar(9, new IAMonteCarlo(new Random(6), 400, "x",
                Patrones.uniformes(), 3), aleatoria, 60_000));
    }

    @Test
    void elMapaDePropiedadDiceDeQuienEsCadaZona() {
        IAMonteCarlo ia = nueva(2, 2000);
        assertTrue(ia.getPropiedad() == null);   // sin haber pensado no hay mapa

        ia.decidir(PosicionesDePrueba.desde(Piedra.NEGRA, PARTIDA_ACABADA), 60_000);

        double[][] mapa = ia.getPropiedad();
        assertEquals(9, mapa.length);
        assertTrue(mapa[1][0] > 0.8, "La esquina de arriba a la izquierda es de las negras: " + mapa[1][0]);
        assertTrue(mapa[7][8] < -0.8, "La de abajo a la derecha es de las blancas: " + mapa[7][8]);
        for (double[] columna : mapa) {
            for (double v : columna) {
                assertTrue(v >= -1 && v <= 1);
            }
        }
    }

    @Test
    void conElArbolCompartidoTambienAciertaLaTacticaYHaceElMaximo() {
        IAMonteCarlo ia = new IAMonteCarlo(new Random(5), 4000, "x", Patrones.uniformes(), 4, true);
        GameState g = PosicionesDePrueba.desde(Piedra.NEGRA, FILA_EN_ATARI);

        assertEquals(Optional.of(new Point(7, 4)), ia.decidir(g, 60_000));
        assertEquals(4000, ia.getSimulaciones());
        assertTrue(ia.getPropiedad()[0][0] >= -1);
    }

    @Test
    void conElArbolCompartidoNuncaJuegaIlegal() {
        JugadorIA compartida = new IAMonteCarlo(new Random(8), 600, "x", Patrones.uniformes(), 4, true);
        JugadorIA aleatoria = new IAAleatoria(new Random(10));

        assertEquals(Piedra.BLANCA, Enfrentamiento.jugar(9, aleatoria, compartida, 60_000));
    }

    @Test
    void conMenosDeUnHiloNoSePuedeCrear() {
        assertThrows(IllegalArgumentException.class,
                () -> new IAMonteCarlo(new Random(), 10, "x", Patrones.uniformes(), 0));
    }
}
