package es.uclm.go.web;

import es.uclm.go.common.model.Board;
import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.Reloj;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.Score;
import es.uclm.go.common.model.ReproductorPartida;
import es.uclm.go.common.model.ScoreCalculator;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.Repeticion;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Escribe los ficheros que cruzan Java con JavaScript ({@code src/test/js/partidas-cruce.json},
 * {@code relojes-cruce.json}, {@code protocolo-cruce.json}, {@code recuentos-cruce.json} y
 * {@code repeticiones-cruce.json}): partidas y relojes calculados por {@link GoRules} y {@link Reloj}, con la
 * posición tras cada paso, recuentos calculados por {@link ScoreCalculator} y repeticiones (el mensaje REPLAY y la
 * posición tras cada movimiento según {@link ReproductorPartida}). Los tests de Node ({@code reglas},
 * {@code reloj}, {@code protocolo}, {@code recuento} y {@code repeticion.test.mjs}) comprueban que las copias en
 * JavaScript dan exactamente lo mismo. Todo sale de semillas fijas, así que el resultado es siempre el mismo;
 * {@link GeneradorCruceTest} comprueba que los ficheros subidos siguen siendo los que salen ahora.
 */
final class GeneradorCruce {

    // Constantes
    private static final int[] TAMANOS = {9, 13, 19};

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private GeneradorCruce() {
    }

    // Metodos
    /** @return el contenido de partidas-cruce.json */
    static String partidas() {
        List<String> partidas = new ArrayList<>();
        // Las piedras de hándicap de todos los tamaños, sin jugar nada
        for (int tamano : TAMANOS) {
            for (int piedras = 0; piedras <= 9; piedras++) {
                if (piedras != 1) {
                    partidas.add(new Juego("handicap-" + tamano + "-" + piedras, tamano, 0.5, piedras).texto());
                }
            }
        }
        partidas.add(ko().texto());
        partidas.add(suicidioYCaptura().texto());
        partidas.add(recuentoYAbandono().texto());
        partidas.add(aleatoria("aleatoria-9", 9, 6.5, 0, 11L, 110).texto());
        partidas.add(aleatoria("aleatoria-9-handicap-4", 9, 0.5, 4, 22L, 110).texto());
        partidas.add(aleatoria("aleatoria-9-handicap-5", 9, 0.5, 5, 33L, 110).texto());
        partidas.add(aleatoria("aleatoria-13-handicap-2", 13, 5.5, 2, 44L, 80).texto());
        partidas.add(aleatoria("aleatoria-19-handicap-9", 19, 0.5, 9, 55L, 50).texto());
        return "{\"partidas\":[\n" + String.join(",\n", partidas) + "\n]}\n";
    }

    /** @return el contenido de protocolo-cruce.json: comandos, constantes y cómo se lee cada línea de muestra */
    static String protocolo() {
        String comandos = Arrays.stream(Protocol.Comando.values()).map(c -> "\"" + c + "\"")
                .collect(Collectors.joining(","));
        String capacidades = Protocol.CAPACIDADES.stream().map(c -> "\"" + c + "\"")
                .collect(Collectors.joining(","));
        String[] lineas = {"MOVED|NEGRA|3|4", "PASS", "DEAD|", "DEAD|3,4;5,6", "CHAT|ana|hola|que|tal", "CHAT|ana|",
            "PLAYERS|ana,SALA;luis,JUGANDO", "PLAYERS|",
            "GAMES|1,ana,,9,ESPERANDO,600,30,3,0;2,luis,eva,19,JUGANDO,0,0,0,4",
            "HELLO|2|" + String.join(",", Protocol.CAPACIDADES), "CLOCK|NEGRA|598000|3|598000|600000|3|30000",
            "START|7|9|7.5|ana|luis|NEGRA|0|0|0|0", "GAME_OVER|VACIA|PUNTOS|7.5|7.5", "INFO|a|b|c", "LOGIN|ñu|a|b",
            historial(), "HISTORY|", repeticionDeMuestra(), repeticionDeMuestraSinPuntos()};
        StringBuilder muestras = new StringBuilder();
        for (String linea : lineas) {
            Mensaje m = Mensaje.parsear(linea);
            muestras.append(muestras.length() == 0 ? "" : ",\n").append("{\"linea\":\"").append(linea)
                    .append("\",\"comando\":\"").append(m.getComando()).append("\",\"campos\":[");
            for (int i = 0; i < m.getNumeroCampos(); i++) {
                muestras.append(i == 0 ? "" : ",").append('"').append(m.getCampo(i)).append('"');
            }
            muestras.append("],\"resto0\":").append(m.getNumeroCampos() == 0 ? "null" : "\"" + m.getResto(0) + "\"")
                    .append('}');
        }
        return "{\"version\":" + Protocol.VERSION + ",\"comandos\":[" + comandos + "],\"capacidades\":["
                + capacidades + "],\"intervaloPingMs\":" + Protocol.INTERVALO_PING_MS + ",\"sinNoticiasMs\":"
                + Protocol.TIEMPO_SIN_NOTICIAS_MS + ",\"plazoReconexionS\":" + Protocol.PLAZO_RECONEXION_S
                + ",\"longitudChat\":" + Protocol.LONGITUD_MAXIMA_CHAT + ",\"longitudNombre\":"
                + Protocol.LONGITUD_MAXIMA_NOMBRE + ",\"komiRapida\":" + Protocol.KOMI_PARTIDA_RAPIDA
                + ",\"principalMaximoS\":" + Protocol.TIEMPO_PRINCIPAL_MAXIMO_S + ",\"byoyomiMaximoS\":"
                + Protocol.BYOYOMI_MAXIMO_S + ",\"periodosMaximos\":" + Protocol.PERIODOS_MAXIMOS
                + ",\"muestras\":[\n" + muestras + "\n]}\n";
    }

