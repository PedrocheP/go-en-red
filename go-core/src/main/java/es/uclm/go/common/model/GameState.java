package es.uclm.go.common.model;

import java.util.HashSet;
import java.util.Set;

/**
 * Estado completo de una partida: tablero, turno, fase, capturas, pases e historial de posiciones.
 * Solo se modifica a través de GoRules: los métodos que cambian el estado son package-private.
 */

public final class GameState {

    /** Fases de una partida. */
    public enum Fase {
        JUGANDO,    // la partida está en curso
        RECUENTO,   // dos pases seguidos: se marcan las piedras muertas
        TERMINADA   // ya hay resultado
    }

    // Atributos
    private Board tablero;
    private final double komi;
    private Piedra turno;
    private Fase fase;
    private int capturasNegras;
    private int capturasBlancas;
    private int pasesConsecutivos;
    private int numeroJugada;
    private Point ultimaJugada;
    private Piedra ganador;
    private final int handicap;
    private final Set<Long> historial = new HashSet<>();

    // Constructores
    public GameState(int tamano, double komi){
        this(tamano, komi, 0);
    }

    /**
     * Crea una partida con hándicap: las negras empiezan con piedras de ventaja ya puestas en
     * los puntos marcados del tablero y las blancas hacen la primera jugada.
     *
     * @param tamano   el tamaño del tablero
     * @param komi     el komi
     * @param handicap las piedras de ventaja: 0 (ninguna: empiezan las negras) o de 2 a 9
     * @throws IllegalArgumentException si el hándicap no es válido
     */
    public GameState(int tamano, double komi, int handicap) {
        this.tablero = new Board(tamano);
        this.komi = komi;
        this.handicap = handicap;
        for (Point p : Handicap.casillas(tamano, handicap)) {
            tablero.set(p, Piedra.NEGRA);
        }
        this.turno = handicap == 0 ? Piedra.NEGRA : Piedra.BLANCA;
        this.fase = Fase.JUGANDO;
        this.historial.add(tablero.getHash());
    }

    /** Constructor de copia (copia profunda). Solo lo usa copiar(). */
    private GameState(GameState otro) {
        this.tablero = otro.tablero.copia();
        this.komi = otro.komi;
        this.handicap = otro.handicap;
        this.turno = otro.turno;
        this.fase = otro.fase;
        this.capturasNegras = otro.capturasNegras;
        this.capturasBlancas = otro.capturasBlancas;
        this.pasesConsecutivos = otro.pasesConsecutivos;
        this.numeroJugada = otro.numeroJugada;
        this.ultimaJugada = otro.ultimaJugada;
        this.ganador = otro.ganador;
        this.historial.addAll(otro.historial);
    }

    /**
     * @return una copia independiente del estado, con su historial de posiciones (para el ko).
     * Sirve para que la IA piense en otro hilo sin tocar el estado que pinta la ventana.
     */
    public GameState copiar() {
        return new GameState(this);
    }

    // Metodos (package-private: solo los usa GoRules)
    /** true si esa huella ya apareció antes en la partida (ko). */
    boolean posicionRepetida(long hash) {
        return historial.contains(hash);
    }

    /** Aplica una jugada ya validada: nuevo tablero, capturas, historial y cambio de turno. */
    void registrarJugada(Board nuevo, Point p, int capturadas) {
        tablero = nuevo;
        if (turno == Piedra.NEGRA) {
            capturasNegras += capturadas;
        } else {
            capturasBlancas += capturadas;
        }
        historial.add(nuevo.getHash());
        ultimaJugada = p;
        pasesConsecutivos = 0;
        numeroJugada++;
        turno = turno.opuesta();
    }

    /** Registra un pase. Con dos pases seguidos se pasa a la fase de recuento. */
    void registrarPase() {
        pasesConsecutivos++;
        numeroJugada++;
        ultimaJugada = null;
        turno = turno.opuesta();
        if (pasesConsecutivos >= 2) {
            fase = Fase.RECUENTO;
        }
    }

    /** Vuelve a jugar si los jugadores no se ponen de acuerdo en el recuento. */
    void reanudar() {
        fase = Fase.JUGANDO;
        pasesConsecutivos = 0;
    }

    /** Cierra la partida con el ganador indicado (VACIA = empate). */
    void terminar(Piedra ganador) {
        this.fase = Fase.TERMINADA;
        this.ganador = ganador;
    }

    // Getters
    public Board getTablero() {
        return tablero;
    }

    public double getKomi() {
        return komi;
    }

    /** @return las piedras de ventaja con las que empezaron las negras (0 si no hay hándicap) */
    public int getHandicap() {
        return handicap;
    }

    public Piedra getTurno() {
        return turno;
    }

    public Fase getFase() {
        return fase;
    }

    /** Piedras rivales capturadas por el color indicado. */
    public int getCapturas(Piedra color) {
        return color == Piedra.NEGRA ? capturasNegras : capturasBlancas;
    }

    public int getPasesConsecutivos() {
        return pasesConsecutivos;
    }

    public int getNumeroJugada() {
        return numeroJugada;
    }

    /** Última piedra colocada, o null si la última acción fue un pase. */
    public Point getUltimaJugada() {
        return ultimaJugada;
    }

    /** null mientras la partida no termine; VACIA si hay empate. */
    public Piedra getGanador() {
        return ganador;
    }

}
