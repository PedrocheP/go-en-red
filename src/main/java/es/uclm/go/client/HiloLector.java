package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;

import java.io.BufferedReader;
import java.io.IOException;

/**
 * El hilo de lectura del cliente: espera las líneas que envía el servidor, las convierte
 * en Mensaje y se las pasa al oyente. Termina cuando se cierra la conexión.
 */
final class HiloLector extends Thread {

    // Atributos
    private final Conexion conexion;
    private final BufferedReader entrada;
    private final ConexionListener oyente;

    // Constructores
    HiloLector(Conexion conexion, BufferedReader entrada, ConexionListener oyente) {
        super("Lector del servidor");
        setDaemon(true);   // no impide que el programa termine al cerrar la ventana
        this.conexion = conexion;
        this.entrada = entrada;
        this.oyente = oyente;
    }

    // Metodos
    @Override
    public void run() {
        try {
            String linea;
            while ((linea = entrada.readLine()) != null) {
                try {
                    oyente.mensajeRecibido(Mensaje.parsear(linea));
                } catch (IllegalArgumentException e) {
                    // Una línea que no entendemos (no debería pasar): la saltamos y seguimos leyendo
                    System.err.println("Mensaje del servidor no válido: " + linea);
                }
            }
        } catch (IOException e) {
            // La conexión se ha cortado de golpe, o el servidor lleva demasiado tiempo callado
        }
        conexion.terminar();   // para el latido: ya no tiene sentido seguir enviando PING
        if (!conexion.isCerradaPorNosotros()) {
            oyente.conexionPerdida();
        }
    }
}