    /** Un HISTORY con una partida por puntos (con Elo) y otra por abandono sin Elo ni rival registrado. */
    private static String historial() {
        PartidaHistorial porPuntos = new PartidaHistorial(5, LocalDateTime.of(2026, 11, 2, 15, 48, 49), 9,
                Piedra.NEGRA, "luis", Piedra.NEGRA, Protocol.MOTIVO_PUNTOS, new Score(12.0, 8.5), 80, 1210, 16);
        PartidaHistorial porAbandono = new PartidaHistorial(4, LocalDateTime.of(2026, 11, 1, 9, 5, 0), 19,
                Piedra.BLANCA, "", Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, null, 12, null, null);
        return "HISTORY|" + Protocol.unirLista(List.of(porPuntos.aElemento(), porAbandono.aElemento()));
    }

    /** Un REPLAY corto por puntos y con hándicap. */
    private static String repeticionDeMuestra() {
        List<Movimiento> movimientos = List.of(Movimiento.colocar(1, Piedra.BLANCA, new Point(2, 2), 0, 3200),
                Movimiento.pase(2, Piedra.NEGRA, 100), Movimiento.pase(3, Piedra.BLANCA, 65_000));
        return new Repeticion(7, LocalDateTime.of(2026, 11, 2, 15, 48, 49), 9, 0.5, "ana", "luis", Piedra.NEGRA,
                Protocol.MOTIVO_PUNTOS, new Score(12.0, 8.5), movimientos, 2).aMensaje().toLinea();
    }

    /** Un REPLAY sin hándicap (el campo no viaja), sin puntos y sin nombres. */
    private static String repeticionDeMuestraSinPuntos() {
        return new Repeticion(8, LocalDateTime.of(2026, 11, 3, 8, 0, 0), 13, 6.5, "", "", Piedra.BLANCA,
                Protocol.MOTIVO_ABANDONO, null, List.of(Movimiento.abandono(1, Piedra.NEGRA, 0))).aMensaje()
                .toLinea().replaceFirst("\\|0$", "");
    }

    /** @return el contenido de relojes-cruce.json */
    static String relojes() {
        List<String> escenarios = new ArrayList<>();
        ControlTiempo[] controles = {new ControlTiempo(0, 0, 0), new ControlTiempo(300, 0, 0),
            new ControlTiempo(0, 20, 3), new ControlTiempo(60, 30, 2), new ControlTiempo(600, 10, 5)};
        long semilla = 100;
        for (ControlTiempo control : controles) {
            for (int variante = 0; variante < 2; variante++) {
                escenarios.add(escenarioDeReloj(control, semilla++, false));
                escenarios.add(escenarioDeReloj(control, semilla++, true));
            }
        }
        return "{\"escenarios\":[\n" + String.join(",\n", escenarios) + "\n]}\n";
    }

