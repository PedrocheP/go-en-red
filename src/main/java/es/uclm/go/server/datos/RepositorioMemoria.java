package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Repositorio provisional (Pr.4) que guarda los jugadores en memoria: se pierden al cerrar
 * el servidor. Las contraseñas se guardan tal cual; en la Pr.5 se guardarán cifradas en MySQL.
 * Todos los métodos son synchronized para que se puedan llamar desde varios hilos a la vez.
 */
public final class RepositorioMemoria implements RepositorioJugadores {

    // Atributos
    private final Map<String, String> contrasenas = new HashMap<>();
    private final Map<String, Estadisticas> estadisticas = new HashMap<>();

    // Metodos
    @Override
    public synchronized ResultadoLogin login(String nombre, String contrasena) {
        String guardada = contrasenas.get(nombre);
        if (guardada == null) {
            contrasenas.put(nombre, contrasena);
            estadisticas.put(nombre, Estadisticas.nuevas(nombre));
            return ResultadoLogin.REGISTRADO;
        }
        return guardada.equals(contrasena) ? ResultadoLogin.CORRECTO : ResultadoLogin.CONTRASENA_INCORRECTA;
    }

    @Override
    public synchronized Optional<Estadisticas> getEstadisticas(String nombre) {
        return Optional.ofNullable(estadisticas.get(nombre));
    }

    @Override
    public synchronized void registrarResultado(String negras, String blancas, Piedra ganador) {
        if (ganador == null) {
            throw new IllegalArgumentException("El ganador no puede ser null (VACIA = empate).");
        }
        apuntar(negras, ganador == Piedra.NEGRA, ganador == Piedra.VACIA);
        apuntar(blancas, ganador == Piedra.BLANCA, ganador == Piedra.VACIA);
    }

    /** Suma una partida a un jugador, si sigue registrado. */
    private void apuntar(String nombre, boolean gana, boolean empate) {
        Estadisticas actuales = estadisticas.get(nombre);
        if (actuales == null) {
            return;   // lo han eliminado mientras jugaba
        }
        Estadisticas nuevas;
        if (empate) {
            nuevas = actuales.conEmpate();
        } else if (gana) {
            nuevas = actuales.conVictoria();
        } else {
            nuevas = actuales.conDerrota();
        }
        estadisticas.put(nombre, nuevas);
    }

    @Override
    public synchronized List<Estadisticas> ranking() {
        List<Estadisticas> lista = new ArrayList<>();
        for (Estadisticas e : estadisticas.values()) {
            if (e.getPartidas() >= MINIMO_PARTIDAS_RANKING) {
                lista.add(e);
            }
        }
        // Primero el mayor porcentaje; a igualdad, más victorias; y si no, por nombre
        lista.sort(Comparator.comparingDouble(Estadisticas::getPorcentajeVictorias).reversed()
                .thenComparing(Comparator.comparingInt(Estadisticas::getGanadas).reversed())
                .thenComparing(Estadisticas::getNombre, String.CASE_INSENSITIVE_ORDER));
        return lista;
    }

    @Override
    public synchronized List<String> getNombres() {
        List<String> nombres = new ArrayList<>(contrasenas.keySet());
        nombres.sort(String.CASE_INSENSITIVE_ORDER);
        return nombres;
    }

    @Override
    public synchronized boolean eliminar(String nombre) {
        estadisticas.remove(nombre);
        return contrasenas.remove(nombre) != null;
    }
}