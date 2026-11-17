package es.uclm.go.common.gui;

import es.uclm.go.common.model.Movimiento;
import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RevisorPartidaTest {

    private static final Movimiento DE_NEGRAS = Movimiento.colocar(1, Piedra.NEGRA, new Point(4, 4), 0, 100);
    private static final Movimiento DE_BLANCAS = Movimiento.colocar(2, Piedra.BLANCA, new Point(3, 3), 0, 100);

    @Test
    void esErrorSiCaeMuchoLaProbabilidadDeQuienJuega() {
        assertTrue(RevisorPartida.esError(DE_NEGRAS, 0.70, 0.40));    // las negras pierden un 30 %
        assertTrue(RevisorPartida.esError(DE_BLANCAS, 0.40, 0.70));   // las blancas, también
    }

    @Test
    void unaCaidaPequenaOUnaSubidaNoSonErrores() {
        assertFalse(RevisorPartida.esError(DE_NEGRAS, 0.60, 0.50));
        assertFalse(RevisorPartida.esError(DE_NEGRAS, 0.40, 0.70));
        assertFalse(RevisorPartida.esError(DE_BLANCAS, 0.70, 0.40));
    }

    @Test
    void abandonarNoCuentaComoError() {
        assertFalse(RevisorPartida.esError(Movimiento.abandono(3, Piedra.NEGRA, 100), 0.9, 0.0));
    }
}
