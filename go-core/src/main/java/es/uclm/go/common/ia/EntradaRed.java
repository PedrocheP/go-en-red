package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

/**
 * Lo que "ve" la red neuronal de una posición: varios planos del tamaño del tablero con unos y
 * ceros. Siempre desde el punto de vista del jugador al que le toca ("propias" son las suyas),
 * así una misma red sirve para los dos colores.
 * <p>
 * Los planos, en este orden (el entrenamiento en Python los usa tal cual, ver
 * ia-entrenamiento/README.md):
 * <ol start="0">
 *   <li>piedras propias</li>
 *   <li>piedras del rival</li>
 *   <li>casillas vacías donde no se puede jugar (suicidio o ko)</li>
 *   <li>piedras propias en atari (su grupo tiene una libertad)</li>
 *   <li>piedras del rival en atari</li>
 *   <li>piedras propias con dos libertades</li>
 *   <li>piedras del rival con dos libertades</li>
 *   <li>la última jugada del rival</li>
 *   <li>todo unos si juegan las negras (las blancas tienen el komi a favor)</li>
 *   <li>todo unos (con el relleno de ceros de las convoluciones, marca dónde está el borde)</li>
 * </ol>
 */
public final class EntradaRed {

    // Constantes
    /** Cuántos planos tiene la entrada. */
    public static final int PLANOS = 10;
    private static final int PROPIAS = 0;
    private static final int RIVALES = 1;
    private static final int ILEGALES = 2;
    private static final int ATARI_PROPIAS = 3;
    private static final int ATARI_RIVALES = 4;
    private static final int DOS_PROPIAS = 5;
    private static final int DOS_RIVALES = 6;
    private static final int ULTIMA = 7;
    private static final int JUEGAN_NEGRAS = 8;
    private static final int UNOS = 9;

    // Constructores
    private EntradaRed() {
    }

    // Metodos
    /**
     * Los planos de una posición de la búsqueda.
     *
     * @param t       el tablero (juega t.getTurno())
     * @param ultima  la casilla de la última jugada, o TableroRapido.NINGUNA si fue un pase o no hay
     * @param legales legales[c] = se puede jugar en c (lo decide quien llama: TableroRapido o GoRules)
     * @param destino donde se escriben: PLANOS * casillas valores, plano a plano (se sobrescribe todo)
     */
    public static void calcular(TableroRapido t, int ultima, boolean[] legales, float[] destino) {
        int n = t.getCasillas();
        java.util.Arrays.fill(destino, 0, PLANOS * n, 0f);
        int yo = t.getTurno();
        // Las libertades se cuentan una vez por grupo: el primero que se ve de cada grupo las apunta
        int[] libertades = new int[n];
        for (int c = 0; c < n; c++) {
            int color = t.get(c);
            if (color == TableroRapido.VACIA) {
                if (!legales[c]) {
                    destino[ILEGALES * n + c] = 1;
                }
                continue;
            }
            boolean propia = color == yo;
            destino[(propia ? PROPIAS : RIVALES) * n + c] = 1;
            if (libertades[c] == 0) {
                apuntarGrupo(t, c, t.libertades(c, 3), libertades);
            }
            if (libertades[c] == 1) {
                destino[(propia ? ATARI_PROPIAS : ATARI_RIVALES) * n + c] = 1;
            } else if (libertades[c] == 2) {
                destino[(propia ? DOS_PROPIAS : DOS_RIVALES) * n + c] = 1;
            }
        }
        if (ultima >= 0) {
            destino[ULTIMA * n + ultima] = 1;
        }
        float negras = yo == TableroRapido.NEGRA ? 1 : 0;
        for (int c = 0; c < n; c++) {
            destino[JUEGAN_NEGRAS * n + c] = negras;
            destino[UNOS * n + c] = 1;
        }
    }

    /**
     * Los planos de una posición de la partida de verdad: la legalidad la decide GoRules (que
     * también conoce el superko) y la última jugada, la partida.
     *
     * @return PLANOS * casillas valores, plano a plano
     */
    public static float[] desde(GameState estado) {
        TableroRapido t = TableroRapido.desde(estado);
        float[] destino = new float[PLANOS * t.getCasillas()];
        calcular(t, ultimaDe(estado, t), legalesSegunReglas(estado, t), destino);
        return destino;
    }

    /** @return la casilla de la última jugada de la partida, o NINGUNA si fue un pase o aún no hay */
    static int ultimaDe(GameState estado, TableroRapido t) {
        Point p = estado.getUltimaJugada();
        if (p == null || estado.getPasesConsecutivos() > 0) {
            return TableroRapido.NINGUNA;
        }
        return t.casilla(p.getX(), p.getY());
    }

    /** @return legales[c] según GoRules (con superko): lo que de verdad se puede jugar en la partida */
    static boolean[] legalesSegunReglas(GameState estado, TableroRapido t) {
        boolean[] legales = new boolean[t.getCasillas()];
        for (int c = 0; c < legales.length; c++) {
            legales[c] = t.get(c) == TableroRapido.VACIA && GoRules.esLegal(estado, estado.getTurno(), t.punto(c));
        }
        return legales;
    }

    /** Apunta las libertades de un grupo en todas sus piedras (recorriéndolo por los vecinos). */
    private static void apuntarGrupo(TableroRapido t, int c, int valor, int[] libertades) {
        int color = t.get(c);
        int[] pila = new int[t.getCasillas()];
        int arriba = 0;
        pila[arriba++] = c;
        libertades[c] = valor;
        while (arriba > 0) {
            int s = pila[--arriba];
            for (int v : t.getVecinos(s)) {
                if (t.get(v) == color && libertades[v] == 0) {
                    libertades[v] = valor;
                    pila[arriba++] = v;
                }
            }
        }
    }
}
