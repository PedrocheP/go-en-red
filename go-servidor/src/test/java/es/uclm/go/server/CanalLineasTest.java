package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas del contrato entre {@link CanalLineas} y {@link ClientHandler}: los métodos por defecto
 * y, con un canal falso, que lo que el canal pide enviar por su cuenta (como el pong o el cierre
 * de un WebSocket) lo envía el hilo escritor, en su turno, y antes de cerrar la conexión.
 */
class CanalLineasTest {

    // Constantes
    /** Lo que "envía el cliente" para que el canal falso pida un pong y siga leyendo. */
    private static final String PING_DEL_CANAL = "#PING";
    /** Lo que "envía el cliente" para que el canal falso pida un cierre y termine. */
    private static final String CIERRE_DEL_CANAL = "#CIERRE";

    // Atributos
    private final Sala sala = new Sala(new RepositorioMemoria());

    /**
     * Canal en memoria. Lo que se mete en {@code recibidas} es lo que llega del cliente; lo que
     * escribe el ClientHandler (y los encargos, entre «») queda en {@code enviadas}.
     */
    private static final class CanalFalso implements CanalLineas {
        private final BlockingQueue<String> recibidas = new LinkedBlockingQueue<>();
        private final BlockingQueue<String> enviadas = new LinkedBlockingQueue<>();
        private final Queue<String> encargos = new ConcurrentLinkedQueue<>();
        private final AtomicInteger pendientes = new AtomicInteger();
        private final CountDownLatch bloqueoEscritura;
        private final long retrasoEncargosMs;
        private volatile Runnable aviso;
        private volatile boolean cerrado;

        CanalFalso(long retrasoEncargosMs, CountDownLatch bloqueoEscritura) {
            this.retrasoEncargosMs = retrasoEncargosMs;
            this.bloqueoEscritura = bloqueoEscritura;
        }

        CanalFalso() {
            this(0, new CountDownLatch(0));
        }

        private void encargar(String que) {
            pendientes.incrementAndGet();
            encargos.add(que);
            aviso.run();
        }

