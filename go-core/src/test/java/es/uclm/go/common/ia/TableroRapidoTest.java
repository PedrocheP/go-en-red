package es.uclm.go.common.ia;

import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.model.ScoreCalculator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static es.uclm.go.common.ia.TableroRapido.BLANCA;
import static es.uclm.go.common.ia.TableroRapido.NEGRA;
import static es.uclm.go.common.ia.TableroRapido.NINGUNA;
import static es.uclm.go.common.ia.TableroRapido.VACIA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableroRapidoTest {

    /** Juega en orden las jugadas indicadas como pares x, y (alternando colores, empiezan negras). */
    private static TableroRapido jugadas(int tamano, int... xy) {
        TableroRapido t = new TableroRapido(tamano, 7.5);
        for (int i = 0; i < xy.length; i += 2) {
            assertTrue(t.jugar(t.casilla(xy[i], xy[i + 1])), "Jugada " + (i / 2 + 1) + " no legal");
        }
        return t;
    }

    // Casos concretos

    @Test
    void capturaUnaPiedraEnLaEsquina() {
        TableroRapido t = jugadas(9, 1, 0, 0, 0, 0, 1);   // negras rodean la piedra blanca de (0,0)

        assertEquals(VACIA, t.get(t.casilla(0, 0)));
        assertEquals(1, t.getCapturadasUltima());
        assertEquals(1, t.getCapturas(NEGRA));
        assertEquals(BLANCA, t.getTurno());
    }

    @Test
    void capturaUnGrupoDeVariasPiedras() {
        // Blancas en (0,0) y (1,0); negras las rodean en (2,0), (0,1) y (1,1)
        TableroRapido t = jugadas(9, 2, 0, 0, 0, 0, 1, 1, 0, 1, 1);

        assertEquals(VACIA, t.get(t.casilla(0, 0)));
        assertEquals(VACIA, t.get(t.casilla(1, 0)));
        assertEquals(2, t.getCapturas(NEGRA));
    }

    @Test
    void elSuicidioNoEsLegal() {
        // Negras en (1,0) y (0,1): para las blancas, (0,0) sería suicidio
        TableroRapido t = jugadas(9, 1, 0, 8, 8, 0, 1);

        assertFalse(t.esLegal(t.casilla(0, 0)));
        assertFalse(t.jugar(t.casilla(0, 0)));
        assertEquals(BLANCA, t.getTurno());   // no ha cambiado nada
    }

    @Test
    void elKoImpideRecapturarEnseguidaPeroNoDespues() {
        // Negras en (1,0) (0,1) (1,2) y blancas en (2,0) (3,1) (2,2): forma de ko. Blancas juegan (1,1)
        // y negras la capturan desde (2,1); blancas no pueden volver a (1,1) en la jugada siguiente
        TableroRapido t = jugadas(9,
                1, 0, 2, 0,     // N (1,0)  B (2,0)
                0, 1, 3, 1,     // N (0,1)  B (3,1)
                1, 2, 2, 2,     // N (1,2)  B (2,2)
                8, 8, 1, 1,     // N lejos  B (1,1): queda en atari
                2, 1);          // N (2,1): captura (1,1)
        int punto = t.casilla(1, 1);

        assertEquals(punto, t.getKo());
        assertFalse(t.esLegal(punto));                  // blancas no pueden recapturar ya
        assertTrue(t.jugar(t.casilla(8, 0)));           // blancas juegan en otro sitio
        assertTrue(t.jugar(t.casilla(7, 8)));           // negras también
        assertTrue(t.esLegal(punto));                   // ahora sí pueden
        assertEquals(NINGUNA, t.getKo());
    }

    @Test
    void cuentaLasLibertadesSinRepetir() {
        TableroRapido t = jugadas(9, 4, 4, 0, 0, 4, 5);   // dos negras juntas en el centro

        assertEquals(6, t.libertades(t.casilla(4, 4), 10));
        assertEquals(3, t.libertades(t.casilla(4, 4), 3));   // se para al llegar al máximo
        assertEquals(2, t.libertades(t.casilla(0, 0), 10));  // la blanca de la esquina: (1,0) y (0,1)
    }

    @Test
    void reconoceLosOjos() {
        // Negras rodean (0,0): (1,0) y (0,1); la diagonal (1,1) es blanca
        TableroRapido t = jugadas(9, 1, 0, 1, 1, 0, 1);

        assertFalse(t.esOjo(t.casilla(0, 0), NEGRA));   // en la esquina no se admite ninguna diagonal rival
        TableroRapido sinRival = jugadas(9, 1, 0, 8, 8, 0, 1);
        assertTrue(sinRival.esOjo(sinRival.casilla(0, 0), NEGRA));
        assertFalse(sinRival.esOjo(sinRival.casilla(0, 0), BLANCA));
    }

    @Test
    void elRecuentoEsPorAreaConKomi() {
        TableroRapido t = jugadas(9, 4, 4);   // una sola piedra negra: todo el tablero es suyo

        assertEquals(81, t.area(NEGRA));
        assertEquals(0, t.area(BLANCA));
        assertEquals(81 - 7.5, t.resultado());
    }

    @Test
    void unaCopiaEsIndependiente() {
        TableroRapido t = jugadas(9, 4, 4);
        TableroRapido copia = t.copiar();

        copia.jugar(copia.casilla(3, 3));

        assertEquals(VACIA, t.get(t.casilla(3, 3)));
        assertEquals(BLANCA, t.getTurno());
        assertEquals(BLANCA, copia.get(copia.casilla(3, 3)));
    }

    @Test
    void seCreaDesdeUnaPartidaDeVerdad() {
        GameState g = new GameState(9, 6.5);
        GoRules.jugar(g, Piedra.NEGRA, new Point(1, 0));
        GoRules.jugar(g, Piedra.BLANCA, new Point(0, 0));
        GoRules.jugar(g, Piedra.NEGRA, new Point(0, 1));   // captura

        TableroRapido t = TableroRapido.desde(g);

        assertEquals(BLANCA, t.getTurno());
        assertEquals(1, t.getCapturas(NEGRA));
        assertEquals(NEGRA, t.get(t.casilla(1, 0)));
        assertEquals(VACIA, t.get(t.casilla(0, 0)));
        assertEquals(6.5, t.getKomi());
    }

    @Test
    void recuerdaLaUltimaJugada() {
        TableroRapido t = new TableroRapido(9, 7.5);
        assertEquals(NINGUNA, t.getUltima());

        t.jugar(t.casilla(4, 4));
        assertEquals(t.casilla(4, 4), t.getUltima());
        assertEquals(t.casilla(4, 4), t.copiar().getUltima());

        t.pasar();
        assertEquals(NINGUNA, t.getUltima());
    }

    @Test
    void encuentraLaLibertadDeUnGrupoEnAtari() {
        // Blancas en (0,0) y (1,0); negras en (0,1) y (1,1): a las blancas solo les queda (2,0)
        TableroRapido t = jugadas(9, 0, 1, 0, 0, 1, 1, 1, 0);

        assertEquals(t.casilla(2, 0), t.libertadDe(t.casilla(0, 0)));
        assertEquals(NINGUNA, t.libertadDe(t.casilla(5, 5)));   // casilla vacía
    }

    @Test
    void sabeDeQuienEsCadaCasilla() {
        // Pared negra en x = 3 y blanca en x = 5: la columna x = 4 queda entre las dos
        TableroRapido t = new TableroRapido(9, 7.5);
        for (int y = 0; y < 9; y++) {
            t.jugar(t.casilla(3, y));
            t.jugar(t.casilla(5, y));
        }
        int[] dueno = new int[t.getCasillas()];

        t.propietarios(dueno);

        assertEquals(NEGRA, dueno[t.casilla(0, 0)]);
        assertEquals(NEGRA, dueno[t.casilla(3, 8)]);
        assertEquals(VACIA, dueno[t.casilla(4, 4)]);   // toca piedras de los dos colores
        assertEquals(BLANCA, dueno[t.casilla(8, 8)]);
        assertEquals(36, t.area(NEGRA));
        assertEquals(36, t.area(BLANCA));
    }

    // Equivalencia con GoRules

    @Test
    void juegaIgualQueGoRulesEnPartidasAlAzar() {
        Random azar = new Random(2026);
        for (int partida = 0; partida < 40; partida++) {
            compararPartidaAlAzar(partida % 4 == 3 ? 13 : 9, azar);
        }
    }

    /**
     * Juega una partida al azar a la vez con los dos tableros y, antes de cada jugada,
     * compara qué jugadas permite cada uno; después de cada jugada, compara las posiciones.
     * La única diferencia permitida es el superko: GoRules prohíbe repetir cualquier posición
     * anterior y TableroRapido solo el ko simple.
     */
    private static void compararPartidaAlAzar(int tamano, Random azar) {
        GameState g = new GameState(tamano, 7.5);
        TableroRapido t = new TableroRapido(tamano, 7.5);
        Set<String> posiciones = new HashSet<>();
        posiciones.add(dibujo(t));
        int maximo = tamano * tamano * 3;
        for (int jugada = 0; jugada < maximo && g.getPasesConsecutivos() < 2; jugada++) {
            Piedra turno = g.getTurno();
            List<Integer> candidatas = new ArrayList<>();
            for (int c = 0; c < t.getCasillas(); c++) {
                boolean legalRapido = t.esLegal(c);
                boolean legalReglas = GoRules.esLegal(g, turno, t.punto(c));
                if (legalReglas) {
                    assertTrue(legalRapido, "GoRules permite " + t.punto(c) + " y TableroRapido no");
                } else if (legalRapido) {
                    TableroRapido prueba = t.copiar();
                    prueba.jugar(c);
                    assertTrue(posiciones.contains(dibujo(prueba)),
                            "TableroRapido permite " + t.punto(c) + " y no es un caso de superko");
                }
                if (legalReglas && !t.esOjo(c, TableroRapido.codigo(turno))) {
                    candidatas.add(c);
                }
            }
            if (candidatas.isEmpty()) {
                GoRules.pasar(g, turno);
                t.pasar();
            } else {
                int c = candidatas.get(azar.nextInt(candidatas.size()));
                GoRules.jugar(g, turno, t.punto(c));
                assertTrue(t.jugar(c));
                posiciones.add(dibujo(t));
            }
            comparar(g, t);
        }
        Score puntos = ScoreCalculator.calcular(g.getTablero(), Set.of(), g.getKomi());
        assertEquals(puntos.getNegras(), t.area(NEGRA));
        assertEquals(puntos.getBlancas(), t.area(BLANCA) + t.getKomi());
    }

    private static void comparar(GameState g, TableroRapido t) {
        Board b = g.getTablero();
        for (int y = 0; y < b.getTamano(); y++) {
            for (int x = 0; x < b.getTamano(); x++) {
                assertEquals(b.get(x, y), TableroRapido.piedra(t.get(t.casilla(x, y))), "Casilla " + x + "," + y);
            }
        }
        assertEquals(TableroRapido.codigo(g.getTurno()), t.getTurno());
        assertEquals(g.getCapturas(Piedra.NEGRA), t.getCapturas(NEGRA));
        assertEquals(g.getCapturas(Piedra.BLANCA), t.getCapturas(BLANCA));
    }

    /** La posición como texto, para saber si se repite. */
    private static String dibujo(TableroRapido t) {
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < t.getCasillas(); c++) {
            sb.append(t.get(c));
        }
        return sb.toString();
    }
}
