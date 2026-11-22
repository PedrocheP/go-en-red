package es.uclm.go.server;

import java.io.IOException;

/**
 * Por dónde habla un {@link ClientHandler} con su cliente: un canal que lleva líneas de texto
 * del protocolo, sin saber de qué está hecho por debajo. Hoy hay un socket TCP
 * ({@link CanalSocket}, el del programa de escritorio) y habrá un WebSocket (el del navegador):
 * así la {@link Sala} no cambia, porque un jugador web es un ClientHandler más.
 * <p>
 * Quién llama a cada método importa, porque no hay cerrojos aquí:
 * <ul>
 *   <li>{@link #leerLinea()} solo lo llama el hilo lector del ClientHandler;</li>
 *   <li>{@link #escribirLinea(String)}, {@link #vaciar()} y {@link #atenderEncargos()} solo los
 *       llama el hilo escritor;</li>
 *   <li>{@link #cerrar()} lo puede llamar cualquiera, también con el cerrojo de la Sala cogido:
 *       tiene que ser rápido y no esperar a la red.</li>
 * </ul>
 * El tiempo de espera lo pone quien crea el canal (en el socket, con {@code setSoTimeout}):
 * si el cliente se queda callado demasiado tiempo, {@link #leerLinea()} falla.
 * <p>
 * Algunos canales necesitan enviar cosas por su cuenta, fuera del protocolo: el WebSocket
 * contesta a un ping con un pong y a un cierre con otro cierre. Lo pide el hilo lector (que es
 * quien los recibe), pero solo el escritor puede escribir; para eso el canal guarda lo que haya
 * que enviar y llama al aviso de {@link #setAvisoAlEscritor(Runnable)}: el ClientHandler mete una
 * marca en su cola y, al llegarle, el escritor llama a {@link #atenderEncargos()}.
 */
public interface CanalLineas {

    // Metodos
    /**
     * Lee el siguiente mensaje del cliente. Se queda esperando hasta que llega entero.
     *
     * @return la línea, sin salto final, o null si el cliente ha terminado la conexión
     * @throws IOException si se corta la conexión, el cliente lleva demasiado tiempo callado
     *                     o envía algo que no se admite (una línea demasiado larga...)
     */
    String leerLinea() throws IOException;

    /**
     * Prepara una línea para enviarla. Puede quedarse en un búfer hasta {@link #vaciar()}.
     *
     * @param linea la línea, sin salto final
     * @throws IOException si se ha cortado la conexión
     */
    void escribirLinea(String linea) throws IOException;

    /**
     * Envía de verdad lo que haya en el búfer.
     *
     * @throws IOException si se ha cortado la conexión
     */
    void vaciar() throws IOException;

    /** Cierra la conexión: lo que esté esperando en {@link #leerLinea()} falla. Se puede repetir. */
    void cerrar();

    /**
     * Le da al canal la forma de pedir turno al hilo escritor para enviar algo por su cuenta.
     * El ClientHandler lo llama una vez, antes de arrancar sus hilos. Los canales que no
     * envían nada por su cuenta (como {@link CanalSocket}) no necesitan guardarlo.
     *
     * @param aviso al llamarlo, el escritor llamará pronto a {@link #atenderEncargos()}; si la
     *              conexión ya está cerrada o el cliente no lee lo que se le envía, no hace nada
     */
    default void setAvisoAlEscritor(Runnable aviso) {
        // por defecto, el canal no tiene nada propio que enviar
    }

    /**
     * Escribe lo que el canal tenga pendiente de enviar por su cuenta. Solo lo llama el hilo
     * escritor, después de un aviso; después se vacía el búfer si no queda nada más en la cola.
     *
     * @throws IOException si se ha cortado la conexión
     */
    default void atenderEncargos() throws IOException {
        // por defecto, nada que enviar
    }

    /**
     * El servidor va a terminar la conexión: si el canal sabe despedirse (el WebSocket, con su
     * trama de cierre), lo deja encargado al escritor, detrás de lo que ya esté en la cola. Solo
     * lo llama el hilo lector, justo antes de esperar al escritor y cerrar.
     */
    default void despedirse() {
        // por defecto, basta con cerrar la conexión
    }

    /**
     * Como {@link #despedirse()}, pero con un código de cierre propio (el WebSocket lo envía en su
     * trama de cierre; por ejemplo 1013 «inténtalo más tarde» cuando el servidor está lleno).
     *
     * @param codigo el código de cierre del WebSocket
     */
    default void despedirse(int codigo) {
        despedirse();
    }

    /**
     * Dice si, al terminar la lectura, el canal tiene todavía algo propio que enviar (por
     * ejemplo, la respuesta a un cierre del WebSocket). Si es así, el ClientHandler espera un
     * momento a que el escritor lo envíe antes de cerrar la conexión.
     *
     * @return true si queda algo por enviar
     */
    default boolean quedanEncargos() {
        return false;
    }

    // Getters
    /** @return la dirección IP del cliente (la Sala la usa para limitar las contraseñas incorrectas) */
    String getDireccion();

    /** @return el otro extremo de la conexión, para los nombres de los hilos y los registros */
    String getOrigen();
}
