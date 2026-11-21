package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Un cliente mínimo para los tests que entra por el WebSocket de la página, como lo hará el
 * navegador, con el {@code WebSocket} del JDK. Igual que {@link ClienteDePrueba}: envía líneas y
 * espera respuestas.
 */
final class ClienteWebDePrueba implements AutoCloseable {

    // Constantes
    /** Tiempo máximo de espera de una respuesta, para que un test roto no se quede colgado. */
    private static final int ESPERA_MAXIMA_MS = 3000;
    /** Código de cierre que se apunta si la conexión se corta sin cerrar el WebSocket. */
    static final int SIN_CIERRE = -1;

    // Atributos
    private final HttpClient http = HttpClient.newHttpClient();
    private final BlockingQueue<String> recibidas = new LinkedBlockingQueue<>();
    private final CompletableFuture<Integer> cierre = new CompletableFuture<>();
    private final CompletableFuture<String> pong = new CompletableFuture<>();
    private final WebSocket ws;

    // Constructores
    /** Se conecta y envía el saludo con la versión actual del protocolo. */
    ClienteWebDePrueba(int puertoWeb) throws Exception {
        this(puertoWeb, true, Map.of());
    }

    /**
     * @param saludar   false para no enviar HELLO al conectarse
     * @param cabeceras cabeceras que añadir al saludo (X-Forwarded-For, Origin...)
     */
    ClienteWebDePrueba(int puertoWeb, boolean saludar, Map<String, String> cabeceras) throws Exception {
        WebSocket.Builder b = http.newWebSocketBuilder();
        cabeceras.forEach(b::header);
        ws = b.buildAsync(URI.create("ws://127.0.0.1:" + puertoWeb + "/ws"), new Oyente())
                .get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
        if (saludar) {
            enviar("HELLO|" + Protocol.VERSION);
        }
    }

    // Metodos
    /** Envía una línea en un mensaje de texto. */
    void enviar(String linea) throws Exception {
        ws.sendText(linea, true).get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
    }

    /** Envía un mensaje de texto en varios fragmentos. */
    void enviarEnTrozos(String... trozos) throws Exception {
        for (int i = 0; i < trozos.length; i++) {
            ws.sendText(trozos[i], i == trozos.length - 1).get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** Envía un ping del WebSocket (no el PING del protocolo) y devuelve lo que trae el pong. */
    String ping(String datos) throws Exception {
        ws.sendPing(ByteBuffer.wrap(datos.getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                .get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
        return pong.get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
    }

    /**
     * Lee mensajes hasta encontrar uno que empiece por el prefijo y lo devuelve.
     *
     * @throws AssertionError si no llega a tiempo
     */
    String esperar(String prefijo) throws InterruptedException {
        long limite = System.nanoTime() + ESPERA_MAXIMA_MS * 1_000_000L;
        while (true) {
            long queda = limite - System.nanoTime();
            String linea = recibidas.poll(Math.max(queda, 0), TimeUnit.NANOSECONDS);
            if (linea == null) {
                throw new AssertionError("No ha llegado ningún mensaje que empiece por " + prefijo);
            }
            if (linea.startsWith(prefijo)) {
                return linea;
            }
        }
    }

    /**
     * Espera a que el servidor cierre la conexión.
     *
     * @return el código del cierre del WebSocket, o {@link #SIN_CIERRE} si la cortó sin más
     * @throws AssertionError si sigue abierta
     */
    int esperarCierre() throws InterruptedException, ExecutionException {
        try {
            return cierre.get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("El servidor no ha cerrado la conexión");
        }
    }

    /** Cierra el WebSocket como un navegador que cierra la pestaña y espera la respuesta del servidor. */
    int cerrarBien() throws Exception {
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "adiós").get(ESPERA_MAXIMA_MS, TimeUnit.MILLISECONDS);
        return esperarCierre();
    }

    /** Corta la conexión de golpe, como si se fuera la red. */
    void cortar() {
        ws.abort();
    }

    @Override
    public void close() {
        ws.abort();
        http.shutdownNow();
    }

    /** Recibe lo que envía el servidor (los mensajes partidos, ya juntos). */
    private final class Oyente implements WebSocket.Listener {

        // Atributos
        private final StringBuilder aMedias = new StringBuilder();

        // Metodos
        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence datos, boolean ultimo) {
            aMedias.append(datos);
            if (ultimo) {
                recibidas.add(aMedias.toString());
                aMedias.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onPong(WebSocket webSocket, ByteBuffer datos) {
            byte[] b = new byte[datos.remaining()];
            datos.get(b);
            pong.complete(new String(b, java.nio.charset.StandardCharsets.UTF_8));
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int codigo, String motivo) {
            cierre.complete(codigo);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            cierre.complete(SIN_CIERRE);
        }
    }
}
