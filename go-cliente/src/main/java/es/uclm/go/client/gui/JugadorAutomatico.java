package es.uclm.go.client.gui;

import es.uclm.go.client.NivelIA;
import es.uclm.go.common.ia.EstimadorMuertas;
import es.uclm.go.common.ia.JugadorIA;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.Point;

import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;

/**
 * El modo automático: hace pensar a la IA en un hilo aparte (SwingWorker) para que la ventana
 * no se congele, y entrega el resultado en el hilo de Swing. No envía nada por la red: eso lo
 * hace la ventana con lo que recibe, igual que si hubiera pulsado el jugador.
 * <p>
 * 💡 SwingWorker ejecuta doInBackground() en otro hilo y, al acabar, done() en el hilo de Swing,
 * que es el único que puede tocar la ventana. cancel(true) interrumpe el hilo: las IAs lo
 * comprueban y dejan de pensar enseguida.
 * <p>
 * Solo se usa desde el hilo de Swing. Como mucho hay una tarea a la vez.
 */
public final class JugadorAutomatico {

    // Constantes
    /** Pausa mínima por jugada, para que una IA rápida no juegue antes de que se vea la jugada anterior. */
    public static final long PAUSA_MS = 600;
    /** Simulaciones para decidir las piedras muertas en el recuento. */
    private static final int SIMULACIONES_MUERTAS = 1000;

    // Atributos
    private final long pausaMs;
    private final Consumer<String> alFallar;
    private NivelIA nivel;
    private JugadorIA ia;
    private SwingWorker<?, ?> tarea;   // null si no está pensando

    // Constructores
    /**
     * @param nivel    el nivel con el que empieza
     * @param pausaMs  pausa mínima por jugada (PAUSA_MS; 0 en los tests)
     * @param alFallar qué hacer si la IA falla (recibe el mensaje de error), en el hilo de Swing
     */
    public JugadorAutomatico(NivelIA nivel, long pausaMs, Consumer<String> alFallar) {
        this.nivel = nivel;
        this.ia = nivel.crearIA();
        this.pausaMs = pausaMs;
        this.alFallar = alFallar;
    }

    // Metodos
    /**
     * Empieza a pensar la jugada. Cuando acaba, llama a alDecidir en el hilo de Swing con la
     * jugada (vacío = pasar). Si antes se cancela, no llama a nada.
     *
     * @param copia una copia del estado (la IA la lee desde otro hilo)
     */
    public void pensar(GameState copia, Consumer<Optional<Point>> alDecidir) {
        JugadorIA quien = ia;
        long tiempo = nivel.getTiempoMs();
        empezar(new Tarea<>(alDecidir) {
            @Override
            protected Optional<Point> doInBackground() throws InterruptedException {
                long inicio = System.currentTimeMillis();
                Optional<Point> jugada = quien.decidir(copia, tiempo);
                esperarResto(inicio);
                return jugada;
            }
        });
    }

    /**
     * Empieza a estimar las piedras muertas de una partida acabada. Cuando acaba, llama a
     * alEstimar en el hilo de Swing con las muertas (de los dos colores). Si antes se cancela, no.
     *
     * @param copia una copia del estado
     */
    public void estimarMuertas(GameState copia, Consumer<Set<Point>> alEstimar) {
        empezar(new Tarea<>(alEstimar) {
            @Override
            protected Set<Point> doInBackground() throws InterruptedException {
                long inicio = System.currentTimeMillis();
                Set<Point> muertas = EstimadorMuertas.estimar(copia, SIMULACIONES_MUERTAS, new Random());
                esperarResto(inicio);
                return muertas;
            }
        });
    }

    /** Deja de pensar (si estaba pensando): no se entregará ningún resultado. */
    public void cancelar() {
        if (tarea != null) {
            tarea.cancel(true);
            tarea = null;
        }
    }

    private void empezar(SwingWorker<?, ?> nueva) {
        cancelar();
        tarea = nueva;
        nueva.execute();
    }

    /** Espera lo que falte para la pausa mínima. Si interrumpen el hilo, lanza InterruptedException. */
    private void esperarResto(long inicio) throws InterruptedException {
        long resto = pausaMs - (System.currentTimeMillis() - inicio);
        if (resto > 0) {
            Thread.sleep(resto);
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    // Getters
    /** @return true si hay una tarea en marcha */
    public boolean isPensando() {
        return tarea != null;
    }

    public NivelIA getNivel() {
        return nivel;
    }

    /** Cambia el nivel: deja de pensar (si lo estaba) y crea la IA del nivel nuevo. */
    public void setNivel(NivelIA nivel) {
        if (nivel != this.nivel) {
            cancelar();
            this.nivel = nivel;
            this.ia = nivel.crearIA();
        }
    }

    // Clases auxiliares
    /**
     * Tarea con su resultado: al acabar, si sigue siendo la tarea actual y no se ha cancelado,
     * lo entrega; si la IA ha fallado, avisa con alFallar.
     */
    private abstract class Tarea<T> extends SwingWorker<T, Void> {

        // Atributos
        private final Consumer<T> alAcabar;

        // Constructores
        Tarea(Consumer<T> alAcabar) {
            this.alAcabar = alAcabar;
        }

        // Metodos
        @Override
        protected void done() {
            if (tarea != this || isCancelled()) {
                return;   // la han cancelado o ya hay otra: este resultado no vale
            }
            tarea = null;
            try {
                alAcabar.accept(get());
            } catch (CancellationException | InterruptedException e) {
                // no debería pasar: ya se ha comprobado que no se canceló
            } catch (ExecutionException e) {
                alFallar.accept("La IA ha fallado: " + e.getCause());
            }
        }
    }
}
