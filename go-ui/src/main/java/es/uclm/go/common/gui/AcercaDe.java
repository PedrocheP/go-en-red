package es.uclm.go.common.gui;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.VersionPrograma;

import java.awt.Component;
import java.util.Locale;

/** Ventana «Acerca de»: versión del programa, del protocolo y de Java, y de dónde sale el juego. */
public final class AcercaDe {

    // Constructores
    private AcercaDe() {
    }

    // Metodos
    /** Muestra la ventana (modal) sobre la del componente indicado. */
    public static void mostrar(Component padre) {
        Dialogo.avisar(padre, "Acerca de " + VersionPrograma.NOMBRE, texto());
    }

    /** @return el texto de la ventana */
    public static String texto() {
        return VersionPrograma.NOMBRE + " " + VersionPrograma.get() + "\n\n"
                + "Juego del Go en red con IA: Monte Carlo y una red neuronal propia (nivel Experta).\n"
                + "Hecho para las Prácticas 3-4-5 de Programación (UCLM) y ampliado después.\n\n"
                + VersionPrograma.COPYRIGHT + "\n"
                + "Licencia MIT o Apache-2.0, a elegir. Software de terceros: ver TERCEROS.md.\n\n"
                + "Protocolo de red: versión " + Protocol.VERSION + "\n"
                + "Java " + System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")\n"
                + System.getProperty("os.name") + " " + System.getProperty("os.arch").toLowerCase(Locale.ROOT);
    }
}
