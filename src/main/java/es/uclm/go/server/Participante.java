package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;

/**
 * Alguien que participa en una partida (jugador o espectador). En el servidor real es un
 * ClientHandler; en los tests, un participante falso que guarda los mensajes en una lista.
 */
public interface Participante {

    // Metodos
    /**
     * Envía un mensaje a este participante.
     *
     * @param mensaje el mensaje
     */
    void enviar(Mensaje mensaje);

    // Getters
    /** @return el nombre con el que ha entrado */
    String getNombre();

    /** @return desde dónde se conecta (la IP), para el registro del servidor */
    String getDireccion();
}
