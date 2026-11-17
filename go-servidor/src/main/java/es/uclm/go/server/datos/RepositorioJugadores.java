package es.uclm.go.server.datos;

import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;

import java.util.List;
import java.util.Optional;

/**
 * Acceso a los datos de los jugadores registrados y sus partidas. El resto del servidor solo
 * conoce esta interfaz: el servidor usa {@link RepositorioMySQL} y los tests {@link RepositorioMemoria}.
 * Las implementaciones deben admitir llamadas desde varios hilos a la vez: la Sala llama a
 * login() sin su cerrojo, para que comprobar una contraseña no pare al resto del servidor.
 */
public interface RepositorioJugadores {

    /** Resultado de intentar entrar con un nombre y una contraseña. */
    enum ResultadoLogin {
        /** El jugador existía y la contraseña coincide. */
        CORRECTO,
        /** El jugador no existía: se ha registrado con esa contraseña. */
        REGISTRADO,
        /** El jugador existe, pero la contraseña no coincide. */
        CONTRASENA_INCORRECTA
    }

    // Constantes
    /** Partidas mínimas para aparecer en el ranking (el mismo valor que conoce el cliente). */
    int MINIMO_PARTIDAS_RANKING = Protocol.MINIMO_PARTIDAS_RANKING;

    // Metodos
    /**
     * Comprueba la contraseña de un jugador o, si no existe, lo registra.
     *
     * @param nombre     el nombre del jugador (ya validado con Protocol.esNombreValido)
     * @param contrasena la contraseña
     * @return el resultado del intento
     */
    ResultadoLogin login(String nombre, String contrasena);

    /**
     * @param nombre el nombre del jugador
     * @return sus estadísticas, o vacío si no está registrado
     */
    Optional<Estadisticas> getEstadisticas(String nombre);

    /**
     * Guarda una partida terminada y apunta el resultado a los dos jugadores.
     * Si alguno ya no está registrado (lo han eliminado), la partida se guarda igual
     * y a él no se le apunta nada.
     *
     * @param partida la partida, con su resultado y sus movimientos
     */
    void registrarPartida(PartidaTerminada partida);

    /**
     * @param nombre el nombre del jugador
     * @return sus estadísticas y sus fechas, o vacío si no está registrado
     */
    Optional<FichaJugador> getFicha(String nombre);

    /**
     * Las últimas partidas de un jugador, de la más reciente a la más antigua.
     *
     * @param nombre el nombre del jugador
     * @param maximo cuántas partidas como mucho
     * @return sus partidas (vacío si no tiene o no está registrado)
     */
    List<PartidaHistorial> historial(String nombre, int maximo);

    /**
     * @param id el número de la partida (el de su fila en el historial)
     * @return la partida con todos sus movimientos, o vacío si no existe
     */
    Optional<Repeticion> getRepeticion(int id);

    /**
     * @return los jugadores con al menos {@link #MINIMO_PARTIDAS_RANKING} partidas,
     *         del mayor al menor porcentaje de victorias
     */
    List<Estadisticas> ranking();

    /** @return los nombres de todos los jugadores registrados, en orden alfabético */
    List<String> getNombres();

    /**
     * Elimina un jugador registrado.
     *
     * @param nombre el nombre del jugador
     * @return true si existía y se ha eliminado
     */
    boolean eliminar(String nombre);
}
