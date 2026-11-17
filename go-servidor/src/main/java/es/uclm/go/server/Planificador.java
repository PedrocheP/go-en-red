package es.uclm.go.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Ejecuta tareas más tarde: dentro de un tiempo o cada cierto tiempo. Lo usa el servidor para
 * lo que no empieza con un mensaje de un cliente: que a un jugador se le acabe el tiempo, que
 * pase el plazo para volver tras una desconexión, que un bot juegue...
 * <p>
 * Todas las tareas se ejecutan en un único hilo propio y <b>con el cerrojo cogido</b> (el de la
 * Sala), igual que los mensajes de los clientes: así una tarea puede tocar la sala o una partida
 * sin que nadie más lo haga a la vez. Por la misma razón deben ser cortas y no esperar a nada
 * lento (ni red ni base de datos).
 * <p>
 * El hilo no se crea hasta que se programa la primera tarea.
 */
public final class Planificador {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(Planificador.class);

    // Atributos
    private final Object cerrojo;
    private ScheduledThreadPoolExecutor hilo;   // null hasta la primera tarea
    private boolean cerrado;

    // Constructores
    /**
     * @param cerrojo el objeto con el que se sincroniza cada tarea (la Sala)
     */
    public Planificador(Object cerrojo) {
        this.cerrojo = cerrojo;
    }

    // Metodos
    /**
     * Ejecuta una tarea una sola vez, cuando pase el tiempo indicado.
     *
     * @param esperaMs cuánto falta para ejecutarla (0 o menos = cuanto antes)
     * @param tarea    lo que hay que hacer, con el cerrojo ya cogido
     * @return la tarea programada: con {@code cancel(false)} se anula si aún no ha empezado
     * @throws IllegalStateException si el planificador ya está cerrado
     */
    public ScheduledFuture<?> programar(long esperaMs, Runnable tarea) {
        try {
            return getHilo().schedule(conCerrojo(tarea), Math.max(0, esperaMs), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            throw new IllegalStateException("El planificador ya está cerrado.", e);
        }
    }

    /**
     * Ejecuta una tarea una y otra vez, dejando pasar el tiempo indicado entre el final de una
     * ejecución y el principio de la siguiente. Si una ejecución falla, las siguientes continúan.
     *
     * @param cadaMs cada cuánto (mayor que 0); la primera ejecución también espera este tiempo
     * @param tarea  lo que hay que hacer, con el cerrojo ya cogido
     * @return la tarea programada: con {@code cancel(false)} deja de repetirse
     * @throws IllegalStateException si el planificador ya está cerrado
     */
    public ScheduledFuture<?> repetir(long cadaMs, Runnable tarea) {
        if (cadaMs <= 0) {
            throw new IllegalArgumentException("El intervalo debe ser mayor que 0.");
        }
        try {
            return getHilo().scheduleWithFixedDelay(conCerrojo(tarea), cadaMs, cadaMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            throw new IllegalStateException("El planificador ya está cerrado.", e);
        }
    }

    /**
     * Envuelve la tarea para que se ejecute con el cerrojo cogido y para que un fallo suyo
     * quede en el registro en lugar de perderse (o de parar una tarea que se repite).
     */
    private Runnable conCerrojo(Runnable tarea) {
        return () -> {
            try {
                synchronized (cerrojo) {
                    tarea.run();
                }
            } catch (RuntimeException e) {
                LOG.error("Ha fallado una tarea programada", e);
            }
        };
    }

    /** Devuelve el hilo de las tareas, creándolo si es la primera vez. */
    private synchronized ScheduledThreadPoolExecutor getHilo() {
        if (cerrado) {
            throw new RejectedExecutionException();
        }
        if (hilo == null) {
            hilo = new ScheduledThreadPoolExecutor(1, tarea -> {
                Thread t = new Thread(tarea, "Planificador");
                t.setDaemon(true);   // no impide que el programa termine
                return t;
            });
            hilo.setRemoveOnCancelPolicy(true);   // una tarea anulada no se queda ocupando memoria
        }
        return hilo;
    }

    /**
     * Anula todas las tareas pendientes y deja de admitir otras. La que se esté ejecutando en
     * ese momento termina con normalidad. Llamarlo más de una vez no hace nada malo.
     */
    public synchronized void cerrar() {
        cerrado = true;
        if (hilo != null) {
            hilo.shutdownNow();
        }
    }

    // Getters
    /** @return cuántas tareas están esperando su momento (las que se repiten cuentan siempre) */
    public synchronized int getPendientes() {
        return hilo == null ? 0 : hilo.getQueue().size();
    }

    /** @return true si ya se ha llamado a cerrar() */
    public synchronized boolean estaCerrado() {
        return cerrado;
    }
}