    /**
     * @return el contenido de recuentos-cruce.json: tableros jugados al azar, unas piedras marcadas como
     *     muertas (también casillas vacías y fuera del tablero, que no cuentan) y lo que calcula
     *     {@link ScoreCalculator}: el dueño de cada casilla de territorio y los puntos de cada uno
     */
    static String recuentos() {
        List<String> casos = new ArrayList<>();
        int[][] tableros = {{9, 0, 40}, {9, 0, 70}, {9, 4, 55}, {9, 0, 95}, {13, 0, 120}, {13, 2, 90}, {19, 0, 200},
            {19, 9, 150}, {5, 0, 12}};
        long semilla = 500;
        for (int[] t : tableros) {
            Random azar = new Random(semilla++);
            GameState estado = new GameState(t[0], 6.5, t[1]);
            for (int i = 0; i < t[2]; i++) {
                Point p = new Point(azar.nextInt(t[0]), azar.nextInt(t[0]));
                if (estado.getTablero().get(p) == Piedra.VACIA) {
                    GoRules.jugar(estado, estado.getTurno(), p);   // si no vale (suicidio, ko), no pasa nada
                }
            }
            for (int marcas : new int[] {0, 3, 12}) {
                casos.add(recuento(estado.getTablero(), marcas, azar, t[1] > 0 ? 0.5 : 6.5));
            }
        }
        // Uno como los de verdad: dos muros, una piedra de cada uno metida en la zona del otro
        GameState muros = new GameState(9, 6.5, 0);
        for (int y = 0; y < 9; y++) {
            GoRules.jugar(muros, Piedra.NEGRA, new Point(3, y));
            GoRules.jugar(muros, Piedra.BLANCA, new Point(5, y));
        }
        GoRules.jugar(muros, Piedra.NEGRA, new Point(7, 7));
        GoRules.jugar(muros, Piedra.BLANCA, new Point(1, 1));
        casos.add(recuento(muros.getTablero(), Set.of(), 6.5));
        casos.add(recuento(muros.getTablero(), new LinkedHashSet<>(List.of(new Point(7, 7))), 6.5));
        casos.add(recuento(muros.getTablero(), new LinkedHashSet<>(List.of(new Point(7, 7), new Point(1, 1))), 6.5));
        return "{\"recuentos\":[\n" + String.join(",\n", casos) + "\n]}\n";
    }

    /** Un recuento: marca algunas piedras (y alguna casilla que no lo es) y apunta lo que sale. */
    private static String recuento(Board tablero, int marcas, Random azar, double komi) {
        int n = tablero.getTamano();
        Set<Point> muertas = new LinkedHashSet<>();
        for (int i = 0; i < marcas; i++) {
            Point p = new Point(azar.nextInt(n), azar.nextInt(n));
            if (tablero.get(p) != Piedra.VACIA) {
                tablero.grupo(p).getPiedras().stream()            // como MARK: el grupo entero
                        .sorted(Comparator.comparingInt(Point::getY).thenComparingInt(Point::getX))
                        .forEach(muertas::add);
            } else if (i % 4 == 0) {
                muertas.add(p);                                   // una vacía: no cambia nada
            }
        }
        if (marcas > 0) {
            muertas.add(new Point(n, 0));                         // fuera: se ignora
        }
        return recuento(tablero, muertas, komi);
    }

