package es.uclm.go.common.model;

import java.util.Random;

/**
 * Hashing de Zobrist: asigna un número aleatorio de 64 bits a cada par (casilla, color).
 * El hash de una posición es el XOR de los números de todas sus piedras, de modo que
 * poner o quitar una piedra solo cuesta un XOR. Se usa para detectar posiciones repetidas (ko).
 */

final class Zobrist {

    // Constantes
    static final int MAX_TAMANO = 19;
    private static final int NUM_COLORES = 2;
    private static final long SEMILLA = 20261029L;
    private static final int INDICE_NEGRA = 0;
    private static final int INDICE_BLANCA = 1;
    private static final long[][][] TABLA = new long[MAX_TAMANO][MAX_TAMANO][NUM_COLORES];

    // Bloque estático: rellena la tabla una sola vez, al cargar la clase
    static{
        // Semilla fija: el mismo tablero da el mismo hash en cliente y servidor.
        Random r = new Random(SEMILLA);
        for (int x = 0; x < MAX_TAMANO; x++) {
            for (int y = 0; y < MAX_TAMANO; y++) {
                for (int c = 0; c < NUM_COLORES; c++) {
                    TABLA[x][y][c] = r.nextLong();
                }
            }
        }
    }

    // Constructores
    private Zobrist(){ }

    // Metodos
    static long valor(int x, int y, Piedra piedra){
        return TABLA[x][y][piedra == Piedra.NEGRA ? INDICE_NEGRA : INDICE_BLANCA];
    }
}
