package es.uclm.go.common.model;

import es.uclm.go.common.model.GameState.Fase;
import es.uclm.go.common.model.ResultadoJugada.Tipo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
/**
 * Reglas del Go. Es la única clase que modifica un GameState: el servidor la usa como autoridad,
 * la IA para generar jugadas legales y el cliente para avisar al jugador antes de enviar la jugada.
 */
public final class GoRules {

    // Constructores
    private GoRules() { }

    // Metodos
    /** Intenta colocar una piedra. Si es legal actualiza el estado; si no, el estado no cambia. */
    public static ResultadoJugada jugar(GameState estado, Piedra color, Point p) {
        Simulacion s = simular(estado, color, p);
        if (s.getTipo() != Tipo.OK) {
            return ResultadoJugada.error(s.getTipo());
        }
        estado.registrarJugada(s.getTablero(), p, s.getCapturadas().size());
        return ResultadoJugada.ok(s.getCapturadas());
    }

    /** Comprueba si una jugada es legal sin modificar el estado. */
    public static boolean esLegal(GameState estado, Piedra color, Point p) {
        return simular(estado, color, p).getTipo() == Tipo.OK;
    }

    /** Pasar turno. Dos pases seguidos llevan a la fase de recuento. */
    public static ResultadoJugada pasar(GameState estado, Piedra color) {
        if (estado.getFase() != Fase.JUGANDO) {
            return ResultadoJugada.error(Tipo.PARTIDA_NO_EN_JUEGO);
        }
        if (color != estado.getTurno()) {
            return ResultadoJugada.error(Tipo.NO_ES_TU_TURNO);
        }
        estado.registrarPase();
        return ResultadoJugada.ok(List.of());
    }

    /**
     * Abandonar: se puede hacer en cualquier momento (también fuera de turno o durante el recuento)
     * y gana el rival. Solo se rechaza si la partida ya había terminado.
     */
    public static ResultadoJugada abandonar(GameState estado, Piedra color) {
        if (estado.getFase() == Fase.TERMINADA) {
            return ResultadoJugada.error(Tipo.PARTIDA_NO_EN_JUEGO);
        }
        if (color == Piedra.VACIA) {
            return ResultadoJugada.error(Tipo.NO_ES_TU_TURNO);
        }
        estado.terminar(color.opuesta());
        return ResultadoJugada.ok(List.of());
    }

    /**
     * Cierra el recuento con las piedras muertas acordadas, calcula la puntuación y fija el ganador.
     * Hay que llamarlo solo con la partida en fase RECUENTO; si no, lanza IllegalStateException.
     */
    public static Score finalizarRecuento(GameState estado, Set<Point> muertas) {
        if (estado.getFase() != Fase.RECUENTO) {
            throw new IllegalStateException("La partida no está en fase de recuento");
        }
        Score puntuacion = ScoreCalculator.calcular(estado.getTablero(), muertas, estado.getKomi());
        estado.terminar(puntuacion.getGanador());
        return puntuacion;
    }

    /** Si los jugadores no se ponen de acuerdo sobre las piedras muertas, la partida continúa. */
    public static ResultadoJugada reanudar(GameState estado) {
        if (estado.getFase() != Fase.RECUENTO) {
            return ResultadoJugada.error(Tipo.PARTIDA_NO_EN_JUEGO);
        }
        estado.reanudar();
        return ResultadoJugada.ok(List.of());
    }

    /**
     * Prueba una jugada sobre una copia del tablero y comprueba todas las reglas.
     * No modifica el estado: de eso se encarga jugar() una vez que sabe que es legal.
     */
    private static Simulacion simular(GameState estado, Piedra color, Point p) {
        if (estado.getFase() != Fase.JUGANDO) {
            return fallo(Tipo.PARTIDA_NO_EN_JUEGO);
        }
        if (color != estado.getTurno()) {
            return fallo(Tipo.NO_ES_TU_TURNO);
        }

        Board actual = estado.getTablero();
        if (!actual.dentro(p)) {
            return fallo(Tipo.FUERA_DEL_TABLERO);
        }
        if (actual.get(p) != Piedra.VACIA) {
            return fallo(Tipo.CASILLA_OCUPADA);
        }

        // Trabajamos sobre una copia: el tablero real no se toca hasta confirmar que es legal
        Board nuevo = actual.copia();
        nuevo.set(p, color);

        // 1. Capturar los grupos rivales adyacentes que se quedan sin libertades
        List<Point> capturadas = new ArrayList<>();
        for (Point vecino : nuevo.vecinos(p)) {
            if (nuevo.get(vecino) == color.opuesta()) {
                Group g = nuevo.grupo(vecino);
                if (g.estaCapturado()) {
                    for (Point q : g.getPiedras()) {
                        nuevo.set(q, Piedra.VACIA);
                        capturadas.add(q);
                    }
                }
            }
        }

        // 2. Suicidio: tras capturar, el grupo propio debe conservar alguna libertad
        if (nuevo.grupo(p).estaCapturado()) {
            return fallo(Tipo.SUICIDIO);
        }

        // 3. Ko (superko posicional): no se puede repetir ninguna posición anterior
        if (estado.posicionRepetida(nuevo.getHash())) {
            return fallo(Tipo.KO);
        }

        return new Simulacion(Tipo.OK, nuevo, capturadas);
    }

    private static Simulacion fallo(Tipo tipo) {
        return new Simulacion(tipo, null, List.of());
    }

    /** Resultado interno de probar una jugada: el motivo, el tablero resultante y las capturas. */
    private static final class Simulacion {

        // Atributos
        private final Tipo tipo;
        private final Board tablero;            // null si la jugada no es legal
        private final List<Point> capturadas;

        // Constructores
        private Simulacion(Tipo tipo, Board tablero, List<Point> capturadas) {
            this.tipo = tipo;
            this.tablero = tablero;
            this.capturadas = List.copyOf(capturadas);
        }

        // Getters
        private Tipo getTipo() {
            return tipo;
        }

        private Board getTablero() {
            return tablero;
        }

        private List<Point> getCapturadas() {
            return capturadas;
        }
    }
}
