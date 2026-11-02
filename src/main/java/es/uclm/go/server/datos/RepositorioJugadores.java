package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Protocol;

import java.util.List;
import java.util.Optional;

/**
 * Acceso a los datos de los jugadores registrados. El resto del servidor solo conoce
 * esta interfaz: en la Pr.4 se usa {@link RepositorioMemoria} y en la Pr.5 se cambiará
 * por una versión con MySQL sin tocar nada más.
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
     * Apunta el resultado de una partida terminada a los dos jugadores.
     * Si alguno ya no está registrado (lo han eliminado), se ignora.
     *
     * @param negras  el nombre de quien jugó con negras
     * @param blancas el nombre de quien jugó con blancas
     * @param ganador NEGRA, BLANCA o VACIA si es empate
     */
    void registrarResultado(String negras, String blancas, Piedra ganador);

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