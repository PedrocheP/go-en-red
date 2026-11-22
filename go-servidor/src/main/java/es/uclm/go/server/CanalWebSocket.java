package es.uclm.go.server;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Canal de líneas sobre un WebSocket (RFC 6455): el del navegador. Cada línea del protocolo va en
 * un mensaje de texto, sin el salto final; el protocolo es el mismo que por TCP.
 * <p>
 * Lo que llega del cliente:
 * <ul>
 *   <li>solo mensajes de texto, en UTF-8 válido; un mensaje binario cierra con 1003 y un texto
 *       que no es UTF-8, con 1007;</li>
 *   <li>siempre con máscara (si no, cierre 1002, como cualquier otra trama mal hecha);</li>
 *   <li>en una trama o en varios fragmentos (un carácter puede quedar partido entre dos), con
 *       pings por medio si hace falta;</li>
 *   <li>como mucho {@link #MAXIMO_MENSAJE_BYTES} bytes por mensaje y, ya en texto, la longitud
 *       máxima de línea; si no, cierre 1009. El tamaño se mira en la cabecera de la trama, antes
 *       de leer los datos: nadie puede hacer que el servidor guarde un mensaje enorme.</li>
 * </ul>
 * Lo que envía el servidor: una línea, una trama de texto sin máscara. A un ping se contesta con
 * un pong y a un cierre con otro cierre (y la conexión termina). El servidor no envía pings
 * propios: el protocolo ya tiene PING/PONG y un tiempo sin noticias.
 * <p>
 * El pong y el cierre los pide el hilo lector, pero los escribe el escritor (ver
 * {@link CanalLineas}): el canal los guarda y avisa al escritor. Si llegan varios pings antes
 * de contestar, se contesta solo al último (lo permite el RFC); así no se acumulan.
 */
final class CanalWebSocket implements CanalLineas {

    // Constantes
    /** Lo más que puede ocupar un mensaje del cliente, sumando sus fragmentos. */
    static final int MAXIMO_MENSAJE_BYTES = 16 * 1024;
    /** Cierre normal. */
    static final int CIERRE_NORMAL = 1000;
    /** Cierre por una trama mal hecha. */
    static final int CIERRE_PROTOCOLO = 1002;
    /** Cierre por un tipo de mensaje que no se admite (los binarios). */
    static final int CIERRE_NO_ADMITIDO = 1003;
    /** Cierre por un texto que no es UTF-8 válido. */
    static final int CIERRE_TEXTO_INVALIDO = 1007;
    /** Cierre por un mensaje demasiado grande. */
    static final int CIERRE_DEMASIADO_GRANDE = 1009;

    /** Cierre porque el servidor no puede atender ahora (lleno): «inténtalo más tarde». */
    static final int CIERRE_REINTENTAR = 1013;

    private static final int OP_CONTINUACION = 0x0;
    private static final int OP_TEXTO = 0x1;
    private static final int OP_BINARIO = 0x2;
    private static final int OP_CIERRE = 0x8;
    private static final int OP_PING = 0x9;
    private static final int OP_PONG = 0xA;
    private static final int BIT_FIN = 0x80;
    private static final int BITS_RESERVADOS = 0x70;
    private static final int BITS_OPERACION = 0x0F;
    private static final int BIT_MASCARA = 0x80;
    private static final int BITS_LONGITUD = 0x7F;
    /** Lo más que lleva una trama de control (ping, pong, cierre), por el RFC. */
    private static final int MAXIMO_CONTROL = 125;
    /** Longitud de 7 bits que indica que detrás van 16 bits con la de verdad. */
    private static final int LONGITUD_16 = 126;
    /** Longitud de 7 bits que indica que detrás van 64 bits con la de verdad. */
    private static final int LONGITUD_64 = 127;
    private static final int MAXIMO_16 = 0xFFFF;
    private static final int BYTES_MASCARA = 4;
    private static final int BYTES_64 = 8;
    private static final int BITS_BYTE = 8;
    private static final int BYTE = 0xFF;
    private static final int BYTES_CODIGO = 2;
    /** Códigos de cierre que puede enviar un cliente (RFC 6455, 7.4, y el registro de IANA). */
    private static final int CODIGO_PRIVADO_DESDE = 3000;
    private static final int CODIGO_PRIVADO_HASTA = 4999;
    private static final int CODIGO_RESERVADO_DESDE = 1004;
    private static final int CODIGO_RESERVADO_HASTA = 1006;
    private static final int CODIGO_REGISTRADO_HASTA = 1014;

    // Atributos
    private final InputStream entrada;
    private final OutputStream salida;
    private final Closeable conexion;
    private final String direccion;
    private final String origen;
    private final int longitudMaxima;
    /** El último ping sin contestar (lo deja el lector, lo recoge el escritor). */
    private final AtomicReference<byte[]> pongPendiente = new AtomicReference<>();
    /** Lo que llevará el cierre (lo deja el lector una sola vez; null si no hay que cerrar). */
    private final AtomicReference<byte[]> cuerpoCierre = new AtomicReference<>();
    /** El cierre se ha pedido y todavía no ha salido del todo (con vaciar incluido). */
    private volatile boolean cierrePendiente;
    private volatile Runnable aviso = () -> { };
    /** Los fragmentos del mensaje que se está recibiendo (solo los usa el lector). */
    private final ByteArrayOutputStream mensaje = new ByteArrayOutputStream();
    // Cada uno lo usa un solo hilo; volatile para no depender de que el canal pase de un hilo a otro
    private volatile boolean fragmentado;     // hay un mensaje a medias (solo lo usa el lector)
    private volatile boolean cierreEnviado;   // tras el cierre no se envía nada más (solo el escritor)

    // Constructores
    /**
     * Prepara el canal sobre una conexión a la que ya se ha contestado el saludo (el 101).
     *
     * @param entrada        lo que envía el cliente (el mismo flujo con búfer que leyó la petición
     *                       HTTP: puede tener ya bytes de la primera trama)
     * @param salida         hacia el cliente (mejor con búfer: {@link #vaciar()} lo envía)
     * @param conexion       lo que se cierra al terminar (el socket)
     * @param direccion      la IP del jugador (la de verdad, aunque llegue a través del proxy)
     * @param origen         cómo se llama la conexión en los nombres de los hilos y los registros
     * @param longitudMaxima caracteres que puede tener como mucho un mensaje recibido
     */
    CanalWebSocket(InputStream entrada, OutputStream salida, Closeable conexion, String direccion,
                   String origen, int longitudMaxima) {
        this.entrada = entrada;
        this.salida = salida;
        this.conexion = conexion;
        this.direccion = direccion;
        this.origen = origen;
        this.longitudMaxima = longitudMaxima;
    }

    // Metodos
    @Override
    public String leerLinea() throws IOException {
        while (true) {
            int primero = entrada.read();
            if (primero < 0) {
                if (fragmentado) {
                    throw new EOFException("La conexión se ha cortado a mitad de un mensaje.");
                }
                return null;   // se ha cortado sin cerrar el WebSocket: como un socket que se cierra
            }
            int segundo = leerByte();
            boolean fin = (primero & BIT_FIN) != 0;
            int operacion = primero & BITS_OPERACION;
            if ((primero & BITS_RESERVADOS) != 0) {
                throw fallo(CIERRE_PROTOCOLO, "Bits reservados en la trama.");
            }
            if ((segundo & BIT_MASCARA) == 0) {
                throw fallo(CIERRE_PROTOCOLO, "Trama del cliente sin máscara.");
            }
            long longitud = leerLongitud(segundo & BITS_LONGITUD);
            if (operacion >= OP_CIERRE) {
                if (!atenderControl(operacion, fin, longitud)) {
                    return null;   // el cliente ha cerrado el WebSocket
                }
                continue;
            }
            String texto = recibirDatos(operacion, fin, longitud);
            if (texto != null) {
                return texto;
            }
        }
    }

    /**
     * Una trama de control: ping (se pide el pong), pong (nada) o cierre (se pide la respuesta).
     *
     * @return false si es un cierre (se acaba la conexión)
     */
    private boolean atenderControl(int operacion, boolean fin, long longitud) throws IOException {
        if (operacion > OP_PONG) {
            throw fallo(CIERRE_PROTOCOLO, "Tipo de trama desconocido.");
        }
        if (!fin || longitud > MAXIMO_CONTROL) {
            throw fallo(CIERRE_PROTOCOLO, "Trama de control partida o demasiado larga.");
        }
        byte[] datos = leerDatos((int) longitud);
        if (operacion == OP_PING) {
            if (pongPendiente.getAndSet(datos) == null) {
                aviso.run();   // si ya había uno pendiente, el escritor ya está avisado
            }
            return true;
        }
        if (operacion == OP_CIERRE) {
            contestarCierre(datos);
            return false;
        }
        return true;   // un pong: no pedimos pings, así que no hay nada que hacer
    }

    /**
     * Un trozo de un mensaje de texto (el primero o una continuación).
     *
     * @return el mensaje, si este era su último trozo; null si faltan más
     */
    private String recibirDatos(int operacion, boolean fin, long longitud) throws IOException {
        if (operacion == OP_BINARIO) {
            throw fallo(CIERRE_NO_ADMITIDO, "Solo se admiten mensajes de texto.");
        }
        if (operacion == OP_TEXTO && fragmentado) {
            throw fallo(CIERRE_PROTOCOLO, "Mensaje nuevo sin acabar el anterior.");
        }
        if (operacion == OP_CONTINUACION && !fragmentado) {
            throw fallo(CIERRE_PROTOCOLO, "Continuación sin mensaje.");
        }
        if (operacion != OP_TEXTO && operacion != OP_CONTINUACION) {
            throw fallo(CIERRE_PROTOCOLO, "Tipo de trama desconocido.");
        }
        // Restando, y no sumando: con una longitud de casi 2^63 la suma se desbordaría y parecería pequeña
        if (longitud > MAXIMO_MENSAJE_BYTES - mensaje.size()) {
            throw fallo(CIERRE_DEMASIADO_GRANDE, "Mensaje de más de " + MAXIMO_MENSAJE_BYTES + " bytes.");
        }
        mensaje.writeBytes(leerDatos((int) longitud));
        fragmentado = !fin;
        if (!fin) {
            return null;
        }
        byte[] bytes = mensaje.toByteArray();
        mensaje.reset();
        String texto = decodificar(bytes);
        if (texto == null) {
            throw fallo(CIERRE_TEXTO_INVALIDO, "El mensaje no es UTF-8 válido.");
        }
        if (texto.length() > longitudMaxima) {
            throw fallo(CIERRE_DEMASIADO_GRANDE, "Mensaje de más de " + longitudMaxima + " caracteres.");
        }
        return texto;
    }

    /** El cliente cierra: se comprueba su código y se pide al escritor que conteste con el mismo. */
    private void contestarCierre(byte[] datos) throws IOException {
        if (datos.length == 0) {
            pedirCierre(new byte[0]);   // sin código: se contesta igual, sin código
            return;
        }
        if (datos.length < BYTES_CODIGO) {
            throw fallo(CIERRE_PROTOCOLO, "Cierre con un código incompleto.");
        }
        int codigo = (datos[0] & BYTE) << BITS_BYTE | datos[1] & BYTE;
        if (!codigoValido(codigo)) {
            throw fallo(CIERRE_PROTOCOLO, "Código de cierre no válido.");
        }
        byte[] motivo = new byte[datos.length - BYTES_CODIGO];
        System.arraycopy(datos, BYTES_CODIGO, motivo, 0, motivo.length);
        if (decodificar(motivo) == null) {
            throw fallo(CIERRE_TEXTO_INVALIDO, "El motivo del cierre no es UTF-8 válido.");
        }
        pedirCierre(cuerpoDeCierre(codigo, ""));
    }

    /** @return si un cliente puede cerrar con ese código (los reservados no se envían nunca) */
    static boolean codigoValido(int codigo) {
        if (codigo >= CODIGO_PRIVADO_DESDE && codigo <= CODIGO_PRIVADO_HASTA) {
            return true;
        }
        return codigo >= CIERRE_NORMAL && codigo <= CODIGO_REGISTRADO_HASTA
                && (codigo < CODIGO_RESERVADO_DESDE || codigo > CODIGO_RESERVADO_HASTA);
    }

    /**
     * El cliente ha enviado algo que no se admite: se pide al escritor el cierre con su código y se
     * devuelve el error para que el lector termine.
     */
    private IOException fallo(int codigo, String motivo) {
        pedirCierre(cuerpoDeCierre(codigo, motivo));
        return new IOException("WebSocket cerrado con " + codigo + ": " + motivo);
    }

    /** Deja el cierre para el escritor (solo el primero cuenta) y le avisa. */
    private void pedirCierre(byte[] cuerpo) {
        if (cuerpoCierre.compareAndSet(null, cuerpo)) {
            cierrePendiente = true;
            aviso.run();
        }
    }

    /**
     * Lo que va dentro de una trama de cierre: el código en dos bytes y el motivo en UTF-8. Si el
     * motivo no cabe en los 125 bytes de una trama de control, va solo el código.
     */
    static byte[] cuerpoDeCierre(int codigo, String motivo) {
        byte[] texto = motivo.getBytes(StandardCharsets.UTF_8);
        if (texto.length > MAXIMO_CONTROL - BYTES_CODIGO) {
            texto = new byte[0];
        }
        byte[] cuerpo = new byte[BYTES_CODIGO + texto.length];
        cuerpo[0] = (byte) (codigo >> BITS_BYTE);
        cuerpo[1] = (byte) codigo;
        System.arraycopy(texto, 0, cuerpo, BYTES_CODIGO, texto.length);
        return cuerpo;
    }

    /** La longitud de los datos: en los 7 bits de la cabecera o en los 2 u 8 bytes que siguen. */
    private long leerLongitud(int corta) throws IOException {
        if (corta < LONGITUD_16) {
            return corta;
        }
        int bytes = corta == LONGITUD_16 ? 2 : BYTES_64;
        long longitud = 0;
        for (int i = 0; i < bytes; i++) {
            longitud = longitud << BITS_BYTE | leerByte();
        }
        if (longitud < 0) {
            throw fallo(CIERRE_PROTOCOLO, "Longitud de trama imposible.");   // el bit alto debe ir a 0
        }
        return longitud;
    }

    /** Lee la máscara y los datos de la trama, y les quita la máscara. */
    private byte[] leerDatos(int longitud) throws IOException {
        byte[] mascara = leerExactos(BYTES_MASCARA);
        byte[] datos = leerExactos(longitud);
        for (int i = 0; i < datos.length; i++) {
            datos[i] ^= mascara[i % BYTES_MASCARA];
        }
        return datos;
    }

    private byte[] leerExactos(int cuantos) throws IOException {
        byte[] datos = entrada.readNBytes(cuantos);
        if (datos.length < cuantos) {
            throw new EOFException("La conexión se ha cortado a mitad de una trama.");
        }
        return datos;
    }

    private int leerByte() throws IOException {
        int b = entrada.read();
        if (b < 0) {
            throw new EOFException("La conexión se ha cortado a mitad de una trama.");
        }
        return b;
    }

    /** @return el texto, o null si los bytes no son UTF-8 válido */
    private static String decodificar(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    @Override
    public void escribirLinea(String linea) throws IOException {
        if (!cierreEnviado) {   // tras el cierre, el RFC no deja enviar más mensajes
            escribirTrama(OP_TEXTO, linea.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Una trama completa del servidor: sin máscara, con la longitud en la forma más corta. */
    private void escribirTrama(int operacion, byte[] datos) throws IOException {
        salida.write(BIT_FIN | operacion);
        if (datos.length < LONGITUD_16) {
            salida.write(datos.length);
        } else if (datos.length <= MAXIMO_16) {
            salida.write(LONGITUD_16);
            salida.write(datos.length >> BITS_BYTE);
            salida.write(datos.length);
        } else {
            salida.write(LONGITUD_64);
            long longitud = datos.length;
            for (int i = BYTES_64 - 1; i >= 0; i--) {
                salida.write((int) (longitud >> (BITS_BYTE * i)));
            }
        }
        salida.write(datos);
    }

    @Override
    public void vaciar() throws IOException {
        salida.flush();
    }

    @Override
    public void cerrar() {
        try {
            conexion.close();
        } catch (IOException e) {
            // ya estaba cerrada: no hay nada más que hacer
        }
    }

    @Override
    public void setAvisoAlEscritor(Runnable aviso) {
        this.aviso = aviso;
    }

    /**
     * Envía el pong pendiente y, si se ha pedido, el cierre. El cierre sale ya (con vaciar): en
     * cuanto deja de estar pendiente, el lector puede cerrar la conexión.
     */
    @Override
    public void atenderEncargos() throws IOException {
        byte[] pong = pongPendiente.getAndSet(null);
        if (pong != null && !cierreEnviado) {
            escribirTrama(OP_PONG, pong);
        }
        byte[] cuerpo = cuerpoCierre.get();
        if (cuerpo != null && !cierreEnviado) {
            escribirTrama(OP_CIERRE, cuerpo);
            salida.flush();
            cierreEnviado = true;
            cierrePendiente = false;
        }
    }

    /**
     * Pide el cierre normal (1000), salvo que ya se haya pedido otro (el del cliente o uno por un
     * fallo): así el navegador sabe que el servidor ha terminado, y no que se ha cortado la red.
     */
    @Override
    public void despedirse() {
        pedirCierre(cuerpoDeCierre(CIERRE_NORMAL, ""));
    }

    @Override
    public void despedirse(int codigo) {
        pedirCierre(cuerpoDeCierre(codigo, ""));
    }

    @Override
    public boolean quedanEncargos() {
        return cierrePendiente;
    }

    // Getters
    @Override
    public String getDireccion() {
        return direccion;
    }

    @Override
    public String getOrigen() {
        return origen;
    }
}
