package es.uclm.go.server;

import es.uclm.go.common.model.ControlTiempo;
import es.uclm.go.server.ColaEmparejamiento.Espera;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColaEmparejamientoTest {

    // Constantes
    private static final ControlTiempo CINCO_MINUTOS = new ControlTiempo(300, 20, 3);

    // Atributos
    private long ahora = 1_000_000;
    private final ColaEmparejamiento cola = new ColaEmparejamiento(() -> ahora);

    @Test
    void dosJugadoresDeEloParecidoSeEmparejanEnseguida() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        cola.apuntar("luis", 1260, 9, CINCO_MINUTOS);

        List<Espera[]> parejas = cola.emparejar();

        assertEquals(1, parejas.size());
        assertEquals("ana", parejas.get(0)[0].getNombre());   // primero quien llevaba más esperando
        assertEquals("luis", parejas.get(0)[1].getNombre());
        assertEquals(0, cola.getTamano());
    }

    @Test
    void conMuchaDiferenciaDeEloHayQueEsperarAQueCrezcaElMargen() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        cola.apuntar("luis", 1420, 9, CINCO_MINUTOS);   // 220 de diferencia: margen 100, 150, 200, 250...

        assertTrue(cola.emparejar().isEmpty());
        ahora += 2 * ColaEmparejamiento.PASO_MS;        // margen 200: todavía no
        assertTrue(cola.emparejar().isEmpty());
        assertEquals(2, cola.getTamano());

        ahora += ColaEmparejamiento.PASO_MS;            // margen 250: ya
        assertEquals(1, cola.emparejar().size());
    }

    @Test
    void soloSeEmparejaAQuienQuiereElMismoTableroYElMismoTiempo() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        cola.apuntar("luis", 1200, 19, CINCO_MINUTOS);
        cola.apuntar("eva", 1200, 9, ControlTiempo.SIN_LIMITE);
        ahora += 100 * ColaEmparejamiento.PASO_MS;

        assertTrue(cola.emparejar().isEmpty());

        cola.apuntar("leo", 1900, 19, CINCO_MINUTOS);
        ahora += 100 * ColaEmparejamiento.PASO_MS;
        List<Espera[]> parejas = cola.emparejar();
        assertEquals(1, parejas.size());
        assertEquals("luis", parejas.get(0)[0].getNombre());
        assertEquals(19, parejas.get(0)[0].getTamano());
        assertEquals(CINCO_MINUTOS, parejas.get(0)[0].getTiempo());
    }

    @Test
    void entreVariosCandidatosSeEligeElDeEloMasCercano() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        cola.apuntar("lejos", 1290, 9, CINCO_MINUTOS);
        cola.apuntar("cerca", 1180, 9, CINCO_MINUTOS);

        List<Espera[]> parejas = cola.emparejar();

        assertEquals(1, parejas.size());
        assertEquals("cerca", parejas.get(0)[1].getNombre());
        assertTrue(cola.contiene("lejos"));
    }

    @Test
    void enUnaPasadaSeFormanTodasLasParejasPosibles() {
        cola.apuntar("a", 1000, 9, CINCO_MINUTOS);
        cola.apuntar("b", 1500, 9, CINCO_MINUTOS);
        cola.apuntar("c", 1010, 9, CINCO_MINUTOS);
        cola.apuntar("d", 1490, 9, CINCO_MINUTOS);
        cola.apuntar("e", 3000, 9, CINCO_MINUTOS);

        assertEquals(2, cola.emparejar().size());
        assertEquals(1, cola.getTamano());
        assertTrue(cola.contiene("e"));
    }

    @Test
    void quienSeQuitaYaNoSeEmpareja() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        cola.apuntar("luis", 1200, 9, CINCO_MINUTOS);

        assertTrue(cola.quitar("ana"));
        assertFalse(cola.quitar("ana"));

        assertTrue(cola.emparejar().isEmpty());
        assertFalse(cola.contiene("ana"));
    }

    @Test
    void apuntarseOtraVezNoDuplicaYVuelveAContarLaEspera() {
        cola.apuntar("ana", 1200, 9, CINCO_MINUTOS);
        ahora += 10 * ColaEmparejamiento.PASO_MS;
        cola.apuntar("ana", 1200, 19, CINCO_MINUTOS);   // cambia de idea

        assertEquals(1, cola.getTamano());
        cola.apuntar("luis", 1500, 19, CINCO_MINUTOS);
        assertTrue(cola.emparejar().isEmpty());          // su margen vuelve a ser el inicial
    }
}
