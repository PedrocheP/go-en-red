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

/**
 * Repositorio para los tests que simula que MySQL se cae: mientras funciona, hace lo mismo
 * que RepositorioMemoria; después de romper(), todos sus métodos lanzan ErrorBaseDatos.
 */
final class RepositorioQueFalla implements RepositorioJugadores {

    // Atributos
    private final RepositorioMemoria memoria = new RepositorioMemoria();
    private boolean roto;

    // Metodos
    /** A partir de ahora, todos los métodos fallan. */
    void romper() {
        roto = true;
    }

    private void comprobar() {
        if (roto) {
            throw new ErrorBaseDatos("Prueba: MySQL no responde.", new SQLException("Communications link failure"));
        }
    }

    @Override
    public ResultadoLogin login(String nombre, String contrasena) {
        comprobar();
        return memoria.login(nombre, contrasena);
    }

    @Override
    public Optional<Estadisticas> getEstadisticas(String nombre) {
        comprobar();
        return memoria.getEstadisticas(nombre);
    }

    @Override
    public void registrarPartida(PartidaTerminada partida) {
        comprobar();
        memoria.registrarPartida(partida);
    }

    @Override
    public Optional<FichaJugador> getFicha(String nombre) {
        comprobar();
        return memoria.getFicha(nombre);
    }

    @Override
    public List<PartidaHistorial> historial(String nombre, int maximo) {
        comprobar();
        return memoria.historial(nombre, maximo);
    }

    @Override
    public Optional<Repeticion> getRepeticion(int id) {
        comprobar();
        return memoria.getRepeticion(id);
    }

    @Override
    public List<Estadisticas> ranking() {
        comprobar();
        return memoria.ranking();
    }

    @Override
    public List<String> getNombres() {
        comprobar();
        return memoria.getNombres();
    }

    @Override
    public boolean eliminar(String nombre) {
        comprobar();
        return memoria.eliminar(nombre);
    }
}
