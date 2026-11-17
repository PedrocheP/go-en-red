package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Point;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Estima qué piedras están muertas al final de una partida, para el recuento: juega muchas
 * simulaciones desde la posición y mira de quién acaba siendo cada intersección. Una piedra
 * está muerta si, en la mayoría de simulaciones, su intersección acaba siendo del rival.
 * La mitad de las simulaciones empieza cada color, para no dar ventaja a ninguno (en el
 * recuento la partida ya ha terminado: no hay turno que respetar).
 * Se decide por grupos enteros, como se marcan en el recuento.
 */
public final class EstimadorMuertas {

    // Constantes
    /**
     * Proporción de simulaciones en las que el rival tiene que quedarse la intersección.
     * Medido: una piedra suelta en una zona rival de 36 casillas acaba siendo del rival en
     * un 58 % de las simulaciones, y en una de 45 o más, en un 50 % (ahí sí está en el aire).
     */
    private static final double UMBRAL = 0.55;

    // Constructores
    private EstimadorMuertas() {
    }

    // Metodos
    /**
     * @param estado       la partida (normalmente ya en recuento)
     * @param simulaciones cuántas simulaciones jugar (con 1000 es estable en 9x9)
     * @param azar         el generador de números aleatorios
     * @return las piedras que estima muertas (de los dos colores)
     */
    public static Set<Point> estimar(GameState estado, int simulaciones, Random azar) {
        TableroRapido inicio = TableroRapido.desde(estado);
        int casillas = inicio.getCasillas();
        int[] delRival = new int[casillas];   // en cuántas simulaciones cada piedra acaba siendo del rival
        int[] dueno = new int[casillas];
        Simulador simulador = new Simulador(azar, casillas);
        for (int i = 0; i < simulaciones; i++) {
            TableroRapido t = inicio.copiar();
            if (i % 2 != 0) {
                t.pasar();   // en las impares empieza el otro color
            }
            simulador.simular(t, null, dueno);
            for (int c = 0; c < casillas; c++) {
                int color = inicio.get(c);
                if (color != TableroRapido.VACIA && dueno[c] == TableroRapido.opuesto(color)) {
                    delRival[c]++;
                }
            }
        }
        // Por grupos: un grupo está muerto si, de media, sus piedras acaban siendo del rival
        Set<Point> muertas = new HashSet<>();
        boolean[] visto = new boolean[casillas];
        int[] pila = new int[casillas];
        for (int c = 0; c < casillas; c++) {
            if (inicio.get(c) == TableroRapido.VACIA || visto[c]) {
                continue;
            }
            int color = inicio.get(c);
            int fin = 0;
            int cima = 0;
            pila[cima++] = c;
            visto[c] = true;
            long suma = 0;
            while (fin < cima) {
                int s = pila[fin++];
                suma += delRival[s];
                for (int v : inicio.getVecinos(s)) {
                    if (inicio.get(v) == color && !visto[v]) {
                        visto[v] = true;
                        pila[cima++] = v;
                    }
                }
            }
            if (suma >= UMBRAL * simulaciones * cima) {
                for (int k = 0; k < cima; k++) {
                    muertas.add(inicio.punto(pila[k]));
                }
            }
        }
        return muertas;
    }
}
