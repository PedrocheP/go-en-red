package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Repositorio que guarda los jugadores y las partidas en memoria: se pierden al cerrar
 * el servidor. Se usó en la Pr.4 y ahora sirve para los tests, que así no necesitan MySQL.
 * Las contraseñas se guardan tal cual (RepositorioMySQL las guarda cifradas).
 * Las partidas se numeran desde 1 en el orden en que se guardan, como el AUTO_INCREMENT,
 * y el Elo se calcula igual que en RepositorioMySQL.
 * Todos los métodos son synchronized para que se puedan llamar desde varios hilos a la vez.
 */
public final class RepositorioMemoria implements RepositorioJugadores {

    // Atributos
    private final Map<String, String> contrasenas = new HashMap<>();
    private final Map<String, Estadisticas> estadisticas = new HashMap<>();
    private final Map<String, LocalDateTime> fechasRegistro = new HashMap<>();
    private final Map<String, LocalDateTime> ultimosAccesos = new HashMap<>();
    private final List<PartidaGuardada> partidas = new ArrayList<>();

    // Metodos
    @Override
    public synchronized ResultadoLogin login(String nombre, String contrasena) {
        String guardada = contrasenas.get(nombre);
        if (guardada == null) {
            contrasenas.put(nombre, contrasena);
            estadisticas.put(nombre, Estadisticas.nuevas(nombre));
            fechasRegistro.put(nombre, LocalDateTime.now());
            ultimosAccesos.put(nombre, LocalDateTime.now());
            return ResultadoLogin.REGISTRADO;
        }
        if (!guardada.equals(contrasena)) {
            return ResultadoLogin.CONTRASENA_INCORRECTA;
        }
        ultimosAccesos.put(nombre, LocalDateTime.now());
        return ResultadoLogin.CORRECTO;
    }

    @Override
    public synchronized Optional<Estadisticas> getEstadisticas(String nombre) {
        return Optional.ofNullable(estadisticas.get(nombre));
    }

    @Override
    public synchronized void registrarPartida(PartidaTerminada partida) {
        Piedra ganador = partida.getGanador();
        // Como la FK con ON DELETE SET NULL: quien ya no está registrado se guarda como ""
        String negras = contrasenas.containsKey(partida.getNegras()) ? partida.getNegras() : "";
        String blancas = contrasenas.containsKey(partida.getBlancas()) ? partida.getBlancas() : "";
        // El Elo solo cambia si los dos siguen registrados (null = no se calcula)
        Integer eloNegras = null;
        Integer eloBlancas = null;
        if (!negras.isEmpty() && !blancas.isEmpty()) {
            int antesNegras = estadisticas.get(negras).getElo();
            int antesBlancas = estadisticas.get(blancas).getElo();
            eloNegras = Elo.nuevo(antesNegras, antesBlancas, Elo.puntuacion(ganador, Piedra.NEGRA));
            eloBlancas = Elo.nuevo(antesBlancas, antesNegras, Elo.puntuacion(ganador, Piedra.BLANCA));
        }
        partidas.add(new PartidaGuardada(partida, negras, blancas,
                cambio(eloNegras, negras), eloNegras, cambio(eloBlancas, blancas), eloBlancas));
        apuntar(partida.getNegras(), ganador == Piedra.NEGRA, ganador == Piedra.VACIA, eloNegras);
        apuntar(partida.getBlancas(), ganador == Piedra.BLANCA, ganador == Piedra.VACIA, eloBlancas);
    }

    /** Cuánto cambia el Elo del jugador si pasa a valer nuevoElo; null si no se calcula. */
    private Integer cambio(Integer nuevoElo, String nombre) {
        return nuevoElo == null ? null : nuevoElo - estadisticas.get(nombre).getElo();
    }

    /** Suma una partida a un jugador, si sigue registrado, y le pone el Elo nuevo (si lo hay). */
    private void apuntar(String nombre, boolean gana, boolean empate, Integer nuevoElo) {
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
        if (nuevoElo != null) {
            nuevas = new Estadisticas(nombre, nuevas.getGanadas(), nuevas.getPerdidas(), nuevas.getEmpatadas(), nuevoElo);
        }
        estadisticas.put(nombre, nuevas);
    }

    @Override
    public synchronized Optional<FichaJugador> getFicha(String nombre) {
        Estadisticas e = estadisticas.get(nombre);
        if (e == null) {
            return Optional.empty();
        }
        return Optional.of(new FichaJugador(e, fechasRegistro.get(nombre), ultimosAccesos.get(nombre)));
    }

