package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;

/**
 * Hilo que envía PING al servidor cada cierto tiempo mientras la conexión sigue abierta.
 * <p>
 * Sin él, si se cae la red sin avisar, el servidor no se enteraría nunca y el jugador
 * seguiría "conectado". Con él, el servidor recibe algo cada pocos segundos y responde
 * PONG, así que los dos lados pueden detectar el silencio.
 */
final class HiloLatido extends Thread {

    // Atributos
    private final Conexion conexion;
    private final int intervaloMs;

    // Constructores
    HiloLatido(Conexion conexion, int intervaloMs) {
        super("Latido (PING)");
        setDaemon(true);   // no impide que el programa termine al cerrar la ventana
        this.conexion = conexion;
        this.intervaloMs = intervaloMs;
    }

    // Metodos
    @Override
    public void run() {
        try {
            while (!conexion.isTerminada()) {
                Thread.sleep(intervaloMs);
                if (!conexion.isTerminada()) {
                    conexion.enviar(new Mensaje(Comando.PING));
                }
            }
        } catch (InterruptedException e) {
            // Nos han despertado para terminar (la conexión se ha cerrado): salimos
        }
    }
}
