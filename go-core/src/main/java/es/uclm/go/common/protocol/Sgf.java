package es.uclm.go.common.protocol;

import es.uclm.go.common.model.GameState;
import es.uclm.go.common.model.GoRules;
import es.uclm.go.common.model.Handicap;
import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.model.ResultadoJugada;
import es.uclm.go.common.model.Score;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lee y escribe partidas en SGF (Smart Game Format), el formato de fichero que entienden todos
 * los programas de Go (Sabaki, CGoban, KGS, OGS...). Solo la línea principal de la partida, sin
 * variantes ni comentarios.
 * <p>
 * Ejemplo: {@code (;GM[1]FF[4]CA[UTF-8]SZ[9]KM[7.5]PB[ana]PW[luis]RE[B+R];B[ee];W[cc])}. Las
 * casillas son dos letras, columna y fila, empezando por "a" arriba a la izquierda.
 */
public final class Sgf {

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private Sgf() {
    }

    // Metodos
    /**
     * Escribe una partida en SGF.
     *
     * @param r la partida
     * @return el texto del fichero
     */
    public static String escribir(Repeticion r) {
        StringBuilder sb = new StringBuilder("(;GM[1]FF[4]CA[UTF-8]AP[Go en red:2.0]");
        sb.append("SZ[").append(r.getTamano()).append(']');
        sb.append("KM[").append(Protocol.formatearDecimal(r.getKomi())).append(']');
        sb.append("PB[").append(escapar(r.getNegras())).append(']');
        sb.append("PW[").append(escapar(r.getBlancas())).append(']');
        sb.append("DT[").append(r.getFecha().toLocalDate()).append(']');
        sb.append("RE[").append(resultado(r)).append(']');
        if (r.getHandicap() > 0) {
            sb.append("HA[").append(r.getHandicap()).append("]AB");
            for (Point p : Handicap.casillas(r.getTamano(), r.getHandicap())) {
                sb.append('[').append(casilla(p)).append(']');
            }
        }
        sb.append('\n');
        for (Movimiento m : r.getMovimientos()) {
            if (m.getTipo() == Movimiento.Tipo.ABANDONO) {
                continue;   // en SGF el abandono va en RE (B+R / W+R), no como movimiento
            }
            sb.append(';').append(m.getColor() == Piedra.NEGRA ? 'B' : 'W').append('[');
            m.getCasilla().ifPresent(p -> sb.append(casilla(p)));   // un pase es "[]"
            sb.append(']');
        }
        return sb.append(")\n").toString();
    }

    /** RE: "B+R", "W+T", "B+F" (desconexión), "B+3.5" o "0" (empate). */
    private static String resultado(Repeticion r) {
        if (r.getGanador() == Piedra.VACIA) {
            return "0";
        }
        String quien = r.getGanador() == Piedra.NEGRA ? "B+" : "W+";
        return switch (r.getMotivo()) {
            case Protocol.MOTIVO_ABANDONO -> quien + "R";
            case Protocol.MOTIVO_TIEMPO -> quien + "T";
            case Protocol.MOTIVO_DESCONEXION -> quien + "F";
            default -> r.getPuntos()
                    .map(s -> quien + Protocol.formatearDecimal(Math.abs(s.getNegras() - s.getBlancas())))
                    .orElse(quien);
        };
    }

