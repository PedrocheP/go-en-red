package es.uclm.go.common.gui;

import es.uclm.go.common.ia.Analisis;
import es.uclm.go.common.model.GameState;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.SwingWorker;

/**
 * Analiza posiciones en segundo plano para una ventana, sin congelarla: el análisis se hace en
 * un SwingWorker y el resultado llega en el hilo de Swing. Solo hay un análisis a la vez: pedir
 * otro cancela el que estuviera en marcha (su resultado ya no interesa).
 */
public final class Analista {

    // Atributos
    private final long tiempoMs;
    private SwingWorker<Analisis, Void> tarea;   // null si no está analizando

    // Constructores
    /**
     * @param tiempoMs cuánto piensa en cada posición
     */
    public Analista(long tiempoMs) {
        this.tiempoMs = tiempoMs;
    }

    // Metodos
    /**
     * Empieza a analizar una posición. Hay que llamarlo en el hilo de Swing.
     *
     * @param copia      la posición: una copia que nadie más toque mientras se analiza
     * @param alAnalizar recibe el análisis en el hilo de Swing (no se llama si se cancela)
     */
    public void analizar(GameState copia, Consumer<Analisis> alAnalizar) {
        cancelar();
        SwingWorker<Analisis, Void> nueva = new SwingWorker<>() {
            @Override
            protected Analisis doInBackground() {
                return Analisis.analizar(copia, tiempoMs);
            }

            @Override
            protected void done() {
                if (tarea != this || isCancelled()) {
                    return;   // la han cancelado o ya hay otra: este resultado no vale
                }
                tarea = null;
                try {
                    alAnalizar.accept(get());
                } catch (CancellationException | InterruptedException | ExecutionException e) {
                    // sin análisis no pasa nada: la ventana sigue igual
                }
            }
        };
        tarea = nueva;
        nueva.execute();
    }

    /** Para el análisis en marcha, si lo hay. */
    public void cancelar() {
        if (tarea != null) {
            tarea.cancel(true);
            tarea = null;
        }
    }

    // Getters
    /** @return true si hay un análisis en marcha */
    public boolean isAnalizando() {
        return tarea != null;
    }
}
