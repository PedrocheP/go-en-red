package es.uclm.go.server;

import es.uclm.go.common.ia.IAAleatoria;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Prueba de carga del servidor: muchos clientes sin ventana, por parejas, juegan partidas
 * rápidas entre sí (jugadas al azar) por sockets de verdad. Mide cuánto tarda el servidor en
 * devolver cada jugada (desde que se envía MOVE hasta que llega su MOVED) y cuántas partidas
 * termina por minuto.
 * <p>
 * No es un test de JUnit (tarda y depende de la máquina): se ejecuta a mano.
 * <pre>
 *   java -cp go-servidor/target/classes:go-servidor/target/test-classes:... es.uclm.go.server.PruebaDeCarga \
 *        [clientes] [segundos] [host] [puerto]
 * </pre>
 * Sin host, arranca un servidor propio con los datos en memoria (sin MySQL).
 */
public final class PruebaDeCarga {

    // Constantes
    /** Jugadas de cada partida antes de abandonar (si no ha acabado antes). */
    private static final int JUGADAS_POR_PARTIDA = 60;

    // Atributos
    private static final ConcurrentLinkedQueue<Long> LATENCIAS_NS = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger PARTIDAS = new AtomicInteger();
    private static final AtomicInteger ERRORES = new AtomicInteger();

    // Constructores
    private PruebaDeCarga() {
    }

    // Metodos
    public static void main(String[] args) throws Exception {
        int clientes = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        int segundos = args.length > 1 ? Integer.parseInt(args[1]) : 30;
        String host = args.length > 2 ? args[2] : null;
        int puerto = args.length > 3 ? Integer.parseInt(args[3]) : Protocol.PUERTO_POR_DEFECTO;
        clientes += clientes % 2;   // por parejas

        GoServer propio = null;
        if (host == null) {
            propio = new GoServer(0, new RepositorioMemoria());
            propio.setMaximoConexiones(clientes + 10);
            propio.iniciar();
            host = "localhost";
            puerto = propio.getPuerto();
        }
        System.out.printf("Prueba de carga: %d clientes, %d s, contra %s:%d%n", clientes, segundos, host, puerto);
        long fin = System.currentTimeMillis() + segundos * 1000L;
        CountDownLatch listos = new CountDownLatch(clientes);
        List<Thread> hilos = new ArrayList<>();
        for (int i = 0; i < clientes; i += 2) {
            String a = "carga" + i;
            String b = "carga" + (i + 1);
            String h = host;
            int p = puerto;
            hilos.add(Thread.ofVirtual().start(() -> jugar(h, p, a, b, true, fin, listos)));
            hilos.add(Thread.ofVirtual().start(() -> jugar(h, p, b, a, false, fin, listos)));
        }
        long inicio = System.currentTimeMillis();
        for (Thread t : hilos) {
            t.join();
        }
        double minutos = (System.currentTimeMillis() - inicio) / 60_000.0;
        System.out.printf("Duración real: %.1f s%n", minutos * 60);
        informe(clientes, minutos);
        if (propio != null) {
            propio.detener();
        }
    }