    /** Lo que calcula {@link ScoreCalculator} con esas piedras muertas. */
    private static String recuento(Board tablero, Set<Point> muertas, double komi) {
        int n = tablero.getTamano();
        Map<Point, Piedra> duenos = ScoreCalculator.territorio(tablero, muertas);
        Score puntos = ScoreCalculator.calcular(tablero, muertas, komi);
        StringBuilder texto = new StringBuilder();
        StringBuilder territorio = new StringBuilder();
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                texto.append(switch (tablero.get(x, y)) {
                    case NEGRA -> 'X';
                    case BLANCA -> 'O';
                    case VACIA -> '.';
                });
                Piedra dueno = duenos.get(new Point(x, y));
                territorio.append(dueno == null ? '.' : dueno == Piedra.NEGRA ? 'X' : 'O');
            }
        }
        String lista = muertas.stream().map(p -> "[" + p.getX() + "," + p.getY() + "]")
                .collect(Collectors.joining(",", "[", "]"));
        return "{\"tamano\":" + n + ",\"komi\":" + komi + ",\"tablero\":\"" + texto + "\",\"muertas\":" + lista
                + ",\"territorio\":\"" + territorio + "\",\"negras\":" + puntos.getNegras() + ",\"blancas\":"
                + puntos.getBlancas() + "}";
    }

    /** El tablero fila a fila (X negra, O blanca, . vacía) y lo demás que sabe la partida. */
    private static String estadoComoJson(GameState estado, int tamano) {
        StringBuilder tablero = new StringBuilder();
        for (int y = 0; y < tamano; y++) {
            for (int x = 0; x < tamano; x++) {
                tablero.append(switch (estado.getTablero().get(x, y)) {
                    case NEGRA -> 'X';
                    case BLANCA -> 'O';
                    case VACIA -> '.';
                });
            }
        }
        Point ultima = estado.getUltimaJugada();
        return "{\"tablero\":\"" + tablero + "\",\"turno\":\"" + estado.getTurno() + "\",\"fase\":\""
                + estado.getFase() + "\",\"capturasNegras\":" + estado.getCapturas(Piedra.NEGRA)
                + ",\"capturasBlancas\":" + estado.getCapturas(Piedra.BLANCA)
                + ",\"pases\":" + estado.getPasesConsecutivos() + ",\"numero\":" + estado.getNumeroJugada()
                + ",\"ultima\":" + (ultima == null ? "null" : "[" + ultima.getX() + "," + ultima.getY() + "]")
                + ",\"ganador\":" + (estado.getGanador() == null ? "null" : "\"" + estado.getGanador() + "\"")
                + "}";
    }

    /**
     * @return el contenido de repeticiones-cruce.json: partidas jugadas al azar (con y sin hándicap, con pases, con
     *     recuentos que se reanudan, que acaban en dos pases o en abandono) como las guardaría el servidor, la línea
     *     REPLAY que sale de {@link Repeticion} y la posición tras cada movimiento según {@link ReproductorPartida}
     */
    static String repeticiones() {
        List<String> casos = new ArrayList<>();
        casos.add(repeticion(1, 9, 6.5, 0, 31L, 90, true));
        casos.add(repeticion(2, 9, 0.5, 4, 32L, 120, false));
        casos.add(repeticion(3, 13, 0.5, 2, 33L, 100, true));
        casos.add(repeticion(4, 19, 0.5, 9, 34L, 60, false));
        casos.add(repeticion(5, 9, 7.5, 0, 35L, 200, false));
        casos.add(repeticion(6, 9, 7.5, 0, 36L, 0, true));
        casos.add(repeticion(7, 9, 7.5, 0, 37L, 0, false));
        return "{\"repeticiones\":[\n" + String.join(",\n", casos) + "\n]}\n";
    }

    /** Una repetición al azar: la línea REPLAY y las posiciones tras 0, 1, 2... movimientos. */
    private static String repeticion(int id, int tamano, double komi, int handicap, long semilla, int pasos,
                                     boolean abandono) {
        Random azar = new Random(semilla);
        GameState estado = new GameState(tamano, komi, handicap);
        List<Movimiento> movimientos = new ArrayList<>();
        for (int i = 0; i < pasos; i++) {
            if (estado.getFase() == GameState.Fase.RECUENTO) {
                if (azar.nextInt(100) < 45) {
                    break;                                  // acuerdo: la partida acaba por puntos
                }
                GoRules.reanudar(estado);                   // no hubo acuerdo: se sigue jugando
            }
            Piedra turno = estado.getTurno();
            long tiempo = azar.nextInt(90_000);
            Point casilla = azar.nextInt(100) < 8 ? null : casillaLibre(estado, tamano, azar);
            ResultadoJugada r = casilla == null ? null : GoRules.jugar(estado, turno, casilla);
            if (r != null && r.esValida()) {
                movimientos.add(Movimiento.colocar(movimientos.size() + 1, turno, casilla, r.getCapturadas().size(),
                        tiempo));
            } else {
                GoRules.pasar(estado, turno);
                movimientos.add(Movimiento.pase(movimientos.size() + 1, turno, tiempo));
            }
        }
        Piedra ganador;
        String motivo;
        Score puntos = null;
        if (abandono) {
            Piedra quien = estado.getTurno();
            GoRules.abandonar(estado, quien);
            movimientos.add(Movimiento.abandono(movimientos.size() + 1, quien, azar.nextInt(90_000)));
            ganador = quien.opuesta();
            motivo = Protocol.MOTIVO_ABANDONO;
        } else {
            puntos = ScoreCalculator.calcular(estado.getTablero(), Set.of(), komi);
            ganador = puntos.getGanador();
            motivo = Protocol.MOTIVO_PUNTOS;
        }
        Repeticion repeticion = new Repeticion(id, LocalDateTime.of(2026, 11, 2, 15, 48, 49), tamano, komi,
                id % 2 == 0 ? "ana" : "", "luis", ganador, motivo, puntos, movimientos, handicap);
        ReproductorPartida reproductor = new ReproductorPartida(tamano, komi, handicap, movimientos);
        List<String> estados = new ArrayList<>();
        for (int n = 0; n <= reproductor.getTotal(); n++) {
            estados.add(estadoComoJson(reproductor.estadoEn(n), tamano));
        }
        return "{\"linea\":\"" + repeticion.aMensaje().toLinea() + "\",\"estados\":[\n"
                + String.join(",\n", estados) + "\n]}";
    }

    /** Una casilla vacía al azar (la (0, 0) si no queda ninguna); puede que jugar ahí no valga (ko, suicidio). */
    private static Point casillaLibre(GameState estado, int tamano, Random azar) {
        List<Point> libres = new ArrayList<>();
        for (int y = 0; y < tamano; y++) {
            for (int x = 0; x < tamano; x++) {
                if (estado.getTablero().get(x, y) == Piedra.VACIA) {
                    libres.add(new Point(x, y));
                }
            }
        }
        return libres.isEmpty() ? new Point(0, 0) : libres.get(azar.nextInt(libres.size()));
    }

    /** Una posición de ko: tras capturar, el rival no puede volver a capturar enseguida. */
    private static Juego ko() {
        Juego j = new Juego("ko", 9, 6.5, 0);
        j.jugada(Piedra.NEGRA, 3, 2);
        j.jugada(Piedra.BLANCA, 4, 2);
        j.jugada(Piedra.NEGRA, 2, 3);
        j.jugada(Piedra.BLANCA, 4, 4);
        j.jugada(Piedra.NEGRA, 3, 4);
        j.jugada(Piedra.BLANCA, 5, 3);
        j.jugada(Piedra.NEGRA, 0, 0);
        j.jugada(Piedra.BLANCA, 3, 3);
        j.jugada(Piedra.NEGRA, 4, 3);     // captura la piedra blanca de (3, 3)
        j.jugada(Piedra.BLANCA, 3, 3);    // KO: repetiría la posición
        j.jugada(Piedra.BLANCA, 8, 8);
        j.jugada(Piedra.NEGRA, 8, 0);
        j.jugada(Piedra.BLANCA, 3, 3);    // ahora sí: la posición es otra
        j.deshacer();                      // se deshace la recaptura
        j.jugada(Piedra.BLANCA, 3, 3);    // y se puede repetir
        j.deshacer();
        j.deshacer();
        j.deshacer();                      // más atrás: vuelve a ser KO jugar en (3, 3)
        j.jugada(Piedra.BLANCA, 3, 3);
        return j;
    }

    /** Suicidio (válido solo si captura), capturas de varias piedras y un tablero con una esquina. */
    private static Juego suicidioYCaptura() {
        Juego j = new Juego("suicidio-y-capturas", 9, 7.5, 0);
        j.jugada(Piedra.NEGRA, 1, 0);
        j.jugada(Piedra.BLANCA, 8, 8);
        j.jugada(Piedra.NEGRA, 0, 1);
        j.jugada(Piedra.BLANCA, 0, 0);    // SUICIDIO
        j.jugada(Piedra.BLANCA, 1, 1);
        j.jugada(Piedra.NEGRA, 2, 0);
        j.jugada(Piedra.BLANCA, 0, 2);
        j.jugada(Piedra.NEGRA, 0, 0);     // rellena la esquina propia
        j.jugada(Piedra.BLANCA, 4, 4);
        j.jugada(Piedra.NEGRA, 2, 1);
        j.jugada(Piedra.BLANCA, 1, 2);
        j.jugada(Piedra.NEGRA, 5, 5);
        j.jugada(Piedra.BLANCA, 2, 2);
        j.jugada(Piedra.NEGRA, 3, 1);
        j.jugada(Piedra.BLANCA, 3, 0);    // captura (2, 0) y (2, 1)... según queden libertades
        j.jugada(Piedra.NEGRA, 4, 0);
        j.jugada(Piedra.BLANCA, 9, 3);    // fuera del tablero
        j.jugada(Piedra.BLANCA, -1, 3);
        j.jugada(Piedra.NEGRA, 4, 4);     // no es su turno / casilla ocupada
        return j;
    }

    /** Dos pases, recuento (no se puede jugar), se reanuda, y termina por abandono. */
    private static Juego recuentoYAbandono() {
        Juego j = new Juego("recuento-y-abandono", 9, 6.5, 0);
        j.jugada(Piedra.NEGRA, 4, 4);
        j.pase(Piedra.BLANCA);
        j.pase(Piedra.NEGRA);             // dos pases: recuento
        j.jugada(Piedra.BLANCA, 2, 2);    // PARTIDA_NO_EN_JUEGO
        j.pase(Piedra.BLANCA);            // PARTIDA_NO_EN_JUEGO
        j.reanudar();
        j.reanudar();                     // ya no está en recuento
        j.pase(Piedra.NEGRA);             // no es su turno
        j.jugada(Piedra.BLANCA, 2, 2);
        j.pase(Piedra.NEGRA);
        j.deshacer();                     // deshace el pase
        j.pase(Piedra.NEGRA);
        j.pase(Piedra.BLANCA);            // recuento otra vez
        j.deshacer();                     // vuelve a jugarse
        j.abandonar(Piedra.NEGRA);
        j.abandonar(Piedra.BLANCA);       // ya terminada
        j.jugada(Piedra.BLANCA, 6, 6);    // PARTIDA_NO_EN_JUEGO
        return j;
    }

    /** Una partida jugada al azar (con intentos que no valen) para que salgan capturas y kos de verdad. */
    private static Juego aleatoria(String nombre, int tamano, double komi, int handicap, long semilla, int pasos) {
        Random azar = new Random(semilla);
        Juego j = new Juego(nombre, tamano, komi, handicap);
        boolean pasePrevio = false;
        for (int i = 0; i < pasos && j.estado.getFase() != GameState.Fase.TERMINADA; i++) {
            Piedra turno = j.estado.getTurno();
            int suerte = azar.nextInt(100);
            if (j.estado.getFase() == GameState.Fase.RECUENTO) {
                if (suerte < 35) {
                    j.jugada(turno, azar.nextInt(tamano), azar.nextInt(tamano));
                } else if (suerte < 50) {
                    j.pase(turno);
                } else if (suerte < 85) {
                    j.reanudar();
                } else {
                    j.deshacer();
                }
                pasePrevio = false;
                continue;
            }
            boolean pase = pasePrevio && suerte < 25 || suerte >= 25 && suerte < 29;
            if (pase) {
                j.pase(turno);
            } else if (suerte < 3) {
                j.jugada(turno, azar.nextBoolean() ? -1 : tamano + azar.nextInt(2), azar.nextInt(tamano));
            } else if (suerte < 8) {
                j.jugada(turno.opuesta(), azar.nextInt(tamano), azar.nextInt(tamano));
            } else if (suerte < 13) {
                j.deshacer();
            } else if (suerte < 20) {
                j.jugada(turno, azar.nextInt(tamano), azar.nextInt(tamano));   // quizá ocupada
            } else {
                Point libre = j.casillaLibreAlAzar(azar);
                j.jugada(turno, libre.getX(), libre.getY());
            }
            pasePrevio = pase;
        }
        if (j.estado.getFase() != GameState.Fase.TERMINADA) {
            j.abandonar(azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA);
        }
        j.jugada(Piedra.NEGRA, 0, 0);
        return j;
    }

    /**
     * Un reloj del servidor (que corre con su hora) y la copia de un cliente (que lo pone en hora
     * con cada aviso y cuenta sola entre medias). Apunta lo que hace el cliente y lo que marca después.
     *
     * @param sincronizado true: el cliente solo recibe avisos (sincronizar); false: lleva el reloj él
     *                     mismo (arrancar, pulsar y parar)
     */
    private static String escenarioDeReloj(ControlTiempo control, long semilla, boolean sincronizado) {
        Random azar = new Random(semilla);
        long[] ahora = {1_000_000};
        Reloj servidor = new Reloj(control, () -> ahora[0]);
        Reloj cliente = new Reloj(control, () -> ahora[0]);
        List<String> pasos = new ArrayList<>();
        Piedra primero = azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA;
        servidor.arrancar(primero);
        if (sincronizado) {
            pasos.add(avisoDeReloj(servidor, cliente));
        } else {
            cliente.arrancar(primero);
            pasos.add(pasoDeReloj("{\"op\":\"arrancar\",\"color\":\"" + primero + "\"}", cliente));
        }
        for (int i = 0; i < 25; i++) {
            long avance = switch (azar.nextInt(4)) {
                case 0 -> azar.nextInt(500);
                case 1 -> azar.nextInt(5_000);
                case 2 -> azar.nextInt(60_000);
                default -> azar.nextInt(400_000);
            };
            ahora[0] += avance;
            pasos.add(pasoDeReloj("{\"op\":\"avanzar\",\"ms\":" + avance + "}", cliente));
            int suerte = azar.nextInt(10);
            if (suerte < 5) {
                if (sincronizado && servidor.getEnMarcha() != Piedra.VACIA) {
                    servidor.pulsar();
                    pasos.add(avisoDeReloj(servidor, cliente));
                } else if (!sincronizado && cliente.getEnMarcha() != Piedra.VACIA) {
                    boolean aTiempo = cliente.pulsar();
                    pasos.add(pasoDeReloj("{\"op\":\"pulsar\",\"aTiempo\":" + aTiempo + "}", cliente));
                }
            } else if (suerte == 5 && sincronizado) {
                pasos.add(avisoDeReloj(servidor, cliente));
            } else if (suerte == 6 && !sincronizado && cliente.getEnMarcha() != Piedra.VACIA) {
                cliente.parar();
                pasos.add(pasoDeReloj("{\"op\":\"parar\"}", cliente));
            } else if (suerte == 7 && !sincronizado) {
                Piedra quien = azar.nextBoolean() ? Piedra.NEGRA : Piedra.BLANCA;
                cliente.arrancar(quien);
                pasos.add(pasoDeReloj("{\"op\":\"arrancar\",\"color\":\"" + quien + "\"}", cliente));
            }
        }
        return "{\"principalS\":" + control.getPrincipalS() + ",\"byoyomiS\":" + control.getByoyomiS()
                + ",\"periodos\":" + control.getPeriodos() + ",\"sincronizado\":" + sincronizado
                + ",\"pasos\":[\n" + String.join(",\n", pasos) + "\n]}";
    }

    /** Lo que enviaría el servidor en un CLOCK ahora mismo, puesto en el reloj del cliente. */
    private static String avisoDeReloj(Reloj servidor, Reloj cliente) {
        long[] negras = {servidor.getPrincipalMs(Piedra.NEGRA), servidor.getPeriodos(Piedra.NEGRA),
            servidor.getRestanteMs(Piedra.NEGRA)};
        long[] blancas = {servidor.getPrincipalMs(Piedra.BLANCA), servidor.getPeriodos(Piedra.BLANCA),
            servidor.getRestanteMs(Piedra.BLANCA)};
        cliente.sincronizar(servidor.getEnMarcha(), negras, blancas);
        return pasoDeReloj("{\"op\":\"sincronizar\",\"enMarcha\":\"" + servidor.getEnMarcha() + "\",\"negras\":"
                + lista(negras) + ",\"blancas\":" + lista(blancas) + "}", cliente);
    }

    private static String lista(long[] valores) {
        return "[" + valores[0] + "," + valores[1] + "," + valores[2] + "]";
    }

    /**
     * Lo que se hace y, justo después, lo que tiene que marcar el reloj. Cada color va como
     * [restanteMs, principalMs, periodos, haCaido (0/1), enByoyomi (0/1)].
     */
    private static String pasoDeReloj(String operacion, Reloj reloj) {
        StringBuilder sb = new StringBuilder("{\"hace\":").append(operacion).append(",\"marca\":{");
        sb.append("\"enMarcha\":\"").append(reloj.getEnMarcha()).append('"');
        sb.append(",\"msHastaCaer\":").append(reloj.msHastaCaer());
        for (Piedra color : new Piedra[] {Piedra.NEGRA, Piedra.BLANCA}) {
            sb.append(",\"").append(color).append("\":[").append(reloj.getRestanteMs(color))
                    .append(',').append(reloj.getPrincipalMs(color))
                    .append(',').append(reloj.getPeriodos(color))
                    .append(',').append(reloj.haCaido(color) ? 1 : 0)
                    .append(',').append(reloj.estaEnByoyomi(color) ? 1 : 0).append(']');
        }
        return sb.append("}}").toString();
    }

    /** Una partida con la lista de lo que se ha intentado en ella y el estado tras cada paso. */
    private static final class Juego {

        // Atributos
        private final String nombre;
        private final int tamano;
        private final double komi;
        private final int handicap;
        private final String inicial;
        private GameState estado;
        /** La posición de antes de cada jugada y cada pase, para deshacer (como hace el cliente). */
        private final Deque<GameState> anteriores = new ArrayDeque<>();
        private final List<String> pasos = new ArrayList<>();

        // Constructores
        private Juego(String nombre, int tamano, double komi, int handicap) {
            this.nombre = nombre;
            this.tamano = tamano;
            this.komi = komi;
            this.handicap = handicap;
            this.estado = new GameState(tamano, komi, handicap);
            this.inicial = estadoComoJson();
        }

        // Metodos
        private void jugada(Piedra color, int x, int y) {
            GameState antes = estado.copiar();
            ResultadoJugada r = GoRules.jugar(estado, color, new Point(x, y));
            if (r.esValida()) {
                anteriores.push(antes);
            }
            String capturadas = r.getCapturadas().stream()
                    .sorted(Comparator.comparingInt(Point::getY).thenComparingInt(Point::getX))
                    .map(p -> "[" + p.getX() + "," + p.getY() + "]")
                    .collect(Collectors.joining(",", "[", "]"));
            anotar("{\"accion\":\"JUGADA\",\"color\":\"" + color + "\",\"x\":" + x + ",\"y\":" + y + ",\"valida\":"
                    + r.esValida() + ",\"motivo\":" + motivo(r) + ",\"capturadas\":" + capturadas);
        }

        private void pase(Piedra color) {
            GameState antes = estado.copiar();
            ResultadoJugada r = GoRules.pasar(estado, color);
            if (r.esValida()) {
                anteriores.push(antes);
            }
            anotar("{\"accion\":\"PASE\",\"color\":\"" + color + "\",\"valida\":" + r.esValida()
                    + ",\"motivo\":" + motivo(r));
        }

        private void reanudar() {
            ResultadoJugada r = GoRules.reanudar(estado);
            anotar("{\"accion\":\"REANUDAR\",\"valida\":" + r.esValida() + ",\"motivo\":" + motivo(r));
        }

        private void abandonar(Piedra color) {
            ResultadoJugada r = GoRules.abandonar(estado, color);
            anotar("{\"accion\":\"ABANDONO\",\"color\":\"" + color + "\",\"valida\":" + r.esValida()
                    + ",\"motivo\":" + motivo(r));
        }

        private void deshacer() {
            boolean habia = !anteriores.isEmpty();
            if (habia) {
                estado = anteriores.pop();
            }
            anotar("{\"accion\":\"DESHACER\",\"valida\":" + habia + ",\"motivo\":null");
        }

        private Point casillaLibreAlAzar(Random azar) {
            List<Point> libres = new ArrayList<>();
            for (int y = 0; y < tamano; y++) {
                for (int x = 0; x < tamano; x++) {
                    if (estado.getTablero().get(x, y) == Piedra.VACIA) {
                        libres.add(new Point(x, y));
                    }
                }
            }
            return libres.isEmpty() ? new Point(0, 0) : libres.get(azar.nextInt(libres.size()));
        }

        private void anotar(String comienzo) {
            pasos.add(comienzo + ",\"estado\":" + estadoComoJson() + "}");
        }

        private static String motivo(ResultadoJugada r) {
            return r.esValida() ? "null" : "\"" + r.getTipo() + "\"";
        }

        /** El tablero fila a fila (X negra, O blanca, . vacía) y lo demás que sabe la partida. */
        private String estadoComoJson() {
            return GeneradorCruce.estadoComoJson(estado, tamano);
        }

        private String texto() {
            return "{\"nombre\":\"" + nombre + "\",\"tamano\":" + tamano + ",\"komi\":" + komi
                    + ",\"handicap\":" + handicap + ",\"inicial\":" + inicial + ",\"pasos\":[\n"
                    + String.join(",\n", pasos) + "\n]}";
        }
    }
}
