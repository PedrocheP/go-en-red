package es.uclm.go.common.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SonidosTest {

    @Test
    void cadaEfectoTieneSusMuestrasDe16BitsYSeFabricaUnaSolaVez() {
        for (Sonidos.Efecto efecto : Sonidos.Efecto.values()) {
            byte[] datos = Sonidos.muestras(efecto);

            assertTrue(datos.length > 1000, efecto + " está vacío");
            assertEquals(0, datos.length % 2, "Muestras de 2 bytes");
            assertSame(datos, Sonidos.muestras(efecto));   // la segunda vez es la misma
        }
    }

    @Test
    void noEstanEnSilencioNiSaturados() {
        for (Sonidos.Efecto efecto : Sonidos.Efecto.values()) {
            byte[] datos = Sonidos.muestras(efecto);
            int maximo = 0;
            for (int i = 0; i < datos.length; i += 2) {
                int v = (short) ((datos[i] & 0xff) | (datos[i + 1] << 8));
                maximo = Math.max(maximo, Math.abs(v));
            }
            assertTrue(maximo > 3000, efecto + " casi no se oye: " + maximo);
            assertTrue(maximo < Short.MAX_VALUE, efecto + " satura");
        }
    }

    @Test
    void sonarConElSonidoQuitadoNoFalla() {
        Sonidos.sonar(Sonidos.Efecto.PIEDRA);   // en los tests, -Dgo.sinSonido=true: no suena
    }
}
