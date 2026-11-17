package es.uclm.go.common.protocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Constantes y utilidades del protocolo de red, compartidas por el cliente y el servidor.
 * Cada mensaje es una línea de texto con los campos separados por {@link #SEPARADOR};
 * las listas separan sus elementos con {@link #SEPARADOR_LISTA} y los datos de cada
 * elemento con {@link #SEPARADOR_ELEMENTO}.
 */
public final class Protocol {

    /** Comandos del protocolo. Algunos se usan en los dos sentidos (CHAT, STATS, RANKING, PING, PONG, HELLO). */
    public enum Comando {
        // Cliente -> servidor
        LOGIN, CREATE, JOIN, WATCH, LEAVE, MOVE, PASS, RESIGN, MARK, ACCEPT, RESUME, BYE,
        /** Aceptar el reto de otro jugador (lleva su nombre). */
        CHALLENGE_ACCEPT,
        /** Apuntarse a la partida rápida (el servidor busca rival) y dejar de buscar. */
        QUICK, QUICK_CANCEL,
        // Servidor -> cliente
        LOGIN_OK, LOGIN_ERROR, PLAYERS, GAMES, START, MOVED, PASSED, INVALID, SCORING, DEAD,
        ACCEPTED, RESUMED, GAME_OVER, INFO, ERROR, CLOCK, AWAY, BACK,
        /** Se ha deshecho la última jugada (lleva su color): todos vuelven a la posición anterior. */
        UNDONE,
        // En los dos sentidos
        /**
         * Retar a un jugador a una partida. El cliente envía el nombre del rival y las opciones
         * (como CREATE); el retado lo recibe con el nombre de quien le reta en su lugar.
         */
        CHALLENGE,
        /** Rechazar un reto (lleva el nombre de quien retó); el retador lo recibe con el nombre de quien lo rechaza. */
        CHALLENGE_DECLINE,
        /**
         * Pedir deshacer la última jugada propia. El rival lo recibe con el color de quien lo pide
         * y lo concede enviando UNDO también; si juega o envía UNDO_DECLINE, queda rechazado.
         */
        UNDO,
        /** Negarse a deshacer; quien lo pidió recibe UNDO_DECLINE. */
        UNDO_DECLINE,
        /** Pedir la revancha; el rival la recibe con el nombre de quien la pide y la acepta enviándola también. */
        REMATCH,
        CHAT, STATS, RANKING, HISTORY, REPLAY, PING, PONG,
        /** El saludo: lo primero que envía el cliente y lo primero que contesta el servidor. */
        HELLO
    }

    // Constantes
    public static final String SEPARADOR = "|";
    public static final String SEPARADOR_LISTA = ";";
    public static final String SEPARADOR_ELEMENTO = ",";

    /**
     * Versión del protocolo. El cliente la envía nada más conectar ({@code HELLO|2}) y el servidor
     * contesta con la suya y con lo que sabe hacer ({@code HELLO|2|capacidades}). Hay que subirla
     * cada vez que un cambio deje de entenderse con los programas anteriores. La versión 1 es la
     * de la entrega de la práctica, que no saludaba.
     */
    public static final int VERSION = 2;
    /** Capacidad: partidas con límite de tiempo (campos de tiempo en CREATE y START, y mensaje CLOCK). */
    public static final String CAPACIDAD_RELOJ = "RELOJ";
    /**
     * Capacidad: si a un jugador se le corta la conexión en mitad de una partida, no pierde al
     * instante. El rival recibe AWAY y, si vuelve a entrar antes de PLAZO_RECONEXION_S, sigue
     * jugando (recibe START y todas las jugadas) y el rival recibe BACK.
     */
    public static final String CAPACIDAD_RECONEXION = "RECONEXION";
    /**
     * Capacidad: al terminar una partida, cualquiera de los dos puede pedir la revancha con REMATCH.
     * Si el otro también la envía, empieza otra partida igual con los colores cambiados.
     */
    public static final String CAPACIDAD_REVANCHA = "REVANCHA";
    /** Capacidad: partidas con hándicap (un campo más en CREATE, START, GAMES y REPLAY). */
    public static final String CAPACIDAD_HANDICAP = "HANDICAP";
    /** Capacidad: retar a un jugador concreto (CHALLENGE, CHALLENGE_ACCEPT y CHALLENGE_DECLINE). */
    public static final String CAPACIDAD_RETO = "RETO";
    /** Capacidad: partida rápida, con rival de Elo parecido buscado por el servidor (QUICK y QUICK_CANCEL). */
    public static final String CAPACIDAD_PARTIDA_RAPIDA = "RAPIDA";
    /** Capacidad: pedir deshacer la última jugada (UNDO, UNDO_DECLINE y UNDONE). */
    public static final String CAPACIDAD_DESHACER = "DESHACER";
    /** Komi de las partidas rápidas. */
    public static final double KOMI_PARTIDA_RAPIDA = 7.5;
    /** Segundos que se espera a un jugador desconectado antes de darle la partida por perdida. */
    public static final int PLAZO_RECONEXION_S = 60;
    /** Límites del tiempo que se puede pedir en CREATE. */
    public static final int TIEMPO_PRINCIPAL_MAXIMO_S = 3 * 60 * 60;
    public static final int BYOYOMI_MAXIMO_S = 5 * 60;
    public static final int PERIODOS_MAXIMOS = 20;
    /**
     * Lo opcional que admite este servidor, para que un cliente sepa qué puede usar sin tener
     * que subir la versión. Se irá llenando (reconexión, revancha...).
     */
    public static final List<String> CAPACIDADES = List.of(CAPACIDAD_RELOJ, CAPACIDAD_RECONEXION, CAPACIDAD_REVANCHA,
            CAPACIDAD_HANDICAP, CAPACIDAD_RETO, CAPACIDAD_PARTIDA_RAPIDA, CAPACIDAD_DESHACER);

    public static final int PUERTO_POR_DEFECTO = 5000;
    public static final int LONGITUD_MAXIMA_NOMBRE = 20;
    /** Caracteres que puede tener como mucho un mensaje de chat. */
    public static final int LONGITUD_MAXIMA_CHAT = 500;
    /** Partidas mínimas para aparecer en el ranking (lo aplica el servidor y lo indica el cliente). */
    public static final int MINIMO_PARTIDAS_RANKING = 5;
    /** Partidas que se muestran como mucho en un historial (las más recientes). */
    public static final int MAXIMO_HISTORIAL = 50;

    /** Cada cuánto envía PING el cliente, para que el servidor sepa que sigue ahí. */
    public static final int INTERVALO_PING_MS = 10_000;
    /**
     * Si en este tiempo no llega nada por un socket (ni siquiera PING o PONG), se da la
     * conexión por perdida. Es el triple del intervalo: hace falta perder tres latidos seguidos.
     */
    public static final int TIEMPO_SIN_NOTICIAS_MS = 3 * INTERVALO_PING_MS;

    /** Color pedido en CREATE cuando se quiere que el servidor lo sortee. */
    public static final String COLOR_AZAR = "AZAR";
    /** Papel recibido en START por quien solo mira la partida. */
    public static final String ROL_ESPECTADOR = "ESPECTADOR";

    /** Estados de un jugador en la lista PLAYERS. */
    public static final String ESTADO_SALA = "SALA";
    public static final String ESTADO_JUGANDO = "JUGANDO";
    public static final String ESTADO_MIRANDO = "MIRANDO";

    /** Estados de una partida en la lista GAMES. */
    public static final String PARTIDA_ESPERANDO = "ESPERANDO";
    public static final String PARTIDA_JUGANDO = "JUGANDO";
    public static final String PARTIDA_RECUENTO = "RECUENTO";

    /** Motivos de fin de partida en GAME_OVER (los mismos que el ENUM de la BBDD). */
    public static final String MOTIVO_PUNTOS = "PUNTOS";
    public static final String MOTIVO_ABANDONO = "ABANDONO";
    public static final String MOTIVO_TIEMPO = "TIEMPO";
    public static final String MOTIVO_DESCONEXION = "DESCONEXION";

    /** Letras (con ñ y tildes), números y guion bajo, de 1 a LONGITUD_MAXIMA_NOMBRE caracteres. */
    private static final Pattern NOMBRE_VALIDO =
            Pattern.compile("[\\p{L}\\p{N}_]{1," + LONGITUD_MAXIMA_NOMBRE + "}");

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private Protocol() {
    }

    // Metodos
    /**
     * Comprueba si un nombre de jugador es válido.
     *
     * @param nombre el nombre a comprobar
     * @return true si tiene de 1 a 20 caracteres y solo letras, números o '_'
     */
    public static boolean esNombreValido(String nombre) {
        return nombre != null && NOMBRE_VALIDO.matcher(nombre).matches();
    }

    /**
     * Escribe un número decimal siempre con punto y un decimal (por ejemplo "7.5"),
     * sea cual sea el idioma del sistema.
     *
     * @param valor el número a escribir
     * @return el número como texto
     */
    public static String formatearDecimal(double valor) {
        return String.format(Locale.ROOT, "%.1f", valor);
    }

    /**
     * Une una lista de elementos en un solo campo del protocolo.
     * Por ejemplo, [[1, ana, luis], [2, eva, ""]] da "1,ana,luis;2,eva,".
     *
     * @param elementos los elementos; cada uno es una lista con sus datos
     * @return el texto del campo (vacío si no hay elementos)
     * @throws IllegalArgumentException si algún dato contiene un separador o un salto de línea
     */
    public static String unirLista(List<List<String>> elementos) {
        List<String> textos = new ArrayList<>();
        for (List<String> elemento : elementos) {
            if (elemento.isEmpty()) {
                throw new IllegalArgumentException("Un elemento de la lista no tiene datos.");
            }
            for (String dato : elemento) {
                comprobarDato(dato);
            }
            textos.add(String.join(SEPARADOR_ELEMENTO, elemento));
        }
        return String.join(SEPARADOR_LISTA, textos);
    }

    /**
     * Separa un campo del protocolo en sus elementos (lo contrario de {@link #unirLista}).
     * Conserva los datos vacíos, como el de un jugador que aún no existe.
     *
     * @param texto el campo recibido
     * @return los elementos con sus datos (lista vacía si el texto está vacío)
     */
    public static List<List<String>> separarLista(String texto) {
        List<List<String>> elementos = new ArrayList<>();
        if (texto.isEmpty()) {
            return elementos;
        }
        for (String elemento : texto.split(Pattern.quote(SEPARADOR_LISTA), -1)) {
            String[] datos = elemento.split(Pattern.quote(SEPARADOR_ELEMENTO), -1);
            elementos.add(List.copyOf(Arrays.asList(datos)));
        }
        return elementos;
    }

    /** Lanza una excepción si el dato no puede ir dentro de una lista. */
    private static void comprobarDato(String dato) {
        if (dato.contains(SEPARADOR) || dato.contains(SEPARADOR_LISTA)
                || dato.contains(SEPARADOR_ELEMENTO) || dato.contains("\n") || dato.contains("\r")) {
            throw new IllegalArgumentException("Dato no válido en una lista: \"" + dato + "\"");
        }
    }
}