    /**
     * Lee una partida de un texto SGF. Se comprueba jugada a jugada con las reglas.
     *
     * @param texto el contenido del fichero
     * @return la partida (con número 0: no viene del servidor)
     * @throws IllegalArgumentException si el texto no es un SGF de Go que se pueda reproducir
     *                                  (tamaño distinto de 9, 13 o 19, piedras de ventaja en
     *                                  otros sitios, jugadas ilegales...)
     */
    public static Repeticion leer(String texto) {
        List<Map<String, List<String>>> nodos = nodosPrincipales(texto);
        if (nodos.isEmpty()) {
            throw new IllegalArgumentException("El fichero no contiene ninguna partida SGF.");
        }
        Map<String, List<String>> raiz = nodos.get(0);
        if (raiz.containsKey("GM") && !raiz.get("GM").get(0).equals("1")) {
            throw new IllegalArgumentException("No es una partida de Go (GM no es 1).");
        }
        int tamano = raiz.containsKey("SZ") ? entero(raiz.get("SZ").get(0), "SZ") : 19;
        if (tamano != 9 && tamano != 13 && tamano != 19) {
            throw new IllegalArgumentException(
                    "Solo se pueden abrir tableros de 9, 13 o 19 (este es de " + tamano + ").");
        }
        double komi = raiz.containsKey("KM") ? decimal(raiz.get("KM").get(0)) : 0;
        int handicap = leerHandicap(raiz, tamano);
        GameState estado = new GameState(tamano, komi, handicap);
        List<Movimiento> movimientos = new ArrayList<>();
        for (Map<String, List<String>> nodo : nodos) {
            for (String clave : List.of("B", "W")) {
                if (!nodo.containsKey(clave)) {
                    continue;
                }
                Piedra color = clave.equals("B") ? Piedra.NEGRA : Piedra.BLANCA;
                String valor = nodo.get(clave).get(0);
                int numero = movimientos.size() + 1;
                if (estado.getFase() == GameState.Fase.RECUENTO) {
                    GoRules.reanudar(estado);
                }
                if (valor.isEmpty() || (valor.equals("tt") && tamano <= 19)) {   // "tt" es un pase antiguo
                    comprobar(GoRules.pasar(estado, color), numero);
                    movimientos.add(Movimiento.pase(numero, color, 0));
                } else {
                    Point p = punto(valor, tamano);
                    ResultadoJugada r = GoRules.jugar(estado, color, p);
                    comprobar(r, numero);
                    movimientos.add(Movimiento.colocar(numero, color, p, r.getCapturadas().size(), 0));
                }
            }
        }
        String re = raiz.containsKey("RE") ? raiz.get("RE").get(0).trim().toUpperCase(Locale.ROOT) : "";
        Piedra ganador = re.startsWith("B+") ? Piedra.NEGRA : re.startsWith("W+") ? Piedra.BLANCA : Piedra.VACIA;
        String detalle = re.length() > 2 ? re.substring(2) : "";
        String motivo = switch (detalle.isEmpty() ? "" : detalle.substring(0, 1)) {
            case "R" -> Protocol.MOTIVO_ABANDONO;
            case "T" -> Protocol.MOTIVO_TIEMPO;
            case "F" -> Protocol.MOTIVO_DESCONEXION;
            default -> Protocol.MOTIVO_PUNTOS;
        };
        Score puntos = null;
        if (motivo.equals(Protocol.MOTIVO_PUNTOS) && ganador != Piedra.VACIA && detalle.matches("[0-9.]+")) {
            double diferencia = Double.parseDouble(detalle);   // en SGF solo viene la diferencia
            puntos = ganador == Piedra.NEGRA ? new Score(diferencia, 0) : new Score(0, diferencia);
        }
        if (motivo.equals(Protocol.MOTIVO_ABANDONO) && ganador != Piedra.VACIA) {
            movimientos.add(Movimiento.abandono(movimientos.size() + 1, ganador.opuesta(), 0));
        }
        return new Repeticion(0, leerFecha(raiz), tamano, komi, primero(raiz, "PB"), primero(raiz, "PW"),
                ganador, motivo, puntos, movimientos, handicap);
    }

    /**
     * Las piedras de ventaja: tienen que estar donde las pone el juego (HA y AB); si no, la
     * partida no se puede reproducir con estas reglas.
     */
    private static int leerHandicap(Map<String, List<String>> raiz, int tamano) {
        List<String> ab = raiz.getOrDefault("AB", List.of());
        int handicap = raiz.containsKey("HA") ? entero(raiz.get("HA").get(0), "HA") : 0;
        if (handicap == 0 && ab.isEmpty() || handicap == 1 && ab.isEmpty()) {
            return 0;
        }
        if (raiz.containsKey("AW") || !Handicap.esValido(ab.size())) {
            throw new IllegalArgumentException("La partida empieza con piedras colocadas que no son de hándicap.");
        }
        Set<Point> puestas = new HashSet<>();
        for (String c : ab) {
            puestas.add(punto(c, tamano));
        }
        if (!puestas.equals(new HashSet<>(Handicap.casillas(tamano, ab.size())))) {
            throw new IllegalArgumentException("Las piedras de ventaja no están en los puntos de hándicap habituales.");
        }
        return ab.size();
    }

    private static void comprobar(ResultadoJugada r, int numero) {
        if (!r.esValida()) {
            throw new IllegalArgumentException("El movimiento " + numero + " no es legal (" + r.getTipo() + ").");
        }
    }

    /**
     * Separa el árbol SGF en nodos y propiedades, siguiendo solo la línea principal: de cada
     * grupo de variantes, la primera.
     */
    static List<Map<String, List<String>>> nodosPrincipales(String texto) {
        List<Map<String, List<String>>> nodos = new ArrayList<>();
        int inicio = texto.indexOf('(');
        if (inicio >= 0) {
            new Analizador(texto, inicio).arbol(nodos, true);
        }
        return nodos;
    }

