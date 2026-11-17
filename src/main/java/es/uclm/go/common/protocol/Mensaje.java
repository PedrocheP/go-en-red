package es.uclm.go.common.protocol;

import es.uclm.go.common.protocol.Protocol.Comando;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
/**
 * Un mensaje del protocolo: un comando y sus campos. Es inmutable (no cambia una vez creado).
 * Se escribe como una línea de texto con {@link #toLinea()} y se lee con {@link #parsear(String)}.
 * El último campo puede contener el separador '|' (por ejemplo, el texto de un CHAT):
 * para leerlo entero se usa {@link #getResto(int)}.
 * Cualquier error de formato se indica con IllegalArgumentException.
 */
public final class Mensaje {

    // Atributos
    private final Comando comando;
    private final List<String> campos;

    // Constructores
    /**
     * Crea un mensaje.
     *
     * @param comando el comando
     * @param campos  los campos, en orden (puede no haber ninguno)
     * @throws IllegalArgumentException si un campo contiene un salto de línea, o si un campo
     *                                  que no es el último contiene el separador '|'
     */
    public Mensaje(Comando comando, String... campos) {
        if (comando == null) {
            throw new IllegalArgumentException("El mensaje necesita un comando.");
        }
        for (int i = 0; i < campos.length; i++) {
            String campo = campos[i];
            if (campo == null) {
                throw new IllegalArgumentException("El campo " + i + " de " + comando + " es null.");
            }
            if (campo.contains("\n") || campo.contains("\r")) {
                throw new IllegalArgumentException("El campo " + i + " de " + comando + " tiene un salto de línea.");
            }
            boolean esElUltimo = i == campos.length - 1;
            if (!esElUltimo && campo.contains(Protocol.SEPARADOR)) {
                throw new IllegalArgumentException("El campo " + i + " de " + comando
                        + " contiene '" + Protocol.SEPARADOR + "' y no es el último.");
            }
        }
        this.comando = comando;
        this.campos = List.copyOf(Arrays.asList(campos));
    }

    /** Constructor interno de parsear(): los campos ya vienen separados de una línea recibida. */
    private Mensaje(Comando comando, List<String> campos) {
        this.comando = comando;
        this.campos = List.copyOf(campos);
    }

    // Metodos
    /**
     * Lee un mensaje a partir de una línea recibida por la red.
     *
     * @param linea la línea, sin el salto de línea final
     * @return el mensaje
     * @throws IllegalArgumentException si la línea está vacía o el comando no existe
     */
    public static Mensaje parsear(String linea) {
        String[] partes = linea.split(Pattern.quote(Protocol.SEPARADOR), -1);
        Comando comando;
        try {
            comando = Comando.valueOf(partes[0]);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Comando desconocido: \"" + partes[0] + "\"");
        }
        // Los campos son lo que va detrás del comando. Si el último traía '|', aquí llega
        // partido en varios trozos; getResto() los vuelve a unir.
        return new Mensaje(comando, Arrays.asList(partes).subList(1, partes.length));
    }

    /**
     * Escribe el mensaje como una línea de texto (sin el salto de línea final).
     *
     * @return por ejemplo "MOVE|3|4", "PASS" o "DEAD|"
     */
    public String toLinea() {
        List<String> partes = new ArrayList<>();
        partes.add(comando.name());
        partes.addAll(campos);
        return String.join(Protocol.SEPARADOR, partes);
    }

    @Override
    public String toString() {
        return toLinea();
    }

    /** Lanza una excepción clara si el campo pedido no existe. */
    private void comprobarIndice(int i) {
        if (i < 0 || i >= campos.size()) {
            throw new IllegalArgumentException("El mensaje " + comando + " no tiene el campo " + i
                    + " (tiene " + campos.size() + ").");
        }
    }

    // Getters
    public Comando getComando() {
        return comando;
    }

    public int getNumeroCampos() {
        return campos.size();
    }

    /**
     * @param i la posición del campo, empezando en 0
     * @return el campo como texto
     * @throws IllegalArgumentException si el campo no existe
     */
    public String getCampo(int i) {
        comprobarIndice(i);
        return campos.get(i);
    }

    /**
     * @param i la posición del campo, empezando en 0
     * @return el campo como número entero
     * @throws IllegalArgumentException si el campo no existe o no es un entero
     */
    public int getEntero(int i) {
        return Integer.parseInt(getCampo(i));
    }

    /**
     * @param i la posición del campo, empezando en 0
     * @return el campo como número decimal (escrito con punto, por ejemplo "7.5")
     * @throws IllegalArgumentException si el campo no existe o no es un número con punto
     */
    public double getDecimal(int i) {
        return Double.parseDouble(getCampo(i));
    }

    /**
     * Devuelve el texto desde el campo i hasta el final, volviendo a unir con '|'.
     * Se usa para el último campo de texto libre, como el de un CHAT.
     *
     * @param i la posición del primer campo, empezando en 0
     * @return el texto completo
     * @throws IllegalArgumentException si el campo no existe
     */
    public String getResto(int i) {
        comprobarIndice(i);
        return String.join(Protocol.SEPARADOR, campos.subList(i, campos.size()));
    }

    /**
     * @param i la posición del campo, empezando en 0
     * @return el campo separado en elementos con {@link Protocol#separarLista(String)}
     * @throws IllegalArgumentException si el campo no existe
     */
    public List<List<String>> getLista(int i) {
        return Protocol.separarLista(getCampo(i));
    }
}
