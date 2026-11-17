package es.uclm.go.common.gui;

import es.uclm.go.common.ia.Analisis;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.ReproductorPartida;

import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.SwingWorker;

/**
 * Analiza con la IA todas las posiciones de una partida, una tras otra, en segundo plano.
 * Cada resultado llega en el hilo de Swing en cuanto está, así la gráfica se va rellenando.
 * <p>
 * Un movimiento es un <b>error grave</b> si, después de hacerlo, la probabilidad de ganar de
 * quien lo hizo cae {@link #CAIDA_ERROR} o más respecto a la de antes.
 */
public final class RevisorPartida {

    /** Un resultado parcial: la posición n ya está analizada. */
    public record Paso(int n, Analisis analisis) { }

    // Constantes
    /** Lo que tiene que bajar la probabilidad de quien juega para que sea un error grave. */
    public static final double CAIDA_ERROR = 0.20;

    // Atributos
    private final ReproductorPartida reproductor;
    private final long tiempoMs;
    private SwingWorker<Void, Paso> tarea;   // null si no está analizando

    // Constructores
    /**
     * @param reproductor la partida
     * @param tiempoMs    cuánto se piensa cada posición
     */
    public RevisorPartida(ReproductorPartida reproductor, long tiempoMs) {
        this.reproductor = reproductor;
        this.tiempoMs = tiempoMs;
    }

    // Metodos
    /**
     * Empieza a analizar desde la posición 0 hasta la última. Hay que llamarlo en el hilo de Swing.
     *
     * @param alAnalizar recibe cada posición analizada (n y su análisis), en orden y en el hilo de Swing
     * @param alTerminar se llama al acabar todas (no se llama si se cancela)
     */
    public void empezar(BiConsumer<Integer, Analisis> alAnalizar, Runnable alTerminar) {
        cancelar();
        SwingWorker<Void, Paso> nueva = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                for (int n = 0; n <= reproductor.getTotal() && !isCancelled(); n++) {
                    GameState estado = reproductor.estadoEn(n);
                    publish(new Paso(n, Analisis.analizar(estado, tiempoMs)));
                }
                return null;
            }

            @Override
            protected void process(List<Paso> pasos) {
                if (tarea != this) {
                    return;
                }
                for (Paso p : pasos) {
                    alAnalizar.accept(p.n(), p.analisis());
                }
            }

            @Override
            protected void done() {
                if (tarea == this && !isCancelled()) {
                    tarea = null;
                    alTerminar.run();
                }
            }
        };
        tarea = nueva;
        nueva.execute();
    }

    /** Para el análisis, si está en marcha. */
    public void cancelar() {
        if (tarea != null) {
            tarea.cancel(true);
            tarea = null;
        }
    }

    /**
     * ¿Fue un error grave el movimiento n?
     *
     * @param m          el movimiento n (el que lleva de la posición n-1 a la n)
     * @param antesNegras la probabilidad de las negras en la posición n-1
     * @param despuesNegras la de la posición n
     * @return true si la de quien jugó cayó CAIDA_ERROR o más (un abandono no cuenta)
     */
    public static boolean esError(Movimiento m, double antesNegras, double despuesNegras) {
        if (m.getTipo() == Movimiento.Tipo.ABANDONO) {
            return false;
        }
        double caida = m.getColor() == Piedra.NEGRA ? antesNegras - despuesNegras : despuesNegras - antesNegras;
        return caida >= CAIDA_ERROR;
    }

    // Getters
    /** @return true si está analizando */
    public boolean isAnalizando() {
        return tarea != null;
    }
}