    /** Lee el texto SGF de izquierda a derecha: árbol = "(" nodos variantes* ")". */
    private static final class Analizador {
        private final String texto;
        private int i;

        private Analizador(String texto, int inicio) {
            this.texto = texto;
            this.i = inicio;
        }

        /** Un árbol: sus nodos van a la lista solo si es de la línea principal. */
        private void arbol(List<Map<String, List<String>>> nodos, boolean principal) {
            i++;   // "("
            saltarEspacios();
            while (i < texto.length() && texto.charAt(i) == ';') {
                i++;
                Map<String, List<String>> nodo = propiedades();
                if (principal) {
                    nodos.add(nodo);
                }
                saltarEspacios();
            }
            boolean primera = true;
            while (i < texto.length() && texto.charAt(i) == '(') {
                arbol(nodos, principal && primera);   // solo la primera variante sigue la línea principal
                primera = false;
                saltarEspacios();
            }
            if (i < texto.length() && texto.charAt(i) == ')') {
                i++;
            }
        }

        /** Las propiedades de un nodo: CLAVE[valor][valor]... */
        private Map<String, List<String>> propiedades() {
            Map<String, List<String>> nodo = new LinkedHashMap<>();
            while (true) {
                saltarEspacios();
                int inicio = i;
                while (i < texto.length() && Character.isLetter(texto.charAt(i))) {
                    i++;
                }
                if (inicio == i) {
                    return nodo;   // no hay más propiedades (viene ";", "(" o ")")
                }
                // Solo cuentan las mayúsculas: la forma antigua "FileFormat" equivale a "FF"
                String clave = texto.substring(inicio, i).replaceAll("[a-z]", "");
                saltarEspacios();
                while (i < texto.length() && texto.charAt(i) == '[') {
                    nodo.computeIfAbsent(clave, k -> new ArrayList<>()).add(valor());
                    saltarEspacios();
                }
            }
        }

        /** Un valor entre corchetes; "\" escapa el carácter siguiente. */
        private String valor() {
            i++;   // "["
            StringBuilder sb = new StringBuilder();
            while (i < texto.length() && texto.charAt(i) != ']') {
                if (texto.charAt(i) == '\\' && i + 1 < texto.length()) {
                    i++;
                }
                sb.append(texto.charAt(i));
                i++;
            }
            i++;   // "]"
            return sb.toString();
        }

        private void saltarEspacios() {
            while (i < texto.length() && Character.isWhitespace(texto.charAt(i))) {
                i++;
            }
        }
    }

    /** "dd" → (3, 3). */
    private static Point punto(String c, int tamano) {
        if (c.length() != 2) {
            throw new IllegalArgumentException("Casilla SGF no válida: [" + c + "]");
        }
        int x = c.charAt(0) - 'a';
        int y = c.charAt(1) - 'a';
        if (x < 0 || y < 0 || x >= tamano || y >= tamano) {
            throw new IllegalArgumentException("Casilla fuera del tablero: [" + c + "]");
        }
        return new Point(x, y);
    }

    private static String casilla(Point p) {
        return "" + (char) ('a' + p.getX()) + (char) ('a' + p.getY());
    }

    /** En un valor SGF, "]" y "\" van precedidos de "\". */
    private static String escapar(String texto) {
        return texto.replace("\\", "\\\\").replace("]", "\\]");
    }

    private static String primero(Map<String, List<String>> nodo, String clave) {
        String valor = nodo.containsKey(clave) ? nodo.get(clave).get(0).trim() : "";
        return valor.replaceAll("[|;,\\r\\n]", " ");   // que no rompa el protocolo si se reenvía
    }

    private static LocalDateTime leerFecha(Map<String, List<String>> raiz) {
        if (raiz.containsKey("DT")) {
            String dt = raiz.get("DT").get(0);
            try {
                return LocalDate.parse(dt.substring(0, Math.min(10, dt.length()))).atStartOfDay();
            } catch (DateTimeParseException e) {
                // fecha en otro formato: se usa la de hoy
            }
        }
        return LocalDate.now().atStartOfDay();
    }

    private static int entero(String valor, String clave) {
        try {
            return Integer.parseInt(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(clave + " no es un número: " + valor);
        }
    }

    private static double decimal(String valor) {
        try {
            return Double.parseDouble(valor.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
