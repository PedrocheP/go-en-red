package es.uclm.go.common.ia;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Point;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * IA del nivel Fácil: puntúa cada jugada legal con reglas sencillas de Go y elige la mejor.
 * No mira más allá de la jugada siguiente, así que es instantánea y fácil de explicar:
 * <ul>
 *   <li>capturar piedras rivales y salvar las propias que están en atari;</li>
 *   <li>no meterse en atari a sí misma y poner en atari al rival;</li>
 *   <li>en la apertura, jugar en la 3.ª y 4.ª línea y no en el borde;</li>
 *   <li>al final, no jugar dentro de zonas ya rodeadas (propias o del rival) y pasar
 *       cuando ya no quedan jugadas útiles.</li>
 * </ul>
 */
public final class IAHeuristica implements JugadorIA {

    // Constantes
    private static final double CAPTURA = 10;
    private static final double SALVAR = 8;
    private static final double AUTOATARI = -12;
    private static final double DAR_ATARI = 3;
    private static final double ZONA_PROPIA = -3;
    private static final double ZONA_RIVAL = -4;
    private static final double CONTACTO = 0.3;
    private static final double RUIDO = 0.5;
    /** Si la mejor jugada vale menos que esto, es mejor pasar. */
    private static final double UMBRAL_PASAR = -0.5;

    // Atributos
    private final Random azar;

    // Constructores
    public IAHeuristica() {
        this(new Random());
    }

    /** @param azar para elegir entre jugadas que valen casi lo mismo (con semilla fija, se repite) */
    public IAHeuristica(Random azar) {
        this.azar = azar;
    }