        @Override
        public String leerLinea() throws IOException {
            while (!cerrado) {
                String linea;
                try {
                    linea = recibidas.poll(20, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                if (PING_DEL_CANAL.equals(linea)) {
                    encargar("pong");
                } else if (CIERRE_DEL_CANAL.equals(linea)) {
                    encargar("cierre");
                    return null;
                } else if (linea != null) {
                    return linea;
                }
            }
            throw new IOException("Canal cerrado");
        }

        @Override
        public void escribirLinea(String linea) throws IOException {
            esperar(bloqueoEscritura);
            enviadas.add(linea);
        }

        @Override
        public void vaciar() throws IOException {
            if (cerrado) {
                throw new IOException("Canal cerrado");
            }
        }

        @Override
        public void cerrar() {
            cerrado = true;
        }

        @Override
        public void setAvisoAlEscritor(Runnable aviso) {
            this.aviso = aviso;
        }

        @Override
        public void atenderEncargos() throws IOException {
            try {
                Thread.sleep(retrasoEncargosMs);   // como si la red fuera lenta
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            esperar(bloqueoEscritura);
            String que;
            while ((que = encargos.poll()) != null) {
                enviadas.add("«" + que + "»");
                pendientes.decrementAndGet();
            }
        }

        @Override
        public boolean quedanEncargos() {
            return pendientes.get() > 0;
        }

        @Override
        public String getDireccion() {
            return "10.0.0.1";
        }

        @Override
        public String getOrigen() {
            return "falso";
        }

        private static void esperar(CountDownLatch bloqueo) throws IOException {
            try {
                bloqueo.await();
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }

        /** Las siguientes {@code cuantas} líneas enviadas, esperando como mucho 2 s a cada una. */
        List<String> siguientes(int cuantas) throws InterruptedException {
            List<String> lineas = new ArrayList<>();
            for (int i = 0; i < cuantas; i++) {
                String linea = enviadas.poll(2, TimeUnit.SECONDS);
                if (linea == null) {
                    break;
                }
                lineas.add(linea);
            }
            return lineas;
        }
    }

    /** Espera, como mucho dos segundos, a que se cumpla una condición. */
    private static boolean esperarA(BooleanSupplier condicion) throws InterruptedException {
        long limite = System.nanoTime() + 2_000_000_000L;
        while (System.nanoTime() < limite) {
            if (condicion.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return condicion.getAsBoolean();
    }

    @Test
    void porDefectoUnCanalNoTieneNadaPropioQueEnviar() {
        CanalLineas minimo = new CanalLineas() {
            @Override
            public String leerLinea() {
                return null;
            }

            @Override
            public void escribirLinea(String linea) {
                // no hace falta
            }

            @Override
            public void vaciar() {
                // no hace falta
            }

            @Override
            public void cerrar() {
                // no hace falta
            }

            @Override
            public String getDireccion() {
                return "127.0.0.1";
            }

            @Override
            public String getOrigen() {
                return "mínimo";
            }
        };

        minimo.setAvisoAlEscritor(() -> {
            throw new AssertionError("No debería guardarse ni llamarse");
        });

        assertDoesNotThrow(minimo::atenderEncargos);
        assertFalse(minimo.quedanEncargos());
    }

    @Test
    void elClientHandlerUsaLaDireccionDelCanalYHablaPorEl() throws Exception {
        CanalFalso canal = new CanalFalso();
        ClientHandler cliente = new ClientHandler(canal, sala);
        cliente.iniciar();

        canal.recibidas.add("HELLO|" + Protocol.VERSION);
        canal.recibidas.add("PING");

        List<String> lineas = canal.siguientes(2);
        assertEquals(2, lineas.size(), lineas.toString());
        assertTrue(lineas.get(0).startsWith("HELLO|" + Protocol.VERSION), lineas.get(0));
        assertEquals("PONG", lineas.get(1));
        assertEquals("10.0.0.1", cliente.getDireccion());
        cliente.cerrar();
    }

    @Test
    void loQueElCanalPideEnviarLoEnviaElEscritorEnSuTurno() throws Exception {
        CanalFalso canal = new CanalFalso();
        ClientHandler cliente = new ClientHandler(canal, sala);
        cliente.iniciar();

        canal.recibidas.add("HELLO|" + Protocol.VERSION);
        canal.recibidas.add(PING_DEL_CANAL);
        canal.recibidas.add("PING");

        List<String> lineas = canal.siguientes(3);
        assertEquals(3, lineas.size(), lineas.toString());
        assertTrue(lineas.get(0).startsWith("HELLO|"), lineas.get(0));
        assertEquals("«pong»", lineas.get(1));   // en el orden en que se pidió, entre los mensajes
        assertEquals("PONG", lineas.get(2));
        assertTrue(cliente.estaVivo());
        cliente.cerrar();
    }

    @Test
    void alTerminarConAlgoPendienteSeEsperaAQueElEscritorLoEnvieAntesDeCerrar() throws Exception {
        CanalFalso canal = new CanalFalso(200, new CountDownLatch(0));   // el encargo tarda en salir
        ClientHandler cliente = new ClientHandler(canal, sala);
        cliente.iniciar();

        canal.recibidas.add(CIERRE_DEL_CANAL);

        assertTrue(esperarA(() -> !cliente.estaVivo()), "El lector no ha terminado");
        assertTrue(canal.cerrado);
        assertEquals(List.of("«cierre»"), canal.siguientes(1));   // salió antes del cierre
        assertFalse(canal.quedanEncargos());
    }

    @Test
    void siLaColaEstaLlenaElAvisoDelCanalDesconectaAlCliente() throws Exception {
        CountDownLatch redAtascada = new CountDownLatch(1);
        CanalFalso canal = new CanalFalso(0, redAtascada);
        ClientHandler cliente = new ClientHandler(canal, sala, 2);
        cliente.iniciar();
        try {
            for (int i = 0; i < 10 && !cliente.isExpulsadoPorLento(); i++) {
                canal.aviso.run();   // el escritor se queda atascado con el primero
            }

            assertTrue(cliente.isExpulsadoPorLento());
            assertTrue(canal.cerrado);
            assertTrue(esperarA(() -> !cliente.estaVivo()));
        } finally {
            redAtascada.countDown();
        }
    }

    @Test
    void unAvisoTrasCerrarNoHaceNada() throws Exception {
        CanalFalso canal = new CanalFalso();
        ClientHandler cliente = new ClientHandler(canal, sala);
        cliente.iniciar();

        cliente.cerrar();
        canal.aviso.run();

        assertTrue(esperarA(() -> !cliente.estaVivo()));
        assertFalse(cliente.isExpulsadoPorLento());
        assertTrue(canal.enviadas.isEmpty());
    }
}
