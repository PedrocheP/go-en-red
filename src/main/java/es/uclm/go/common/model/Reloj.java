package es.uclm.go.common.model;

import java.util.function.LongSupplier;

/**
 * El reloj de una partida: lleva el tiempo de los dos jugadores según un {@link ControlTiempo}.
 * Solo corre el tiempo de un jugador a la vez (el que tiene el turno) o el de ninguno
 * (antes de empezar, durante el recuento o al terminar).
 * <p>
 * No tiene hilos ni espera: cada vez que se le pregunta, mira la hora y calcula. La hora la
 * da una fuente que se le pasa al crearlo; el servidor usa la del sistema y los tests una
 * falsa que adelantan a mano, así se prueba sin esperar de verdad.
 * <p>
 * No es seguro para varios hilos: quien lo use debe sincronizarse (el servidor, con su cerrojo).
 */
public final class Reloj {

    // Atributos
    private final ControlTiempo control;
    private final LongSupplier ahoraMs;
    /** Tiempo principal que le quedaba a cada uno al empezar su turno: [0] negras, [1] blancas. */
    private final long[] principalMs = new long[2];
    /** Periodos de byo-yomi que le quedaban a cada uno al empezar su turno. */
    private final int[] periodos = new int[2];
    private final boolean[] caido = new boolean[2];
    private Piedra enMarcha = Piedra.VACIA;   // de quién corre el tiempo; VACIA = parado
    private long inicioTurnoMs;

    // Constructores
    /**
     * Crea un reloj parado, con todo el tiempo para los dos, que usa la hora del sistema.
     *
     * @param control el tiempo con el que se juega
     */
    public Reloj(ControlTiempo control) {
        this(control, () -> System.nanoTime() / 1_000_000);
    }

    /**
     * @param control el tiempo con el que se juega
     * @param ahoraMs de dónde sale la hora, en milisegundos; solo importa cuánto avanza
     */
    public Reloj(ControlTiempo control, LongSupplier ahoraMs) {
        this.control = control;
        this.ahoraMs = ahoraMs;
        for (int i = 0; i < 2; i++) {
            principalMs[i] = control.getPrincipalS() * 1000L;
            periodos[i] = control.getPeriodos();
        }
    }

    // Metodos
    /**
     * Pone en marcha el tiempo de un jugador (al empezar la partida o al reanudarla tras el
     * recuento). Si corría el del otro, se le para antes, descontándole lo gastado.
     *
     * @param color de quién empieza a correr el tiempo
     * @throws IllegalArgumentException si el color es VACIA
     */
    public void arrancar(Piedra color) {
        indice(color);   // comprueba el color
        parar();
        enMarcha = color;
        inicioTurnoMs = ahoraMs.getAsLong();
    }

    /**
     * El jugador que tiene el turno ha jugado: se le descuenta lo gastado y empieza a correr
     * el tiempo del rival. Si estaba en byo-yomi y ha jugado dentro del periodo, lo conserva entero.
     *
     * @return true si ha jugado a tiempo; false si ya se le había acabado (el reloj se para)
     * @throws IllegalStateException si el reloj está parado
     */
    public boolean pulsar() {
        if (enMarcha == Piedra.VACIA) {
            throw new IllegalStateException("El reloj está parado.");
        }
        Piedra quien = enMarcha;
        parar();
        if (caido[indice(quien)]) {
            return false;
        }
        arrancar(quien.opuesta());
        return true;
    }

    /** Para el reloj, descontando lo gastado a quien tenía el turno. Si ya estaba parado, no hace nada. */
    public void parar() {
        if (enMarcha == Piedra.VACIA) {
            return;
        }
        int i = indice(enMarcha);
        long[] estado = estadoAhora(enMarcha);
        principalMs[i] = estado[0];
        periodos[i] = (int) estado[1];
        caido[i] = estado[3] == 1;
        enMarcha = Piedra.VACIA;
    }

    /**
     * Calcula cómo está ahora mismo el tiempo de un jugador, contando lo que lleva gastado
     * si es su turno.
     *
     * @return [tiempo principal restante, periodos restantes, lo que queda del periodo actual, 1 si ha caído]
     */
    private long[] estadoAhora(Piedra color) {
        int i = indice(color);
        long byoyomiMs = control.getByoyomiS() * 1000L;
        if (caido[i]) {
            return new long[] {0, 0, 0, 1};
        }
        if (!control.tieneLimite()) {
            return new long[] {0, 0, 0, 0};
        }
        long gastado = color == enMarcha ? Math.max(0, ahoraMs.getAsLong() - inicioTurnoMs) : 0;
        if (gastado < principalMs[i]) {
            return new long[] {principalMs[i] - gastado, periodos[i], byoyomiMs, 0};
        }
        gastado -= principalMs[i];   // lo gastado ya dentro del byo-yomi
        if (periodos[i] == 0) {
            return new long[] {0, 0, 0, 1};
        }
        long perdidos = gastado / byoyomiMs;
        if (perdidos >= periodos[i]) {
            return new long[] {0, 0, 0, 1};
        }
        return new long[] {0, periodos[i] - perdidos, byoyomiMs - gastado % byoyomiMs, 0};
    }

