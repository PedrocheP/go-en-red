package es.uclm.go.server;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Limita cuántas veces puede ocurrir algo en un tiempo: por ejemplo, 5 contraseñas
 * incorrectas por minuto desde una misma dirección, o 5 mensajes de chat cada 3 segundos
 * por jugador. Para cada clave (la dirección, el nombre...) recuerda cuándo ocurrieron las
 * últimas veces y olvida las que ya han salido de la ventana de tiempo.
 * Se puede usar desde varios hilos a la vez.
 */
final class LimiteDeFrecuencia {

    // Constantes
    /** Con más claves que estas guardadas, se hace limpieza de las que ya no tienen nada apuntado. */
    private static final int CLAVES_ANTES_DE_LIMPIAR = 1000;

    // Atributos
    private final int maximo;
    private final long ventanaMs;
    private final LongSupplier reloj;
    private final Map<String, Deque<Long>> momentos = new HashMap<>();

    // Constructores
    /**
     * @param maximo    cuántas veces se permite dentro de la ventana
     * @param ventanaMs cuánto dura la ventana, en milisegundos
     */
    LimiteDeFrecuencia(int maximo, long ventanaMs) {
        this(maximo, ventanaMs, System::currentTimeMillis);
    }

    /**
     * Igual que el anterior, pero eligiendo de dónde sale la hora (los tests usan un reloj falso).
     *
     * @param reloj da la hora actual en milisegundos
     */
    LimiteDeFrecuencia(int maximo, long ventanaMs, LongSupplier reloj) {
        this.maximo = maximo;
        this.ventanaMs = ventanaMs;
        this.reloj = reloj;
    }

    // Metodos
    /**
     * @param clave a quién se le aplica el límite
     * @return true si todavía no ha llegado al máximo dentro de la ventana
     */
    synchronized boolean permitido(String clave) {
        Deque<Long> suyos = momentos.get(clave);
        if (suyos == null) {
            return true;
        }
        olvidarAntiguos(suyos);
        if (suyos.isEmpty()) {
            momentos.remove(clave);
            return true;
        }
        return suyos.size() < maximo;
    }

    /**
     * Apunta que ha ocurrido una vez más.
     *
     * @param clave a quién se le apunta
     */
    synchronized void apuntar(String clave) {
        if (momentos.size() >= CLAVES_ANTES_DE_LIMPIAR) {
            limpiar();
        }
        Deque<Long> suyos = momentos.computeIfAbsent(clave, c -> new ArrayDeque<>());
        olvidarAntiguos(suyos);
        suyos.addLast(reloj.getAsLong());
    }

    /**
     * Si está permitido, lo apunta. Es lo mismo que permitido() y apuntar() seguidos.
     *
     * @param clave a quién se le aplica
     * @return true si estaba permitido (y ya está apuntado)
     */
    synchronized boolean intentar(String clave) {
        if (!permitido(clave)) {
            return false;
        }
        apuntar(clave);
        return true;
    }

    /**
     * Olvida todo lo apuntado a una clave (por ejemplo, cuando el jugador se desconecta).
     *
     * @param clave a quién olvidar
     */
    synchronized void olvidar(String clave) {
        momentos.remove(clave);
    }

    /** Quita los momentos que ya han salido de la ventana. */
    private void olvidarAntiguos(Deque<Long> suyos) {
        long limite = reloj.getAsLong() - ventanaMs;
        while (!suyos.isEmpty() && suyos.peekFirst() <= limite) {
            suyos.removeFirst();
        }
    }

    /** Quita las claves a las que ya no les queda nada apuntado dentro de la ventana. */
    private void limpiar() {
        momentos.values().forEach(this::olvidarAntiguos);
        momentos.values().removeIf(Deque::isEmpty);
    }

    // Getters
    /** @return cuántas claves tienen algo apuntado (para los tests) */
    synchronized int getClaves() {
        return momentos.size();
    }
}
