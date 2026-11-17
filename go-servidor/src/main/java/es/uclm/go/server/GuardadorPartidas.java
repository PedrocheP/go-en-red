package es.uclm.go.server;

import es.uclm.go.server.datos.ErrorBaseDatos;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioJugadores;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Guarda las partidas terminadas en el repositorio. Tiene dos formas de trabajar:
 * <ul>
 *   <li><b>En segundo plano</b> (el servidor de verdad): las partidas se apuntan en una cola
 *       y un único hilo las va guardando en orden. Quien termina una partida no espera a
 *       MySQL, así que una base de datos lenta no para al resto de partidas. Si falla,
 *       lo vuelve a intentar unas cuantas veces antes de rendirse.</li>
 *   <li><b>Inmediato</b> (los tests): guarda en el momento, en el hilo que lo pide.</li>
 * </ul>
 * En los dos casos avisa del resultado a quien lo pidió.
 */
public final class GuardadorPartidas {

    /** Quien quiere saber cómo ha ido el guardado de una partida. */
    public interface Resultado {

        /** La partida ya está en el repositorio. */
        void guardada();

        /**
         * No se ha podido guardar, ni siquiera reintentándolo.
         *
         * @param detalle el motivo, para el registro del servidor
         */
        void noGuardada(String detalle);
    }

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(GuardadorPartidas.class);
    private static final int INTENTOS = 3;
    private static final long ESPERA_ENTRE_INTENTOS_MS = 2000;
    /** Al cerrar el servidor, cuánto se espera a que se guarden las partidas pendientes. */
    private static final long ESPERA_AL_CERRAR_S = 10;

    // Atributos
    private final RepositorioJugadores repositorio;
    private final ExecutorService hilo;   // null = modo inmediato
    private final int intentos;
    private final long esperaMs;

    // Constructores
    private GuardadorPartidas(RepositorioJugadores repositorio, ExecutorService hilo, int intentos, long esperaMs) {
        this.repositorio = repositorio;
        this.hilo = hilo;
        this.intentos = intentos;
        this.esperaMs = esperaMs;
    }

    // Metodos
    /**
     * @param repositorio donde se guardan las partidas
     * @return un guardador que guarda en el momento, sin reintentos
     */
    public static GuardadorPartidas inmediato(RepositorioJugadores repositorio) {
        return new GuardadorPartidas(repositorio, null, 1, 0);
    }

    /**
     * @param repositorio donde se guardan las partidas
     * @return un guardador con su propio hilo; hay que llamar a cerrar() al terminar
     */
    public static GuardadorPartidas enSegundoPlano(RepositorioJugadores repositorio) {
        return enSegundoPlano(repositorio, INTENTOS, ESPERA_ENTRE_INTENTOS_MS);
    }

    /**
     * Igual que el anterior, pero eligiendo los reintentos (los tests no esperan segundos).
     *
     * @param intentos cuántas veces se intenta guardar cada partida como mucho
     * @param esperaMs cuánto se espera entre un intento y el siguiente
     */
    static GuardadorPartidas enSegundoPlano(RepositorioJugadores repositorio, int intentos, long esperaMs) {
        ExecutorService hilo = Executors.newSingleThreadExecutor(tarea -> {
            Thread t = new Thread(tarea, "Guardador de partidas");
            t.setDaemon(true);   // no impide que el programa termine
            return t;
        });
        return new GuardadorPartidas(repositorio, hilo, intentos, esperaMs);
    }

    /**
     * Guarda una partida. En segundo plano vuelve enseguida y el resultado llega más tarde,
     * desde el hilo guardador; en modo inmediato el resultado llega antes de volver.
     *
     * @param partida   la partida terminada
     * @param resultado a quien avisar de cómo ha ido
     */
    public void guardar(PartidaTerminada partida, Resultado resultado) {
        if (hilo == null) {
            intentar(partida, resultado);
            return;
        }
        try {
            hilo.execute(() -> intentar(partida, resultado));
        } catch (RejectedExecutionException e) {
            resultado.noGuardada("El servidor se está cerrando.");
        }
    }

    /** Intenta guardar la partida hasta conseguirlo o agotar los intentos. */
    private void intentar(PartidaTerminada partida, Resultado resultado) {
        String detalle = "";
        for (int i = 1; i <= intentos; i++) {
            try {
                repositorio.registrarPartida(partida);
                resultado.guardada();
                return;
            } catch (RuntimeException e) {
                // ErrorBaseDatos si MySQL no responde; cualquier otro fallo tampoco debe matar al hilo
                detalle = e instanceof ErrorBaseDatos bd ? bd.getDetalle() : e.toString();
                LOG.warn("Intento {} de {} de guardar la partida {}: {}", i, intentos, partida, detalle);
            }
            if (i < intentos && !esperar()) {
                break;
            }
        }
        resultado.noGuardada(detalle);
    }

    /** @return false si han interrumpido la espera (el servidor se cierra): no se reintenta más */
    private boolean esperar() {
        try {
            Thread.sleep(esperaMs);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Deja de admitir partidas y espera (como mucho 10 segundos) a que se guarden las pendientes.
     * En modo inmediato no hace nada.
     */
    public void cerrar() {
        if (hilo == null) {
            return;
        }
        hilo.shutdown();
        try {
            if (!hilo.awaitTermination(ESPERA_AL_CERRAR_S, TimeUnit.SECONDS)) {
                hilo.shutdownNow();
            }
        } catch (InterruptedException e) {
            hilo.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // Getters
    /** @return true si guarda con su propio hilo (el resultado llega más tarde) */
    public boolean isEnSegundoPlano() {
        return hilo != null;
    }
}