    /**
     * Un cliente: entra, reta a su pareja (o espera su reto) y juega partidas hasta la hora de
     * acabar, pidiendo la revancha al terminar cada una.
     */
    private static void jugar(String host, int puerto, String yo, String pareja, boolean reta, long fin,
                              CountDownLatch listos) {
        Random azar = new Random(yo.hashCode());
        IAAleatoria ia = new IAAleatoria(azar);
        try (Socket s = new Socket(host, puerto)) {
            s.setSoTimeout(30_000);
            s.setTcpNoDelay(true);
            BufferedReader entrada = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            PrintWriter salida = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
            enviar(salida, "HELLO|" + Protocol.VERSION);
            enviar(salida, "LOGIN|" + yo + "|clave");
            esperar(entrada, "LOGIN_OK");
            listos.countDown();
            listos.await();   // que estén todos dentro antes de retar
            if (reta) {
                enviar(salida, "CHALLENGE|" + pareja + "|9|7.5|NEGRA");
            }
            GameState estado = null;
            Piedra miColor = Piedra.VACIA;
            long enviadaNs = 0;
            boolean parar = false;
            String linea;
            while ((linea = entrada.readLine()) != null) {
                Mensaje m = Mensaje.parsear(linea);
                switch (m.getComando()) {
                    case CHALLENGE -> enviar(salida, "CHALLENGE_ACCEPT|" + m.getCampo(0));
                    case REMATCH -> enviar(salida, "REMATCH");
                    case START -> {
                        estado = new GameState(m.getEntero(1), m.getDecimal(2));
                        miColor = Piedra.valueOf(m.getCampo(5));
                        enviadaNs = 0;   // partida nueva: no espera ninguna respuesta
                    }
                    case MOVED, PASSED -> {
                        Piedra color = Piedra.valueOf(m.getCampo(0));
                        if (color == miColor && enviadaNs > 0) {
                            LATENCIAS_NS.add(System.nanoTime() - enviadaNs);
                            enviadaNs = 0;
                        }
                        if (estado != null) {
                            if (m.getComando() == Protocol.Comando.MOVED) {
                                GoRules.jugar(estado, color, new Point(m.getEntero(1), m.getEntero(2)));
                            } else {
                                GoRules.pasar(estado, color);
                            }
                        }
                    }
                    case SCORING -> enviar(salida, "ACCEPT");
                    case GAME_OVER -> {
                        estado = null;
                        enviadaNs = 0;
                        if (reta) {
                            PARTIDAS.incrementAndGet();
                        }
                        if (System.currentTimeMillis() > fin) {
                            parar = true;
                        } else if (reta) {
                            enviar(salida, "REMATCH");
                        }
                    }
                    case ERROR -> ERRORES.incrementAndGet();
                    default -> { }
                }
                if (parar) {
                    break;
                }
                // Si me toca, juego (o abandono si la partida ya es larga o se acabó el tiempo)
                if (estado != null && estado.getFase() == GameState.Fase.JUGANDO && estado.getTurno() == miColor
                        && enviadaNs == 0) {
                    if (estado.getNumeroJugada() >= JUGADAS_POR_PARTIDA || System.currentTimeMillis() > fin) {
                        enviar(salida, "RESIGN");
                        enviadaNs = -1;   // ya no espera MOVED
                    } else {
                        Optional<Point> jugada = ia.decidir(estado, 0);
                        enviadaNs = System.nanoTime();
                        enviar(salida, jugada.map(p -> "MOVE|" + p.getX() + "|" + p.getY()).orElse("PASS"));
                    }
                }
            }
            enviar(salida, "BYE");
        } catch (IOException | InterruptedException | RuntimeException e) {
            ERRORES.incrementAndGet();
            listos.countDown();
        }
    }

    private static void enviar(PrintWriter salida, String linea) {
        salida.print(linea + "\n");
        salida.flush();
    }

    private static void esperar(BufferedReader entrada, String prefijo) throws IOException {
        String linea;
        while ((linea = entrada.readLine()) != null) {
            if (linea.startsWith(prefijo)) {
                return;
            }
            if (linea.startsWith("LOGIN_ERROR") || linea.startsWith("ERROR")) {
                throw new IOException(linea);
            }
        }
        throw new IOException("Conexión cerrada esperando " + prefijo);
    }

    private static void informe(int clientes, double minutos) {
        List<Long> l = new ArrayList<>(LATENCIAS_NS);
        Collections.sort(l);
        System.out.printf("Partidas terminadas: %d (%.0f por minuto)%n", PARTIDAS.get(), PARTIDAS.get() / minutos);
        System.out.printf("Jugadas medidas: %d (%.0f por segundo)%n", l.size(), l.size() / (minutos * 60));
        if (!l.isEmpty()) {
            System.out.printf("Latencia de una jugada: mediana %.2f ms · p95 %.2f ms · p99 %.2f ms · máxima %.2f ms%n",
                    ms(l, 0.50), ms(l, 0.95), ms(l, 0.99), l.get(l.size() - 1) / 1e6);
        }
        System.out.printf("Errores: %d%n", ERRORES.get());
    }

    private static double ms(List<Long> ordenadas, double percentil) {
        int i = (int) Math.min(ordenadas.size() - 1, Math.round(percentil * (ordenadas.size() - 1)));
        return ordenadas.get(i) / 1e6;
    }
}
