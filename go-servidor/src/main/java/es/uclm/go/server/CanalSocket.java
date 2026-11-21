package es.uclm.go.server;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Canal de líneas sobre un socket TCP (en claro o cifrado con TLS): el del programa de
 * escritorio. Cada mensaje es una línea de texto en UTF-8 terminada en "\n"; al leer se admite
 * también "\r\n" y se corta la conexión si una línea pasa de la longitud máxima.
 */
final class CanalSocket implements CanalLineas {

    // Atributos
    private final Socket socket;
    private final LectorLineas entrada;
    private final BufferedWriter salida;
    private final String direccion;

    // Constructores
    /**
     * Prepara la lectura y la escritura del socket, en UTF-8.
     *
     * @param socket         la conexión con el cliente
     * @param entrada        lo que envía el cliente (el servidor, para distinguir una conexión
     *                       cifrada, puede haber leído ya su primer byte y devolverlo delante)
     * @param longitudMaxima caracteres que puede tener como mucho una línea recibida
     * @throws IOException si no se pueden abrir los canales del socket
     */
    CanalSocket(Socket socket, InputStream entrada, int longitudMaxima) throws IOException {
        this.socket = socket;
        this.direccion = socket.getInetAddress().getHostAddress();
        this.entrada = new LectorLineas(new InputStreamReader(entrada, StandardCharsets.UTF_8), longitudMaxima);
        this.salida = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    // Metodos
    @Override
    public String leerLinea() throws IOException {
        return entrada.leerLinea();
    }

    @Override
    public void escribirLinea(String linea) throws IOException {
        salida.write(linea);
        salida.write('\n');   // siempre "\n", también en Windows
    }

    @Override
    public void vaciar() throws IOException {
        salida.flush();
    }

    @Override
    public void cerrar() {
        try {
            socket.close();
        } catch (IOException e) {
            // ya estaba cerrado: no hay nada más que hacer
        }
    }

    // Getters
    @Override
    public String getDireccion() {
        return direccion;
    }

    @Override
    public String getOrigen() {
        return String.valueOf(socket.getRemoteSocketAddress());
    }
}
