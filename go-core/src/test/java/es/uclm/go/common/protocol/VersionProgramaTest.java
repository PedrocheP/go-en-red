package es.uclm.go.common.protocol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionProgramaTest {

    @Test
    void laVersionLaPoneMavenAlCompilar() {
        // Los tests se ejecutan con los recursos ya procesados: tiene que haber una versión de verdad
        assertTrue(VersionPrograma.get().matches("\\d+\\.\\d+\\.\\d+.*"), VersionPrograma.get());
        assertEquals(VersionPrograma.get(), VersionPrograma.leer());
    }

    @Test
    void sinRellenarOVaciaEsDesconocida() {
        assertEquals(VersionPrograma.DESCONOCIDA, VersionPrograma.limpiar(null));
        assertEquals(VersionPrograma.DESCONOCIDA, VersionPrograma.limpiar("  "));
        assertEquals(VersionPrograma.DESCONOCIDA, VersionPrograma.limpiar("${project.version}"));
        assertEquals("3.1.0", VersionPrograma.limpiar(" 3.1.0 "));
    }

    @Test
    void laDescripcionDiceProgramaVersionYJava() {
        String d = VersionPrograma.descripcion();
        assertTrue(d.startsWith("Go en red " + VersionPrograma.get() + " (Java "), d);
        assertTrue(d.contains(System.getProperty("java.version")), d);
    }
}
