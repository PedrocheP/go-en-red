package es.uclm.go.common.gui;

import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Lo que el programa recuerda de una vez para otra: el último servidor y nombre, y las opciones
 * de la ventana (sonido, coordenadas, territorio estimado) y las huellas de los certificados de
 * los servidores con los que se ha conectado cifrando. Se guarda con java.util.prefs (en
 * Linux, en ~/.java; en Windows, en el registro). La contraseña nunca se guarda.
 */
public final class Preferencias {

    // Constantes
    private static final String NODO = "es/uclm/go";
    private static final String SERVIDOR = "servidor";
    private static final String PUERTO = "puerto";
    private static final String NOMBRE = "nombre";
    private static final String SONIDO = "sonido";
    private static final String COORDENADAS = "coordenadas";
    private static final String TERRITORIO = "territorio";
    private static final String CIFRADA = "cifrada";
    private static final String HUELLAS = "huellas";

    // Atributos
    private static Preferencias actuales;   // las del programa; los tests usan otras
    private final Preferences nodo;

    // Constructores
    private Preferencias(Preferences nodo) {
        this.nodo = nodo;
    }

    // Metodos
    /**
     * @return las preferencias del programa (con -Dgo.nodoPreferencias=... se guardan en otro
     *         nodo: los tests lo usan para no tocar las del usuario)
     */
    public static synchronized Preferencias get() {
        if (actuales == null) {
            actuales = new Preferencias(Preferences.userRoot().node(System.getProperty("go.nodoPreferencias", NODO)));
        }
        return actuales;
    }

    /**
     * Para los tests: usa un nodo aparte y lo deja como el del programa (así no se tocan las de
     * verdad). Llamar a borrar() al terminar.
     *
     * @param nombre el nombre del nodo de prueba
     * @return las preferencias de prueba
     */
    static synchronized Preferencias deprueba(String nombre) {
        actuales = new Preferencias(Preferences.userRoot().node(NODO + "/pruebas/" + nombre));
        return actuales;
    }

    /** Borra este nodo y vuelve a las preferencias del programa (para los tests). */
    synchronized void borrar() {
        try {
            nodo.removeNode();
        } catch (BackingStoreException | IllegalStateException e) {
            // no se ha podido borrar: no importa
        }
        synchronized (Preferencias.class) {
            actuales = null;
        }
    }

    // Getters
    public String getServidor(String porDefecto) {
        return nodo.get(SERVIDOR, porDefecto);
    }

    public void setServidor(String servidor) {
        nodo.put(SERVIDOR, servidor);
    }

    public int getPuerto(int porDefecto) {
        return nodo.getInt(PUERTO, porDefecto);
    }

    public void setPuerto(int puerto) {
        nodo.putInt(PUERTO, puerto);
    }

    public String getNombre() {
        return nodo.get(NOMBRE, "");
    }

    public void setNombre(String nombre) {
        nodo.put(NOMBRE, nombre);
    }

    /** @return true si suenan los efectos (por defecto, sí) */
    public boolean isSonido() {
        return nodo.getBoolean(SONIDO, true);
    }

    public void setSonido(boolean activo) {
        nodo.putBoolean(SONIDO, activo);
    }

    /** @return true si se ven las letras y números del borde del tablero (por defecto, sí) */
    public boolean isCoordenadas() {
        return nodo.getBoolean(COORDENADAS, true);
    }

    public void setCoordenadas(boolean visibles) {
        nodo.putBoolean(COORDENADAS, visibles);
    }

    /** @return true si se enseña el territorio estimado en la partida local (por defecto, no) */
    public boolean isTerritorio() {
        return nodo.getBoolean(TERRITORIO, false);
    }

    public void setTerritorio(boolean visible) {
        nodo.putBoolean(TERRITORIO, visible);
    }

    /** @return true si la última vez se entró con la conexión cifrada (por defecto, no) */
    public boolean isCifrada() {
        return isCifrada(false);
    }

    /** @param porDefecto lo que se devuelve si el jugador nunca ha elegido */
    public boolean isCifrada(boolean porDefecto) {
        return nodo.getBoolean(CIFRADA, porDefecto);
    }

    public void setCifrada(boolean cifrada) {
        nodo.putBoolean(CIFRADA, cifrada);
    }

    /**
     * @param servidor "dirección:puerto"
     * @return la huella recordada del certificado de ese servidor, o null si no hay
     */
    public String getHuella(String servidor) {
        return nodo.node(HUELLAS).get(servidor, null);
    }

    /**
     * Recuerda la huella del certificado de un servidor.
     *
     * @param servidor "dirección:puerto"
     * @param huella   la huella
     */
    public void setHuella(String servidor, String huella) {
        nodo.node(HUELLAS).put(servidor, huella);
    }
}