    @Override
    public synchronized List<PartidaHistorial> historial(String nombre, int maximo) {
        List<PartidaHistorial> lista = new ArrayList<>();
        for (int i = partidas.size() - 1; i >= 0 && lista.size() < maximo; i--) {
            PartidaGuardada g = partidas.get(i);
            boolean conNegras = g.getNegras().equals(nombre);
            if (!conNegras && !g.getBlancas().equals(nombre)) {
                continue;
            }
            PartidaTerminada p = g.getPartida();
            lista.add(new PartidaHistorial(i + 1, p.getFin(), p.getTamano(),
                    conNegras ? Piedra.NEGRA : Piedra.BLANCA, conNegras ? g.getBlancas() : g.getNegras(),
                    p.getGanador(), p.getMotivo(), p.getPuntos().orElse(null), p.getMovimientos().size(),
                    conNegras ? g.getEloNegras() : g.getEloBlancas(),
                    conNegras ? g.getCambioNegras() : g.getCambioBlancas()));
        }
        return lista;
    }

    @Override
    public synchronized Optional<Repeticion> getRepeticion(int id) {
        if (id < 1 || id > partidas.size()) {
            return Optional.empty();
        }
        PartidaGuardada g = partidas.get(id - 1);
        PartidaTerminada p = g.getPartida();
        return Optional.of(new Repeticion(id, p.getFin(), p.getTamano(), p.getKomi(), g.getNegras(),
                g.getBlancas(), p.getGanador(), p.getMotivo(), p.getPuntos().orElse(null), p.getMovimientos()));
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
        if (contrasenas.remove(nombre) == null) {
            return false;
        }
        estadisticas.remove(nombre);
        fechasRegistro.remove(nombre);
        ultimosAccesos.remove(nombre);
        // Como ON DELETE SET NULL: sus partidas se conservan, pero ya sin su nombre
        for (int i = 0; i < partidas.size(); i++) {
            partidas.set(i, partidas.get(i).sinJugador(nombre));
        }
        return true;
    }

    // Getters
    /** @return las partidas guardadas, en orden (una copia; la usan los tests) */
    public synchronized List<PartidaTerminada> getPartidas() {
        List<PartidaTerminada> lista = new ArrayList<>();
        for (PartidaGuardada g : partidas) {
            lista.add(g.getPartida());
        }
        return lista;
    }

    // Clases auxiliares
    /**
     * Una partida guardada, quién de sus jugadores sigue registrado y cómo cambió su Elo: como en
     * la tabla partida, el nombre de un jugador eliminado se queda vacío ("") y el Elo que no se
     * calculó es null.
     */
    private static final class PartidaGuardada {

        // Atributos
        private final PartidaTerminada partida;
        private final String negras;
        private final String blancas;
        private final Integer cambioNegras;
        private final Integer eloNegras;
        private final Integer cambioBlancas;
        private final Integer eloBlancas;

        // Constructores
        private PartidaGuardada(PartidaTerminada partida, String negras, String blancas, Integer cambioNegras,
                                Integer eloNegras, Integer cambioBlancas, Integer eloBlancas) {
            this.partida = partida;
            this.negras = negras;
            this.blancas = blancas;
            this.cambioNegras = cambioNegras;
            this.eloNegras = eloNegras;
            this.cambioBlancas = cambioBlancas;
            this.eloBlancas = eloBlancas;
        }

        // Metodos
        /** @return una copia en la que el jugador indicado (si jugó) ya no aparece */
        private PartidaGuardada sinJugador(String nombre) {
            return new PartidaGuardada(partida, negras.equals(nombre) ? "" : negras,
                    blancas.equals(nombre) ? "" : blancas, cambioNegras, eloNegras, cambioBlancas, eloBlancas);
        }

        // Getters
        private PartidaTerminada getPartida() {
            return partida;
        }

        private String getNegras() {
            return negras;
        }

        private String getBlancas() {
            return blancas;
        }

        private Integer getEloNegras() {
            return eloNegras;
        }

        private Integer getEloBlancas() {
            return eloBlancas;
        }

        private Integer getCambioNegras() {
            return cambioNegras;
        }

        private Integer getCambioBlancas() {
            return cambioBlancas;
        }
    }
}