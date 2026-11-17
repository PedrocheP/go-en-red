package es.uclm.go.client;

import java.io.IOException;

/**
 * El certificado del servidor no es el que recordábamos: o se ha regenerado (se borró su
 * almacén) o alguien se ha puesto en medio. No se conecta hasta que el usuario decida.
 */
public final class HuellaCambiadaException extends IOException {

    // Atributos
    private final String servidor;
    private final String anterior;
    private final String nueva;

    // Constructores
    /**
     * @param servidor "dirección:puerto" del servidor
     * @param anterior la huella que recordábamos
     * @param nueva    la huella que presenta ahora
     */
    public HuellaCambiadaException(String servidor, String anterior, String nueva) {
        super("El certificado de " + servidor + " ha cambiado.");
        this.servidor = servidor;
        this.anterior = anterior;
        this.nueva = nueva;
    }

    // Getters
    public String getServidor() {
        return servidor;
    }

    public String getAnterior() {
        return anterior;
    }

    public String getNueva() {
        return nueva;
    }
}
