package es.uclm.go.common.gui;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.common.protocol.VersionPrograma;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AcercaDeTest {

    @Test
    void diceProgramaVersionProtocoloYJava() {
        String t = AcercaDe.texto();
        assertTrue(t.startsWith("Go en red " + VersionPrograma.get()), t);
        assertTrue(t.contains("Protocolo de red: versión " + Protocol.VERSION), t);
        assertTrue(t.contains("Java " + System.getProperty("java.version")), t);
        assertTrue(t.contains(VersionPrograma.COPYRIGHT), t);
        assertTrue(t.contains("Licencia MIT o Apache-2.0"), t);
    }
}
