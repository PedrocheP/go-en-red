package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;

import java.util.ArrayList;
import java.util.List;

/** Participante para los tests: no usa la red, guarda en una lista lo que recibe. */
final class ParticipanteFalso implements Participante {

    // Atributos
    private final String nombre;
    private final List<String> recibidos = new ArrayList<>();

    // Constructores
    ParticipanteFalso(String nombre) {
        this.nombre = nombre;
    }

    // Metodos
    @Override
    public void enviar(Mensaje mensaje) {
        recibidos.add(mensaje.toLinea());
    }

    /** Olvida los mensajes recibidos hasta ahora. */
    void limpiar() {
        recibidos.clear();
    }

    // Getters
    @Override
    public String getNombre() {
        return nombre;
    }

    @Override
    public String getDireccion() {
        return "prueba";
    }

    /** @return las líneas recibidas, en orden */
    List<String> getRecibidos() {
        return recibidos;
    }

    /** @return la última línea recibida, o "" si no ha recibido nada */
    String getUltimo() {
        return recibidos.isEmpty() ? "" : recibidos.get(recibidos.size() - 1);
    }
}