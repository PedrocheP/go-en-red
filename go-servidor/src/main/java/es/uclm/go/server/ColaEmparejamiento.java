package es.uclm.go.server;

import es.uclm.go.common.model.ControlTiempo;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * La cola de la "partida rápida": jugadores que esperan a que el servidor les busque rival.
 * Se empareja a dos jugadores que quieren el mismo tablero y el mismo tiempo y cuyo Elo se
 * parece. Al principio se exige un Elo muy cercano; cuanto más lleva esperando alguien, más
 * diferencia se le admite, para que nadie se quede esperando para siempre.
 * <p>
 * Es lógica pura: no envía mensajes ni crea partidas (eso lo hace la Sala con las parejas que
 * salen de aquí). No es segura para varios hilos: la Sala la usa con su cerrojo cogido.
 */
final class ColaEmparejamiento {

    /** Un jugador que espera rival. */
    static final class Espera {
        private final String nombre;
        private final int elo;
        private final int tamano;
        private final ControlTiempo tiempo;
        private final long desdeMs;

        private Espera(String nombre, int elo, int tamano, ControlTiempo tiempo, long desdeMs) {
            this.nombre = nombre;
            this.elo = elo;
            this.tamano = tamano;
            this.tiempo = tiempo;
            this.desdeMs = desdeMs;
        }

        String getNombre() {
            return nombre;
        }

        int getElo() {
            return elo;
        }

        int getTamano() {
            return tamano;
        }

        ControlTiempo getTiempo() {
            return tiempo;
        }
    }

    // Constantes
    /** Diferencia de Elo que se admite nada más apuntarse. */
    static final int MARGEN_INICIAL = 100;
    /** Cuánto crece esa diferencia cada PASO_MS de espera. */
    static final int AUMENTO_POR_PASO = 50;
    static final long PASO_MS = 5000;

    // Atributos
    private final LongSupplier ahoraMs;
    /** Los que esperan, del que lleva más tiempo al que acaba de llegar. */
    private final List<Espera> esperando = new ArrayList<>();

    // Constructores
    ColaEmparejamiento() {
        this(() -> System.nanoTime() / 1_000_000);
    }

    /**
     * @param ahoraMs de dónde sale la hora, en milisegundos (los tests usan una falsa)
     */
    ColaEmparejamiento(LongSupplier ahoraMs) {
        this.ahoraMs = ahoraMs;
    }

    // Metodos
    /**
     * Apunta a un jugador en la cola. Si ya estaba, se le quita antes: cuenta desde ahora.
     *
     * @param nombre el jugador
     * @param elo    su Elo
     * @param tamano el tablero que quiere
     * @param tiempo el tiempo con el que quiere jugar
     */
    void apuntar(String nombre, int elo, int tamano, ControlTiempo tiempo) {
        quitar(nombre);
        esperando.add(new Espera(nombre, elo, tamano, tiempo, ahoraMs.getAsLong()));
    }

    /**
     * @param nombre el jugador
     * @return true si estaba en la cola y se le ha quitado
     */
    boolean quitar(String nombre) {
        return esperando.removeIf(e -> e.nombre.equals(nombre));
    }

    /**
     * Forma todas las parejas que se puedan ahora mismo y las quita de la cola. Se atiende
     * primero a quien más lleva esperando, y se le da el rival de Elo más parecido de entre
     * los que quieren lo mismo y entran en su margen.
     *
     * @return las parejas formadas; en cada una, primero quien llevaba más tiempo esperando
     */
    List<Espera[]> emparejar() {
        List<Espera[]> parejas = new ArrayList<>();
        int i = 0;
        while (i < esperando.size()) {
            Espera a = esperando.get(i);
            Espera mejor = null;
            for (int j = i + 1; j < esperando.size(); j++) {
                Espera b = esperando.get(j);
                boolean quierenLoMismo = a.tamano == b.tamano && a.tiempo.equals(b.tiempo);
                // Vale el margen del que más ha esperado de los dos (a llegó antes que b)
                if (quierenLoMismo && Math.abs(a.elo - b.elo) <= getMargen(a)
                        && (mejor == null || Math.abs(a.elo - b.elo) < Math.abs(a.elo - mejor.elo))) {
                    mejor = b;
                }
            }
            if (mejor == null) {
                i++;
            } else {
                esperando.remove(mejor);
                esperando.remove(a);   // el siguiente pasa a estar en la posición i
                parejas.add(new Espera[] {a, mejor});
            }
        }
        return parejas;
    }

    /** @return los que esperan, del que lleva más tiempo al último que ha llegado (una copia) */
    List<Espera> getEsperando() {
        return new ArrayList<>(esperando);
    }

    /** @return cuántos milisegundos lleva esperando */
    long getEsperaMs(Espera e) {
        return Math.max(0, ahoraMs.getAsLong() - e.desdeMs);
    }

    /** @return la diferencia de Elo que se le admite ahora a quien espera: crece con el tiempo */
    int getMargen(Espera e) {
        long pasos = Math.max(0, ahoraMs.getAsLong() - e.desdeMs) / PASO_MS;
        return (int) Math.min(Integer.MAX_VALUE, MARGEN_INICIAL + pasos * AUMENTO_POR_PASO);
    }

    // Getters
    /** @return cuántos jugadores están esperando */
    int getTamano() {
        return esperando.size();
    }

    /** @return true si ese jugador está en la cola */
    boolean contiene(String nombre) {
        return esperando.stream().anyMatch(e -> e.nombre.equals(nombre));
    }
}