    // Metodos
    @Override
    public Optional<Point> decidir(GameState estado, long tiempoMs) {
        TableroRapido t = TableroRapido.desde(estado);
        int yo = t.getTurno();
        // Si el rival acaba de pasar y vamos ganando, pasar termina la partida
        double ventaja = yo == TableroRapido.NEGRA ? t.resultado() : -t.resultado();
        if (estado.getPasesConsecutivos() == 1 && ventaja > 0) {
            return Optional.empty();
        }
        Zonas zonas = new Zonas(t);
        List<Candidata> candidatas = new ArrayList<>();
        for (int c = 0; c < t.getCasillas(); c++) {
            if (t.esLegal(c) && !t.esOjo(c, yo)) {
                candidatas.add(new Candidata(c, valorar(t, c, yo, zonas) + azar.nextDouble() * RUIDO));
            }
        }
        candidatas.sort(Comparator.comparingDouble(Candidata::getValor).reversed());
        for (Candidata cand : candidatas) {
            if (cand.getValor() < UMBRAL_PASAR) {
                break;
            }
            Point p = t.punto(cand.getCasilla());
            if (GoRules.esLegal(estado, estado.getTurno(), p)) {   // por si fuera superko
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    /**
     * Lo que vale jugar en c para el color yo: se juega en una copia y se mira qué ha pasado.
     * Paquete (no privado) para poder probarlo.
     */
    double valorar(TableroRapido t, int c, int yo, Zonas zonas) {
        int rival = TableroRapido.opuesto(yo);
        double valor = 0;

        // Antes de jugar: piedras propias de al lado que están en atari
        int enPeligro = 0;
        for (int v : t.getVecinos(c)) {
            if (t.get(v) == yo && t.libertades(v, 2) == 1) {
                enPeligro += t.tamanoDe(v);
            }
        }

        TableroRapido despues = t.copiar();
        despues.jugar(c);
        int capturadas = despues.getCapturadasUltima();
        int libertades = despues.libertades(c, 3);
        valor += CAPTURA * capturadas;
        if (enPeligro > 0 && libertades >= 2) {
            valor += SALVAR * enPeligro;
        }
        if (libertades == 1) {
            // Meterse en atari es malo, salvo para capturar (puede ser un ko)
            valor += capturadas > 0 ? -1 : AUTOATARI * despues.tamanoDe(c);
        } else {
            for (int v : despues.getVecinos(c)) {
                if (despues.get(v) == rival && despues.libertades(v, 2) == 1) {
                    valor += DAR_ATARI * despues.tamanoDe(v);
                }
            }
        }

        // Dónde está la jugada
        int dueno = zonas.getDuenoCerrado(c);
        if (dueno == yo) {
            valor += ZONA_PROPIA;
        } else if (dueno == rival) {
            valor += ZONA_RIVAL;
        }
        if (zonas.esApertura()) {
            valor += valorApertura(t, c);
        }
        for (int v : t.getVecinos(c)) {
            if (t.get(v) != TableroRapido.VACIA) {
                valor += CONTACTO;   // jugar en contacto (unir o presionar) suele tener más sentido
            }
        }
        return valor;
    }

    /** En la apertura: la 3.ª y 4.ª línea son las buenas; el borde y la 2.ª, malas. */
    private static double valorApertura(TableroRapido t, int c) {
        int n = t.getTamano();
        Point p = t.punto(c);
        int linea = Math.min(Math.min(p.getX(), p.getY()), Math.min(n - 1 - p.getX(), n - 1 - p.getY()));
        return switch (linea) {
            case 0 -> -4;
            case 1 -> -1;
            case 2, 3 -> 2;
            default -> 1;
        };
    }

    @Override
    public String getNombre() {
        return "Fácil";
    }

    // Clases auxiliares
    /** Una jugada posible y lo que vale. */
    private static final class Candidata {

        // Atributos
        private final int casilla;
        private final double valor;

        // Constructores
        private Candidata(int casilla, double valor) {
            this.casilla = casilla;
            this.valor = valor;
        }

        // Getters
        private int getCasilla() {
            return casilla;
        }

        private double getValor() {
            return valor;
        }
    }

    /**
     * Las zonas vacías "cerradas": huecos pequeños rodeados por un solo color, cuando la partida
     * ya está avanzada. Jugar dentro de ellos al final de la partida no sirve de nada.
     */
    static final class Zonas {

        // Atributos
        private final int[] dueno;        // color que cierra el hueco de cada casilla vacía, o VACIA
        private final boolean apertura;

        // Constructores
        Zonas(TableroRapido t) {
            int casillas = t.getCasillas();
            int piedras = 0;
            for (int c = 0; c < casillas; c++) {
                if (t.get(c) != TableroRapido.VACIA) {
                    piedras++;
                }
            }
            this.apertura = piedras < casillas / 5;
            this.dueno = new int[casillas];
            boolean avanzada = piedras >= casillas / 3;
            boolean[] visto = new boolean[casillas];
            int[] pila = new int[casillas];
            for (int c = 0; c < casillas; c++) {
                if (t.get(c) != TableroRapido.VACIA || visto[c]) {
                    continue;
                }
                // Se recorre el hueco: qué casillas tiene y qué colores lo tocan
                List<Integer> hueco = new ArrayList<>();
                boolean tocaNegra = false;
                boolean tocaBlanca = false;
                int cima = 0;
                pila[cima++] = c;
                visto[c] = true;
                while (cima > 0) {
                    int h = pila[--cima];
                    hueco.add(h);
                    for (int v : t.getVecinos(h)) {
                        int col = t.get(v);
                        if (col == TableroRapido.VACIA && !visto[v]) {
                            visto[v] = true;
                            pila[cima++] = v;
                        } else if (col == TableroRapido.NEGRA) {
                            tocaNegra = true;
                        } else if (col == TableroRapido.BLANCA) {
                            tocaBlanca = true;
                        }
                    }
                }
                int color = TableroRapido.VACIA;
                if (avanzada && hueco.size() <= casillas / 10 && tocaNegra != tocaBlanca) {
                    color = tocaNegra ? TableroRapido.NEGRA : TableroRapido.BLANCA;
                }
                for (int h : hueco) {
                    dueno[h] = color;
                }
            }
        }

        // Getters
        /** @return el color que cierra el hueco de c, o VACIA si no está cerrado (o la partida no está avanzada) */
        int getDuenoCerrado(int c) {
            return dueno[c];
        }

        /** @return true si aún hay pocas piedras en el tablero */
        boolean esApertura() {
            return apertura;
        }
    }
}
