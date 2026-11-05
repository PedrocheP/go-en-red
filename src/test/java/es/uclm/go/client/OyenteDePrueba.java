package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Oyente para los tests: guarda en una cola lo que llega desde el HiloLector, para que
 * el test pueda esperar a que llegue algo concreto.
 */
final class OyenteDePrueba implements ConexionListener {

    // Constantes
    private static final int ESPERA_MAXIMA_MS = 3000;

    // Atributos
    private final BlockingQueue<String> recibidos = new LinkedBlockingQueue<>();
    private final CountDownLatch perdida = new CountDownLatch(1);

    // Metodos
    @Override
    public void mensajeRecibido(Mensaje mensaje) {
        recibidos.add(mensaje.toLinea());
    }

    @Override
    public void conexionPerdida() {
        perdida.countDown();
    }

    /**
     * Espera hasta que llegue una línea que empiece por el prefijo y la devuelve.
     *
     * @throws AssertionError si no llega a tiempo
     */
    String esperar(String prefijo) throws InterruptedException {
        long limite = System.currentTimeMillis() + ESPERA_MAXIMA_MS;
        while (System.currentTimeMillis() < limite) {
            String linea = recibidos.poll(limite - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
            if (linea != null && linea.startsWith(prefijo)) {
                return linea;
            }
        }
        throw new AssertionError("No ha llegado ninguna línea que empiece por " + prefijo);
    }

    /**
     * @param esperaMs cuánto esperar como mucho
     * @return true si se ha avisado de que la conexión se ha perdido
     */
    boolean conexionPerdidaAvisada(int esperaMs) throws InterruptedException {
        return perdida.await(esperaMs, TimeUnit.MILLISECONDS);
    }
}
