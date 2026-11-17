package es.uclm.go.server;

import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.Estadisticas;
import es.uclm.go.server.datos.FichaJugador;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.server.datos.RepositorioMemoria;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Repositorio para los tests que simula un login lento: el primer login con el nombre
 * indicado se queda esperando hasta que se llama a soltar(). Todo lo demás hace lo mismo
 * que RepositorioMemoria.
 */
final class RepositorioLento implements RepositorioJugadores {

    // Constantes
    private static final long ESPERA_MAXIMA_S = 5;

    // Atributos
    private final RepositorioMemoria memoria = new RepositorioMemoria();
    private final String nombreLento;
    private final CountDownLatch empezado = new CountDownLatch(1);
    private final CountDownLatch soltado = new CountDownLatch(1);
    private boolean yaFrenado;

    // Constructores
    /**
     * @param nombreLento el jugador cuyo primer login se queda esperando
     */
    RepositorioLento(String nombreLento) {
        this.nombreLento = nombreLento;
    }

    // Metodos
    /** Espera (como mucho 5 s) a que el login lento haya empezado. */
    void esperarAQueEmpiece() throws InterruptedException {
        if (!empezado.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
            throw new IllegalStateException("El login lento no ha empezado.");
        }
    }

    /** Deja terminar al login que estaba esperando. */
    void soltar() {
        soltado.countDown();
    }

    @Override
    public ResultadoLogin login(String nombre, String contrasena) {
        if (nombre.equals(nombreLento) && primeraVez()) {
            empezado.countDown();
            try {
                if (!soltado.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Nadie ha soltado el login lento.");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return memoria.login(nombre, contrasena);
    }

    /** @return true solo la primera vez que se llama */
    private synchronized boolean primeraVez() {
        boolean primera = !yaFrenado;
        yaFrenado = true;
        return primera;
    }

    @Override
    public Optional<Estadisticas> getEstadisticas(String nombre) {
        return memoria.getEstadisticas(nombre);
    }

    @Override
    public void registrarPartida(PartidaTerminada partida) {
        memoria.registrarPartida(partida);
    }

    @Override
    public Optional<FichaJugador> getFicha(String nombre) {
        return memoria.getFicha(nombre);
    }

    @Override
    public List<PartidaHistorial> historial(String nombre, int maximo) {
        return memoria.historial(nombre, maximo);
    }

    @Override
    public Optional<Repeticion> getRepeticion(int id) {
        return memoria.getRepeticion(id);
    }

    @Override
    public List<Estadisticas> ranking() {
        return memoria.ranking();
    }

    @Override
    public List<String> getNombres() {
        return memoria.getNombres();
    }

    @Override
    public boolean eliminar(String nombre) {
        return memoria.eliminar(nombre);
    }
}
