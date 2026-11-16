package es.uclm.go.server;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimiteDeFrecuenciaTest {

    // Atributos
    private long ahora = 1_000_000;   // la hora del reloj falso, en milisegundos
    private final LimiteDeFrecuencia limite = new LimiteDeFrecuencia(3, 1000, () -> ahora);

    @Test
    void permiteHastaElMaximoYLuegoNo() {
        assertTrue(limite.intentar("ana"));
        assertTrue(limite.intentar("ana"));
        assertTrue(limite.intentar("ana"));

        assertFalse(limite.intentar("ana"));
        assertFalse(limite.permitido("ana"));
    }

    @Test
    void cadaClaveTieneSuPropiaCuenta() {
        limite.intentar("ana");
        limite.intentar("ana");
        limite.intentar("ana");

        assertFalse(limite.permitido("ana"));
        assertTrue(limite.permitido("luis"));
    }

    @Test
    void alPasarLaVentanaVuelveAEstarPermitido() {
        limite.intentar("ana");
        limite.intentar("ana");
        limite.intentar("ana");

        ahora += 999;
        assertFalse(limite.permitido("ana"));
        ahora += 1;
        assertTrue(limite.permitido("ana"));
    }

    @Test
    void laVentanaSeVaDeslizandoConCadaApunte() {
        limite.apuntar("ana");      // en 0
        ahora += 600;
        limite.apuntar("ana");      // en 600
        limite.apuntar("ana");      // en 600
        assertFalse(limite.permitido("ana"));

        ahora += 400;               // en 1000: el primero ya no cuenta, los otros dos sí
        assertTrue(limite.intentar("ana"));
        assertFalse(limite.permitido("ana"));
    }

    @Test
    void permitidoNoApuntaNada() {
        for (int i = 0; i < 10; i++) {
            assertTrue(limite.permitido("ana"));
        }
        assertEquals(0, limite.getClaves());
    }

    @Test
    void olvidarBorraLoApuntado() {
        limite.intentar("ana");
        limite.intentar("ana");
        limite.intentar("ana");

        limite.olvidar("ana");

        assertTrue(limite.permitido("ana"));
        assertEquals(0, limite.getClaves());
    }

    @Test
    void lasClavesAntiguasNoSeQuedanParaSiempre() {
        for (int i = 0; i < 1500; i++) {
            limite.apuntar("direccion" + i);
        }
        assertEquals(1500, limite.getClaves());   // aún están todas dentro de la ventana

        ahora += 5000;
        limite.apuntar("otra");     // al pasar de 1000 claves hace limpieza

        assertEquals(1, limite.getClaves());
    }
}
