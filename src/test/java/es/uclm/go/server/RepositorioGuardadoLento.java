package es.uclm.go.server;

import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.ErrorBaseDatos;
import es.uclm.go.server.datos.Estadisticas;
import es.uclm.go.server.datos.FichaJugador;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.server.datos.RepositorioMemoria;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Repositorio para los tests del guardado de partidas. Puede hacer dos cosas con
 * registrarPartida(): dejarlo esperando hasta que se llame a soltar() (una base de datos
 * lenta) y hacer que falle las primeras veces (una base de datos que se recupera).
 * Todo lo demás hace lo mismo que RepositorioMemoria.
 */
final class RepositorioGuardadoLento implements RepositorioJugadores {

    // Constantes
    private static final long ESPERA_MAXIMA_S = 5;

    // Atributos
    private final RepositorioMemoria memoria = new RepositorioMemoria();
    private final CountDownLatch empezado = new CountDownLatch(1);
    private final CountDownLatch soltado;
    private final AtomicInteger fallosPendientes;
    private final AtomicInteger intentos = new AtomicInteger();

    // Constructores
    /**
     * @param frenar true si registrarPartida() debe esperar a soltar()
     * @param fallos cuántas veces falla registrarPartida() antes de empezar a funcionar
     */
    RepositorioGuardadoLento(boolean frenar, int fallos) {
        this.soltado = new CountDownLatch(frenar ? 1 : 0);
        this.fallosPendientes = new AtomicInteger(fallos);
    }

    // Metodos
    /** Espera (como mucho 5 s) a que alguien haya empezado a guardar una partida. */
    void esperarAQueEmpiece() throws InterruptedException {
        if (!empezado.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Nadie ha empezado a guardar.");
        }
    }

    /** Deja terminar a los guardados que estaban esperando (y a los siguientes). */
    void soltar() {
        soltado.countDown();
    }

    @Override
    public void registrarPartida(PartidaTerminada partida) {
        intentos.incrementAndGet();
        empezado.countDown();
        try {
            if (!soltado.await(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Nadie ha soltado el guardado lento.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (fallosPendientes.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new ErrorBaseDatos("Prueba: MySQL no responde.", new SQLException("Communications link failure"));
        }
        memoria.registrarPartida(partida);
    }

    @Override
    public ResultadoLogin login(String nombre, String contrasena) {
        return memoria.login(nombre, contrasena);
    }

    @Override
    public Optional<Estadisticas> getEstadisticas(String nombre) {
        return memoria.getEstadisticas(nombre);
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

    // Getters
    /** @return las partidas que se han llegado a guardar */
    List<PartidaTerminada> getPartidas() {
        return memoria.getPartidas();
    }

    /** @return cuántas veces se ha llamado a registrarPartida() */
    int getIntentos() {
        return intentos.get();
    }
}
