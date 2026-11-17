package es.uclm.go.common.ia;

import java.util.Random;

/**
 * Juega una partida simulada hasta el final, muy deprisa, con jugadas "con sentido":
 * si la última jugada del rival dejó su grupo en atari, lo captura; si dejó en atari a un
 * grupo propio, lo saca; y si no, juega al azar sin rellenar sus propios ojos.
 * Lo usan IAMonteCarlo (miles de veces por jugada) y EstimadorMuertas.
 */
final class Simulador {

    // Atributos
    private final Random azar;
    private final int[] libres;

    // Constructores
    /**
     * @param azar     el generador de números aleatorios
     * @param casillas cuántas casillas tiene el tablero
     */
    Simulador(Random azar, int casillas) {
        this.azar = azar;
        this.libres = new int[casillas];
    }

    // Metodos
    /**
     * Juega desde la posición de t hasta que los dos pasan seguidos (dentro de la simulación)
     * o se llega a un máximo de jugadas. Modifica t.
     *
     * @param t        el tablero (se modifica)
     * @param registro si no es null, se apuntan en él las jugadas hechas (para RAVE)
     * @param dueno    si no es null, se escribe a quién pertenece cada casilla al final
     * @return el ganador por área con komi: NEGRA o BLANCA (VACIA si empatan)
     */
    int simular(TableroRapido t, Registro registro, int[] dueno) {
        int maximo = t.getCasillas() * 2;
        int pases = 0;
        for (int i = 0; i < maximo && pases < 2; i++) {
            int quien = t.getTurno();
            int c = elegir(t);
            if (c == TableroRapido.NINGUNA) {
                t.pasar();
                pases++;
            } else {
                t.jugar(c);
                pases = 0;
                if (registro != null) {
                    registro.anadir(c, quien);
                }
            }
        }
        if (dueno != null) {
            t.propietarios(dueno);
        }
        return ganador(t);
    }

    /** @return el ganador por área con komi de la posición tal como está */
    static int ganador(TableroRapido t) {
        double resultado = t.resultado();
        if (resultado > 0) {
            return TableroRapido.NEGRA;
        }
        return resultado < 0 ? TableroRapido.BLANCA : TableroRapido.VACIA;
    }

    /** La jugada de la simulación para el jugador al que le toca, o NINGUNA para pasar. */
    private int elegir(TableroRapido t) {
        int yo = t.getTurno();
        int ultima = t.getUltima();
        if (ultima != TableroRapido.NINGUNA) {
            // 1. Capturar el grupo del rival que acaba de jugar, si se ha quedado en atari
            if (t.libertades(ultima, 2) == 1) {
                int l = t.libertadDe(ultima);
                if (t.esLegal(l)) {
                    return l;
                }
            }
            // 2. Salvar un grupo propio que la última jugada ha dejado en atari
            for (int v : t.getVecinos(ultima)) {
                if (t.get(v) == yo && t.libertades(v, 2) == 1) {
                    int l = t.libertadDe(v);
                    if (t.esLegal(l) && !t.esOjo(l, yo)) {
                        return l;
                    }
                }
            }
        }
        // 3. Al azar entre las vacías, sin rellenar ojos propios
        int n = 0;
        for (int c = 0; c < t.getCasillas(); c++) {
            if (t.get(c) == TableroRapido.VACIA) {
                libres[n++] = c;
            }
        }
        while (n > 0) {
            int i = azar.nextInt(n);
            int c = libres[i];
            libres[i] = libres[--n];
            if (!t.esOjo(c, yo) && t.esLegal(c)) {
                return c;
            }
        }
        return TableroRapido.NINGUNA;
    }

    // Clases auxiliares
    /** Lista de jugadas (casilla y color) de una simulación, sin crear objetos por jugada. */
    static final class Registro {

        // Atributos
        private final int[] casillas;
        private final int[] colores;
        private int tamano;

        // Constructores
        Registro(int capacidad) {
            casillas = new int[capacidad];
            colores = new int[capacidad];
        }

        // Metodos
        void anadir(int casilla, int color) {
            if (tamano < casillas.length) {
                casillas[tamano] = casilla;
                colores[tamano] = color;
                tamano++;
            }
        }

        void vaciar() {
            tamano = 0;
        }

        // Getters
        int getTamano() {
            return tamano;
        }

        int getCasilla(int i) {
            return casillas[i];
        }

        int getColor(int i) {
            return colores[i];
        }
    }
}
