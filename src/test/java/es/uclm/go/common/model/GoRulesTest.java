package es.uclm.go.common.model;

import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.ResultadoJugada.Tipo;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoRulesTest {

    // Constantes de ayuda
    private static final Piedra NEGRA = Piedra.NEGRA;
    private static final Piedra BLANCA = Piedra.BLANCA;

    // Ayudas para montar posiciones
    private static GameState partidaNueva() {
        return new GameState(9, 7.5);
    }

    /** Intenta una jugada y devuelve el resultado, sea válida o no. */
    private static ResultadoJugada intentar(GameState estado, Piedra color, int x, int y) {
        return GoRules.jugar(estado, color, new Point(x, y));
    }

    /** Juega una piedra que DEBE ser legal. Sirve para preparar posiciones: si no lo es, el test falla. */
    private static void colocar(GameState estado, Piedra color, int x, int y) {
        ResultadoJugada r = intentar(estado, color, x, y);
        assertTrue(r.esValida(),
                "Preparación fallida: " + color + " en (" + x + "," + y + ") -> " + r.getTipo());
    }

    // ---------- Estado inicial y jugadas básicas ----------

    @Test
    void laPartidaEmpiezaEnJuegoConTurnoDeNegro() {
        GameState e = partidaNueva();

        assertEquals(Fase.JUGANDO, e.getFase());
        assertEquals(NEGRA, e.getTurno());
        assertEquals(0, e.getNumeroJugada());
        assertEquals(0, e.getPasesConsecutivos());
        assertEquals(0, e.getCapturas(NEGRA));
        assertEquals(0, e.getCapturas(BLANCA));
        assertEquals(7.5, e.getKomi());
        assertNull(e.getUltimaJugada());
        assertNull(e.getGanador());
    }

    @Test
    void unaJugadaValidaColocaLaPiedraYPasaElTurno() {
        GameState e = partidaNueva();

        ResultadoJugada r = intentar(e, NEGRA, 4, 4);

        assertTrue(r.esValida());
        assertEquals(Tipo.OK, r.getTipo());
        assertTrue(r.getCapturadas().isEmpty());
        assertEquals(NEGRA, e.getTablero().get(4, 4));
        assertEquals(BLANCA, e.getTurno());
        assertEquals(1, e.getNumeroJugada());
        assertEquals(new Point(4, 4), e.getUltimaJugada());
    }

    @Test
    void losTurnosAlternanEntreNegroYBlanco() {
        GameState e = partidaNueva();

        colocar(e, NEGRA, 2, 2);
        assertEquals(BLANCA, e.getTurno());

        colocar(e, BLANCA, 6, 6);
        assertEquals(NEGRA, e.getTurno());

        colocar(e, NEGRA, 2, 6);
        assertEquals(BLANCA, e.getTurno());
        assertEquals(3, e.getNumeroJugada());
    }

    @Test
    void sePuedeJugarEnEsquinasYBordes() {
        GameState e = partidaNueva();

        assertTrue(intentar(e, NEGRA, 0, 0).esValida());     // esquina superior izquierda
        assertTrue(intentar(e, BLANCA, 8, 8).esValida());    // esquina inferior derecha
        assertTrue(intentar(e, NEGRA, 8, 0).esValida());     // esquina superior derecha
        assertTrue(intentar(e, BLANCA, 0, 4).esValida());    // borde izquierdo
    }

    // ---------- Jugadas rechazadas ----------

    @Test
    void noSePuedeJugarEnUnaCasillaOcupada() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);

        ResultadoJugada r = intentar(e, BLANCA, 4, 4);

        assertFalse(r.esValida());
        assertEquals(Tipo.CASILLA_OCUPADA, r.getTipo());
        assertTrue(r.getCapturadas().isEmpty());
        assertEquals(NEGRA, e.getTablero().get(4, 4));      // la piedra original sigue ahí
    }

    @Test
    void noSePuedeJugarFueraDelTablero() {
        GameState e = partidaNueva();    // en un 9x9 las coordenadas válidas van de 0 a 8

        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, 9, 0).getTipo());
        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, 0, 9).getTipo());
        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, -1, 3).getTipo());
        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, 3, -1).getTipo());
        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, 9, 9).getTipo());
        assertEquals(Tipo.FUERA_DEL_TABLERO, intentar(e, NEGRA, 100, 100).getTipo());
    }

    @Test
    void noSePuedeJugarFueraDeTurno() {
        GameState e = partidaNueva();

        // Al empezar le toca a negro
        assertEquals(Tipo.NO_ES_TU_TURNO, intentar(e, BLANCA, 4, 4).getTipo());

        // Negro no puede jugar dos veces seguidas
        colocar(e, NEGRA, 4, 4);
        assertEquals(Tipo.NO_ES_TU_TURNO, intentar(e, NEGRA, 2, 2).getTipo());
    }

    @Test
    void elColorVacioNuncaPuedeJugar() {
        GameState e = partidaNueva();

        ResultadoJugada r = intentar(e, Piedra.VACIA, 4, 4);

        assertFalse(r.esValida());
        assertEquals(Tipo.NO_ES_TU_TURNO, r.getTipo());
        assertEquals(Piedra.VACIA, e.getTablero().get(4, 4));
    }

    @Test
    void unaJugadaRechazadaNoCambiaLaPartida() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);
        long hashAntes = e.getTablero().getHash();

        intentar(e, BLANCA, 4, 4);       // casilla ocupada
        intentar(e, BLANCA, 9, 9);       // fuera del tablero
        intentar(e, NEGRA, 2, 2);        // fuera de turno

        assertEquals(BLANCA, e.getTurno());
        assertEquals(1, e.getNumeroJugada());
        assertEquals(new Point(4, 4), e.getUltimaJugada());
        assertEquals(hashAntes, e.getTablero().getHash());
        assertEquals(Piedra.VACIA, e.getTablero().get(2, 2));
    }

    // ---------- esLegal ----------

    @Test
    void esLegalDiceSiUnaJugadaSeriaValida() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);

        assertTrue(GoRules.esLegal(e, BLANCA, new Point(0, 0)));     // casilla libre y es su turno
        assertFalse(GoRules.esLegal(e, BLANCA, new Point(4, 4)));    // casilla ocupada
        assertFalse(GoRules.esLegal(e, BLANCA, new Point(9, 0)));    // fuera del tablero
        assertFalse(GoRules.esLegal(e, NEGRA, new Point(0, 0)));     // no es su turno
    }

    @Test
    void esLegalNoModificaLaPartida() {
        GameState e = partidaNueva();
        long hashAntes = e.getTablero().getHash();

        assertTrue(GoRules.esLegal(e, NEGRA, new Point(4, 4)));

        assertEquals(Piedra.VACIA, e.getTablero().get(4, 4));
        assertEquals(NEGRA, e.getTurno());
        assertEquals(0, e.getNumeroJugada());
        assertEquals(hashAntes, e.getTablero().getHash());
        assertNull(e.getUltimaJugada());
    }

    // ---------- Tamaños de tablero ----------

    @Test
    void losTresTamanosDeTableroRespetanSusLimites() {
        for (int tamano : new int[] {9, 13, 19}) {
            GameState e = new GameState(tamano, 6.5);
            String tablero = tamano + "x" + tamano;

            assertTrue(GoRules.esLegal(e, NEGRA, new Point(tamano - 1, tamano - 1)),
                    "La última casilla debe ser válida en " + tablero);
            assertFalse(GoRules.esLegal(e, NEGRA, new Point(tamano, 0)),
                    "La columna " + tamano + " no existe en " + tablero);
            assertFalse(GoRules.esLegal(e, NEGRA, new Point(0, tamano)),
                    "La fila " + tamano + " no existe en " + tablero);
        }
    }


    // ---------- Ayudas para capturas y ko ----------

    /** Construye un conjunto de puntos a partir de pares x, y: puntos(0, 0, 1, 0) = {(0,0), (1,0)}. */
    private static Set<Point> puntos(int... coordenadas) {
        Set<Point> conjunto = new HashSet<>();
        for (int i = 0; i < coordenadas.length; i += 2) {
            conjunto.add(new Point(coordenadas[i], coordenadas[i + 1]));
        }
        return conjunto;
    }

    /** Comprueba que la jugada capturó exactamente esas piedras, sin ninguna repetida. */
    private static void assertCapturadas(ResultadoJugada r, Set<Point> esperadas) {
        assertEquals(esperadas.size(), r.getCapturadas().size(), "Hay piedras capturadas de más o repetidas");
        assertEquals(esperadas, Set.copyOf(r.getCapturadas()));
    }

    // ---------- Capturas ----------

    @Test
    void unaPiedraEnLaEsquinaSeCapturaConDosPiedras() {
        //     0 1
        //  0  O X
        //  1  . .      <- negro juega en (0,1) y captura (0,0)
        GameState e = partidaNueva();
        colocar(e, NEGRA, 1, 0);
        colocar(e, BLANCA, 0, 0);

        ResultadoJugada r = intentar(e, NEGRA, 0, 1);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(0, 0));
        assertEquals(Piedra.VACIA, e.getTablero().get(0, 0));
        assertEquals(1, e.getCapturas(NEGRA));
        assertEquals(0, e.getCapturas(BLANCA));
    }

    @Test
    void unaPiedraEnElBordeSeCapturaConTresPiedras() {
        // Borde izquierdo: la blanca (0,4) tiene tres vecinos
        GameState e = partidaNueva();
        colocar(e, NEGRA, 0, 3);
        colocar(e, BLANCA, 0, 4);
        colocar(e, NEGRA, 0, 5);
        colocar(e, BLANCA, 8, 8);       // jugada lejana para que le vuelva a tocar a negro

        ResultadoJugada r = intentar(e, NEGRA, 1, 4);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(0, 4));
        assertEquals(Piedra.VACIA, e.getTablero().get(0, 4));
    }

    @Test
    void unaPiedraEnElCentroSoloSeCapturaConCuatroPiedras() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 3, 4);
        colocar(e, BLANCA, 4, 4);
        colocar(e, NEGRA, 5, 4);
        colocar(e, BLANCA, 8, 8);
        colocar(e, NEGRA, 4, 3);                 // tercera piedra: aún le queda una libertad
        assertEquals(BLANCA, e.getTablero().get(4, 4));
        colocar(e, BLANCA, 8, 7);

        ResultadoJugada r = intentar(e, NEGRA, 4, 5);      // cuarta piedra: sin libertades

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(4, 4));
        assertEquals(Piedra.VACIA, e.getTablero().get(4, 4));
        assertEquals(BLANCA, e.getTablero().get(8, 8));    // las piedras lejanas no se tocan
        assertEquals(BLANCA, e.getTablero().get(8, 7));
    }

    @Test
    void unGrupoDeDosPiedrasSeCapturaEntero() {
        //     0 1 2
        //  0  O O X
        //  1  X . .      <- negro juega en (1,1) y captura el grupo blanco
        GameState e = partidaNueva();
        colocar(e, NEGRA, 2, 0);
        colocar(e, BLANCA, 0, 0);
        colocar(e, NEGRA, 0, 1);
        colocar(e, BLANCA, 1, 0);

        ResultadoJugada r = intentar(e, NEGRA, 1, 1);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(0, 0, 1, 0));
        assertEquals(Piedra.VACIA, e.getTablero().get(0, 0));
        assertEquals(Piedra.VACIA, e.getTablero().get(1, 0));
        assertEquals(2, e.getCapturas(NEGRA));
    }

    @Test
    void unGrupoEnLSeCapturaSinContarSusPiedrasDosVeces() {
        // La casilla (0,0) toca a dos piedras del mismo grupo blanco: (1,0) y (0,1)
        //     0 1 2
        //  0  . O X      <- negro juega en (0,0)
        //  1  O O X
        //  2  X X .
        GameState e = partidaNueva();
        colocar(e, NEGRA, 2, 0);
        colocar(e, BLANCA, 1, 0);
        colocar(e, NEGRA, 2, 1);
        colocar(e, BLANCA, 1, 1);
        colocar(e, NEGRA, 1, 2);
        colocar(e, BLANCA, 0, 1);
        colocar(e, NEGRA, 0, 2);
        colocar(e, BLANCA, 8, 8);

        ResultadoJugada r = intentar(e, NEGRA, 0, 0);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(1, 0, 1, 1, 0, 1));
        assertEquals(3, e.getCapturas(NEGRA));
    }

    @Test
    void unaJugadaPuedeCapturarDosGruposALaVez() {
        // Cada piedra blanca tiene una sola libertad, y es la misma casilla (4,4):
        //     2 3 4 5
        //  2  . . X .
        //  3  . X O X
        //  4  X O . .      <- negro juega en (4,4)
        //  5  . X . .
        GameState e = partidaNueva();
        colocar(e, NEGRA, 2, 4);
        colocar(e, BLANCA, 3, 4);
        colocar(e, NEGRA, 3, 3);
        colocar(e, BLANCA, 4, 3);
        colocar(e, NEGRA, 3, 5);
        colocar(e, BLANCA, 8, 8);
        colocar(e, NEGRA, 4, 2);
        colocar(e, BLANCA, 8, 7);
        colocar(e, NEGRA, 5, 3);
        colocar(e, BLANCA, 8, 6);

        ResultadoJugada r = intentar(e, NEGRA, 4, 4);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(3, 4, 4, 3));
        assertEquals(2, e.getCapturas(NEGRA));
    }

    @Test
    void lasCapturasDeUnJugadorSeVanAcumulando() {
        // Primera captura: un grupo de dos piedras
        GameState e = partidaNueva();
        colocar(e, NEGRA, 2, 0);
        colocar(e, BLANCA, 0, 0);
        colocar(e, NEGRA, 0, 1);
        colocar(e, BLANCA, 1, 0);
        colocar(e, NEGRA, 1, 1);
        assertEquals(2, e.getCapturas(NEGRA));

        // Segunda captura: una piedra en la esquina contraria
        colocar(e, BLANCA, 8, 8);
        colocar(e, NEGRA, 7, 8);
        colocar(e, BLANCA, 5, 5);
        colocar(e, NEGRA, 8, 7);

        assertEquals(3, e.getCapturas(NEGRA));
        assertEquals(0, e.getCapturas(BLANCA));
    }

    @Test
    void cadaColorSumaSusPropiasCapturas() {
        GameState e = partidaNueva();

        // Negro captura una piedra blanca en la esquina superior izquierda
        colocar(e, NEGRA, 1, 0);
        colocar(e, BLANCA, 0, 0);
        colocar(e, NEGRA, 0, 1);

        // Blanco captura una piedra negra en la esquina inferior derecha
        colocar(e, BLANCA, 8, 7);
        colocar(e, NEGRA, 8, 8);
        colocar(e, BLANCA, 7, 8);

        assertEquals(1, e.getCapturas(NEGRA));
        assertEquals(1, e.getCapturas(BLANCA));
        assertEquals(Piedra.VACIA, e.getTablero().get(8, 8));
    }

    // ---------- Suicidio ----------

    @Test
    void jugarEnUnaCasillaSinLibertadesSinCapturarEsSuicidio() {
        //     0 1
        //  0  . O      <- negro no puede jugar en (0,0): quedaría rodeado
        //  1  O .
        GameState e = partidaNueva();
        colocar(e, NEGRA, 8, 8);
        colocar(e, BLANCA, 1, 0);
        colocar(e, NEGRA, 7, 7);
        colocar(e, BLANCA, 0, 1);
        long hashAntes = e.getTablero().getHash();

        ResultadoJugada r = intentar(e, NEGRA, 0, 0);

        assertFalse(r.esValida());
        assertEquals(Tipo.SUICIDIO, r.getTipo());
        assertFalse(GoRules.esLegal(e, NEGRA, new Point(0, 0)));
        assertEquals(Piedra.VACIA, e.getTablero().get(0, 0));
        assertEquals(hashAntes, e.getTablero().getHash());
        assertEquals(NEGRA, e.getTurno());               // sigue siendo su turno
        assertEquals(4, e.getNumeroJugada());
        assertEquals(0, e.getCapturas(BLANCA));
    }

    @Test
    void unGrupoQueSeQuedariaSinLibertadesTambienEsSuicidio() {
        // Negro ya tiene (0,0) y (1,0). Jugar en (2,0) dejaría al grupo entero sin libertades:
        //     0 1 2 3
        //  0  X X . O
        //  1  O O O .
        GameState e = partidaNueva();
        colocar(e, NEGRA, 0, 0);
        colocar(e, BLANCA, 0, 1);
        colocar(e, NEGRA, 1, 0);
        colocar(e, BLANCA, 1, 1);
        colocar(e, NEGRA, 8, 8);
        colocar(e, BLANCA, 2, 1);
        colocar(e, NEGRA, 8, 7);
        colocar(e, BLANCA, 3, 0);

        ResultadoJugada r = intentar(e, NEGRA, 2, 0);

        assertEquals(Tipo.SUICIDIO, r.getTipo());
        assertEquals(Piedra.VACIA, e.getTablero().get(2, 0));
    }

    @Test
    void unaPiedraSinLibertadesPropiasEsLegalSiSuGrupoTieneLibertades() {
        //     0 1 2
        //  0  . X .      <- negro juega en (0,0)
        //  1  O . .
        // (0,0) solo toca a (1,0), negra, y a (0,1), blanca. Pero el grupo que forma con (1,0)
        // conserva libertades en (2,0) y (1,1), así que no es suicidio.
        GameState e = partidaNueva();
        colocar(e, NEGRA, 1, 0);
        colocar(e, BLANCA, 0, 1);

        ResultadoJugada r = intentar(e, NEGRA, 0, 0);

        assertTrue(r.esValida());
        assertTrue(r.getCapturadas().isEmpty());
        assertEquals(NEGRA, e.getTablero().get(0, 0));
    }

    @Test
    void jugarSinLibertadesEsLegalSiSeCapturaUnaPiedraRival() {
        //     0 1 2
        //  0  . O X      <- negro juega en (0,0): sin libertades, pero captura (1,0)
        //  1  O X .
        GameState e = partidaNueva();
        colocar(e, NEGRA, 2, 0);
        colocar(e, BLANCA, 1, 0);
        colocar(e, NEGRA, 1, 1);
        colocar(e, BLANCA, 0, 1);

        ResultadoJugada r = intentar(e, NEGRA, 0, 0);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(1, 0));
        assertEquals(NEGRA, e.getTablero().get(0, 0));
        assertEquals(Piedra.VACIA, e.getTablero().get(1, 0));
        assertEquals(BLANCA, e.getTablero().get(0, 1));      // la otra blanca sigue viva
    }

    // ---------- Ko ----------

    /**
     * Deja montado un ko: negro acaba de capturar (1,1) jugando en (2,1). Le toca a blanco.
     *     0 1 2 3
     *  0  . X O .
     *  1  X . X O
     *  2  . X O .
     */
    private static GameState partidaConKo() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 1, 0);
        colocar(e, BLANCA, 2, 0);
        colocar(e, NEGRA, 0, 1);
        colocar(e, BLANCA, 3, 1);
        colocar(e, NEGRA, 1, 2);
        colocar(e, BLANCA, 2, 2);
        colocar(e, NEGRA, 8, 8);
        colocar(e, BLANCA, 1, 1);                      // la piedra que va a ser capturada
        ResultadoJugada captura = intentar(e, NEGRA, 2, 1);
        assertCapturadas(captura, puntos(1, 1));
        return e;
    }

    @Test
    void elKoImpideRecapturarInmediatamente() {
        GameState e = partidaConKo();

        ResultadoJugada r = intentar(e, BLANCA, 1, 1);     // recapturaría y repetiría la posición

        assertFalse(r.esValida());
        assertEquals(Tipo.KO, r.getTipo());
        assertFalse(GoRules.esLegal(e, BLANCA, new Point(1, 1)));
        assertEquals(Piedra.VACIA, e.getTablero().get(1, 1));    // no se colocó nada
        assertEquals(NEGRA, e.getTablero().get(2, 1));           // la piedra negra no se capturó
        assertEquals(BLANCA, e.getTurno());                      // el rechazo no cambia el turno
        assertEquals(0, e.getCapturas(BLANCA));
    }

    @Test
    void trasJugarEnOtroSitioYaSePuedeRecapturar() {
        GameState e = partidaConKo();

        colocar(e, BLANCA, 8, 7);        // blanco juega en otro sitio...
        colocar(e, NEGRA, 7, 8);         // ...y negro responde
        ResultadoJugada r = intentar(e, BLANCA, 1, 1);

        assertTrue(r.esValida());
        assertCapturadas(r, puntos(2, 1));
        assertEquals(Piedra.VACIA, e.getTablero().get(2, 1));
        assertEquals(BLANCA, e.getTablero().get(1, 1));
        assertEquals(1, e.getCapturas(NEGRA));
        assertEquals(1, e.getCapturas(BLANCA));
    }

    @Test
    void elKoTambienProtegeAlOtroJugadorTrasLaRecaptura() {
        GameState e = partidaConKo();
        colocar(e, BLANCA, 8, 7);
        colocar(e, NEGRA, 7, 8);
        colocar(e, BLANCA, 1, 1);        // blanco recaptura

        // Si negro volviera a capturar en (2,1), repetiría la posición anterior a la recaptura
        ResultadoJugada r = intentar(e, NEGRA, 2, 1);

        assertEquals(Tipo.KO, r.getTipo());
        assertEquals(BLANCA, e.getTablero().get(1, 1));
        assertEquals(Piedra.VACIA, e.getTablero().get(2, 1));
    }


    // ---------- Ayudas para pases y recuento ----------

    /** Hace pasar a los dos colores seguidos, empezando por el que tenga el turno. */
    private static void dosPases(GameState e) {
        assertTrue(GoRules.pasar(e, e.getTurno()).esValida());
        assertTrue(GoRules.pasar(e, e.getTurno()).esValida());
    }

    /**
     * Partida 5x5 en fase de recuento: un muro negro en la columna 1 y otro blanco en la columna 3.
     * Negro tiene 10 puntos (5 piedras + 5 de territorio) y blanco otros 10 más el komi.
     *     0 1 2 3 4
     *     . X . O .      (igual en las 5 filas; la columna 2 no es de nadie)
     */
    private static GameState partidaEnRecuentoConMuros(double komi) {
        GameState e = new GameState(5, komi);
        for (int y = 0; y < 5; y++) {
            colocar(e, NEGRA, 1, y);
            colocar(e, BLANCA, 3, y);
        }
        dosPases(e);
        return e;
    }

    /**
     * Partida 5x5 en fase de recuento: un muro negro en la columna 2 y una piedra blanca
     * aislada en (0,0), que los dos jugadores consideran muerta.
     *     0 1 2 3 4
     *  0  O . X . .
     *  1  . . X . .      (el muro negro ocupa la columna 2 entera)
     */
    private static GameState partidaEnRecuentoConPiedraBlancaMuerta(double komi) {
        GameState e = new GameState(5, komi);
        colocar(e, NEGRA, 2, 0);
        colocar(e, BLANCA, 0, 0);
        for (int y = 1; y < 5; y++) {
            colocar(e, NEGRA, 2, y);
            assertTrue(GoRules.pasar(e, BLANCA).esValida());     // blanco deja su piedra donde está
        }
        assertTrue(GoRules.pasar(e, NEGRA).esValida());
        assertEquals(Fase.RECUENTO, e.getFase());
        return e;
    }

    // ---------- Pases ----------

    @Test
    void pasarCuentaElPaseYCambiaElTurno() {
        GameState e = partidaNueva();

        ResultadoJugada r = GoRules.pasar(e, NEGRA);

        assertTrue(r.esValida());
        assertTrue(r.getCapturadas().isEmpty());
        assertEquals(BLANCA, e.getTurno());
        assertEquals(1, e.getPasesConsecutivos());
        assertEquals(1, e.getNumeroJugada());
        assertEquals(Fase.JUGANDO, e.getFase());
    }

    @Test
    void pasarBorraLaUltimaJugada() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);
        assertEquals(new Point(4, 4), e.getUltimaJugada());

        GoRules.pasar(e, BLANCA);

        assertNull(e.getUltimaJugada());
    }

    @Test
    void unPaseNoCambiaElTableroNiLasCapturas() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);
        long hashAntes = e.getTablero().getHash();

        GoRules.pasar(e, BLANCA);

        assertEquals(hashAntes, e.getTablero().getHash());
        assertEquals(NEGRA, e.getTablero().get(4, 4));
        assertEquals(0, e.getCapturas(NEGRA));
        assertEquals(0, e.getCapturas(BLANCA));
    }

    @Test
    void noSePuedePasarFueraDeTurno() {
        GameState e = partidaNueva();

        ResultadoJugada r = GoRules.pasar(e, BLANCA);       // empieza negro

        assertFalse(r.esValida());
        assertEquals(Tipo.NO_ES_TU_TURNO, r.getTipo());
        assertEquals(NEGRA, e.getTurno());
        assertEquals(0, e.getPasesConsecutivos());
        assertEquals(0, e.getNumeroJugada());
    }

    @Test
    void unaJugadaEntreDosPasesReiniciaLaCuenta() {
        GameState e = partidaNueva();

        GoRules.pasar(e, NEGRA);
        colocar(e, BLANCA, 4, 4);
        GoRules.pasar(e, NEGRA);

        assertEquals(1, e.getPasesConsecutivos());
        assertEquals(Fase.JUGANDO, e.getFase());
    }

    @Test
    void dosPasesSeguidosLlevanAlRecuento() {
        GameState e = partidaNueva();

        GoRules.pasar(e, NEGRA);
        assertEquals(Fase.JUGANDO, e.getFase());            // con un solo pase se sigue jugando
        GoRules.pasar(e, BLANCA);

        assertEquals(Fase.RECUENTO, e.getFase());
        assertEquals(2, e.getPasesConsecutivos());
        assertNull(e.getGanador());                          // todavía no hay resultado
    }

    // ---------- Partida que no está en juego ----------

    @Test
    void enElRecuentoNoSePuedePasar() {
        GameState e = partidaNueva();
        dosPases(e);

        ResultadoJugada r = GoRules.pasar(e, e.getTurno());

        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, r.getTipo());
        assertEquals(2, e.getPasesConsecutivos());
        assertEquals(Fase.RECUENTO, e.getFase());
    }

    @Test
    void enElRecuentoNoSePuedeJugar() {
        GameState e = partidaNueva();
        dosPases(e);

        ResultadoJugada r = intentar(e, e.getTurno(), 4, 4);

        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, r.getTipo());
        assertFalse(GoRules.esLegal(e, e.getTurno(), new Point(4, 4)));
        assertEquals(Piedra.VACIA, e.getTablero().get(4, 4));
    }

    // ---------- Abandono ----------

    @Test
    void alAbandonarGanaElRival() {
        GameState e = partidaNueva();

        ResultadoJugada r = GoRules.abandonar(e, NEGRA);

        assertTrue(r.esValida());
        assertEquals(Fase.TERMINADA, e.getFase());
        assertEquals(BLANCA, e.getGanador());
    }

    @Test
    void sePuedeAbandonarFueraDeTurno() {
        GameState e = partidaNueva();             // le toca a negro

        ResultadoJugada r = GoRules.abandonar(e, BLANCA);

        assertTrue(r.esValida());
        assertEquals(NEGRA, e.getGanador());
    }

    @Test
    void sePuedeAbandonarDuranteElRecuento() {
        GameState e = partidaNueva();
        dosPases(e);

        ResultadoJugada r = GoRules.abandonar(e, NEGRA);

        assertTrue(r.esValida());
        assertEquals(Fase.TERMINADA, e.getFase());
        assertEquals(BLANCA, e.getGanador());
    }

    @Test
    void noSePuedeAbandonarUnaPartidaYaTerminada() {
        GameState e = partidaNueva();
        GoRules.abandonar(e, NEGRA);                         // gana blanco

        ResultadoJugada r = GoRules.abandonar(e, BLANCA);

        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, r.getTipo());
        assertEquals(BLANCA, e.getGanador());                // el resultado no cambia
    }

    @Test
    void elColorVacioNoPuedeAbandonar() {
        GameState e = partidaNueva();

        ResultadoJugada r = GoRules.abandonar(e, Piedra.VACIA);

        assertFalse(r.esValida());
        assertEquals(Fase.JUGANDO, e.getFase());
        assertNull(e.getGanador());                          // sobre todo: no se declara un empate
    }

    @Test
    void trasAbandonarNoSePuedeJugarNiPasar() {
        GameState e = partidaNueva();
        GoRules.abandonar(e, BLANCA);

        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, intentar(e, e.getTurno(), 4, 4).getTipo());
        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, GoRules.pasar(e, e.getTurno()).getTipo());
    }

    // ---------- Recuento ----------

    @Test
    void finalizarRecuentoCalculaLaPuntuacionYDeclaraAlGanador() {
        GameState e = partidaEnRecuentoConMuros(0.5);

        Score s = GoRules.finalizarRecuento(e, Set.of());

        assertEquals(10.0, s.getNegras());
        assertEquals(10.5, s.getBlancas());
        assertEquals(BLANCA, s.getGanador());
        assertEquals(Fase.TERMINADA, e.getFase());
        assertEquals(BLANCA, e.getGanador());
        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, intentar(e, e.getTurno(), 2, 2).getTipo());   // ya no se juega
    }

    @Test
    void conKomiEnteroElRecuentoPuedeTerminarEnEmpate() {
        GameState e = partidaEnRecuentoConMuros(0);

        Score s = GoRules.finalizarRecuento(e, Set.of());

        assertEquals(10.0, s.getNegras());
        assertEquals(10.0, s.getBlancas());
        assertEquals(Piedra.VACIA, e.getGanador());
        assertEquals(Fase.TERMINADA, e.getFase());
    }

    @Test
    void marcandoLaPiedraMuertaGanaNegro() {
        // Con un komi tan alto, las piedras muertas deciden la partida
        GameState e = partidaEnRecuentoConPiedraBlancaMuerta(16.5);

        Score s = GoRules.finalizarRecuento(e, puntos(0, 0));

        assertEquals(25.0, s.getNegras());       // 5 piedras + 10 casillas a cada lado del muro
        assertEquals(16.5, s.getBlancas());      // solo el komi
        assertEquals(NEGRA, e.getGanador());
    }

    @Test
    void sinMarcarLaPiedraMuertaGanaBlanco() {
        GameState e = partidaEnRecuentoConPiedraBlancaMuerta(16.5);

        Score s = GoRules.finalizarRecuento(e, Set.of());

        assertEquals(15.0, s.getNegras());       // el lado de la piedra blanca viva no cuenta
        assertEquals(17.5, s.getBlancas());      // 1 piedra + komi
        assertEquals(BLANCA, e.getGanador());
    }

    @Test
    void finalizarRecuentoNoModificaElTablero() {
        GameState e = partidaEnRecuentoConPiedraBlancaMuerta(0.5);
        long hashAntes = e.getTablero().getHash();

        GoRules.finalizarRecuento(e, puntos(0, 0));

        assertEquals(BLANCA, e.getTablero().get(0, 0));      // la piedra "muerta" sigue en el tablero
        assertEquals(hashAntes, e.getTablero().getHash());
    }

    @Test
    void finalizarRecuentoSoloFuncionaEnLaFaseDeRecuento() {
        GameState jugando = partidaNueva();
        assertThrows(IllegalStateException.class, () -> GoRules.finalizarRecuento(jugando, Set.of()));
        assertEquals(Fase.JUGANDO, jugando.getFase());
        assertNull(jugando.getGanador());

        GameState terminada = partidaNueva();
        GoRules.abandonar(terminada, NEGRA);
        assertThrows(IllegalStateException.class, () -> GoRules.finalizarRecuento(terminada, Set.of()));
        assertEquals(BLANCA, terminada.getGanador());        // el resultado no se pisa
    }

    // ---------- Reanudar ----------

    @Test
    void reanudarVuelveAJugarYElTurnoEsDeQuienPasoPrimero() {
        GameState e = partidaNueva();
        dosPases(e);

        ResultadoJugada r = GoRules.reanudar(e);

        assertTrue(r.esValida());
        assertEquals(Fase.JUGANDO, e.getFase());
        assertEquals(0, e.getPasesConsecutivos());
        assertEquals(NEGRA, e.getTurno());                   // negro pasó primero: vuelve a jugar él
        assertTrue(intentar(e, NEGRA, 4, 4).esValida());
    }

    @Test
    void reanudarConservaLasPiedrasDelTablero() {
        GameState e = partidaNueva();
        colocar(e, NEGRA, 4, 4);
        colocar(e, BLANCA, 2, 2);
        dosPases(e);
        long hashAntes = e.getTablero().getHash();

        GoRules.reanudar(e);

        assertEquals(hashAntes, e.getTablero().getHash());
        assertEquals(NEGRA, e.getTablero().get(4, 4));
        assertEquals(BLANCA, e.getTablero().get(2, 2));
    }

    @Test
    void trasReanudarLaCuentaDePasesEmpiezaDeNuevo() {
        GameState e = partidaNueva();
        dosPases(e);
        GoRules.reanudar(e);

        GoRules.pasar(e, NEGRA);
        assertEquals(Fase.JUGANDO, e.getFase());             // un solo pase no basta para volver al recuento
        GoRules.pasar(e, BLANCA);

        assertEquals(Fase.RECUENTO, e.getFase());
    }

    @Test
    void reanudarSoloFuncionaEnLaFaseDeRecuento() {
        GameState jugando = partidaNueva();
        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, GoRules.reanudar(jugando).getTipo());
        assertEquals(Fase.JUGANDO, jugando.getFase());

        GameState terminada = partidaNueva();
        GoRules.abandonar(terminada, NEGRA);
        assertEquals(Tipo.PARTIDA_NO_EN_JUEGO, GoRules.reanudar(terminada).getTipo());
        assertEquals(Fase.TERMINADA, terminada.getFase());   // una partida terminada no resucita
    }
}