    /**
     * Pone el reloj como dice otro reloj (el del servidor): lo usa el cliente al recibir CLOCK,
     * y a partir de ahí cuenta él solo hasta el siguiente aviso. Los datos de cada jugador son
     * los que dan getPrincipalMs, getPeriodos y getRestanteMs en el otro reloj.
     *
     * @param enMarcha de quién corre el tiempo (VACIA = parado)
     * @param negras   {tiempo principal, periodos, lo que marca el reloj} de las negras
     * @param blancas  lo mismo de las blancas
     */
    public void sincronizar(Piedra enMarcha, long[] negras, long[] blancas) {
        long ahora = ahoraMs.getAsLong();
        long byoyomiMs = control.getByoyomiS() * 1000L;
        long[][] datos = {negras, blancas};
        this.enMarcha = enMarcha;
        this.inicioTurnoMs = ahora;
        for (int i = 0; i < 2; i++) {
            principalMs[i] = Math.max(0, datos[i][0]);
            periodos[i] = (int) Math.max(0, datos[i][1]);
            caido[i] = control.tieneLimite() && principalMs[i] == 0 && (periodos[i] == 0 || datos[i][2] <= 0);
            boolean esSuTurno = enMarcha != Piedra.VACIA && indice(enMarcha) == i;
            if (esSuTurno && principalMs[i] == 0 && periodos[i] > 0 && !caido[i]) {
                // Lleva gastada parte del periodo: es como si su turno hubiera empezado un poco antes
                inicioTurnoMs = ahora - Math.max(0, byoyomiMs - datos[i][2]);
            }
        }
    }

    /** Convierte el color en la posición de las tablas. */
    private static int indice(Piedra color) {
        return switch (color) {
            case NEGRA -> 0;
            case BLANCA -> 1;
            case VACIA -> throw new IllegalArgumentException("El reloj es de negras o de blancas.");
        };
    }

    /**
     * @return cuántos milisegundos faltan para que pierda por tiempo quien tiene el turno si no
     *         juega (0 si ya ha perdido); -1 si el reloj está parado o la partida no tiene límite
     */
    public long msHastaCaer() {
        if (enMarcha == Piedra.VACIA || !control.tieneLimite()) {
            return -1;
        }
        long[] estado = estadoAhora(enMarcha);
        if (estado[3] == 1) {
            return 0;
        }
        if (estado[0] > 0) {
            return estado[0] + estado[1] * control.getByoyomiS() * 1000L;
        }
        return estado[2] + (estado[1] - 1) * control.getByoyomiS() * 1000L;
    }

    /**
     * @param color el jugador
     * @return true si se le ha acabado el tiempo (contando lo que lleva gastado en este turno)
     */
    public boolean haCaido(Piedra color) {
        return estadoAhora(color)[3] == 1;
    }

    /**
     * @param color el jugador
     * @return true si ya ha gastado el tiempo principal y juega con los periodos de byo-yomi
     */
    public boolean estaEnByoyomi(Piedra color) {
        long[] estado = estadoAhora(color);
        return control.tieneLimite() && estado[0] == 0 && estado[3] == 0;
    }

    // Getters
    /**
     * @param color el jugador
     * @return los milisegundos que marca su reloj: lo que queda del tiempo principal o, en
     *         byo-yomi, lo que queda del periodo actual (0 si ha caído o no hay límite)
     */
    public long getRestanteMs(Piedra color) {
        long[] estado = estadoAhora(color);
        return estado[0] > 0 ? estado[0] : estado[2];
    }

    /**
     * @param color el jugador
     * @return los milisegundos de tiempo principal que le quedan
     */
    public long getPrincipalMs(Piedra color) {
        return estadoAhora(color)[0];
    }

    /**
     * @param color el jugador
     * @return los periodos de byo-yomi que le quedan (contando el que esté gastando)
     */
    public int getPeriodos(Piedra color) {
        return (int) estadoAhora(color)[1];
    }

    /** @return de quién corre el tiempo ahora, o VACIA si el reloj está parado */
    public Piedra getEnMarcha() {
        return enMarcha;
    }

    public ControlTiempo getControl() {
        return control;
    }
}
