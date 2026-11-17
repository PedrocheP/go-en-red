package es.uclm.go.common.protocol;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolTest {

    // Nombres de jugador

    @Test
    void nombresValidos() {
        assertTrue(Protocol.esNombreValido("ana"));
        assertTrue(Protocol.esNombreValido("Jugador_2"));
        assertTrue(Protocol.esNombreValido("Iñigo"));
        assertTrue(Protocol.esNombreValido("José"));
        assertTrue(Protocol.esNombreValido("x"));
        assertTrue(Protocol.esNombreValido("a".repeat(20)));
    }

    @Test
    void nombresNoValidos() {
        assertFalse(Protocol.esNombreValido(""));
        assertFalse(Protocol.esNombreValido(null));
        assertFalse(Protocol.esNombreValido("a".repeat(21)));
        assertFalse(Protocol.esNombreValido("ana luis"));
        assertFalse(Protocol.esNombreValido("ana|luis"));
        assertFalse(Protocol.esNombreValido("ana,luis"));
        assertFalse(Protocol.esNombreValido("ana;luis"));
    }

    // Decimales

    @Test
    void decimalSeEscribeConPuntoYUnDecimal() {
        assertEquals("7.5", Protocol.formatearDecimal(7.5));
        assertEquals("85.0", Protocol.formatearDecimal(85));
        assertEquals("0.0", Protocol.formatearDecimal(0));
    }

    @Test
    void decimalUsaPuntoAunqueElSistemaEsteEnEspanol() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.of("es", "ES"));
            assertEquals("7.5", Protocol.formatearDecimal(7.5));
        } finally {
            Locale.setDefault(original);   // dejamos el idioma como estaba para los demás tests
        }
    }

    // Listas

    @Test
    void listaVaYVuelve() {
        List<List<String>> partidas = List.of(
                List.of("1", "ana", "luis", "19", "JUGANDO"),
                List.of("2", "eva", "", "9", "ESPERANDO"));

        String texto = Protocol.unirLista(partidas);

        assertEquals("1,ana,luis,19,JUGANDO;2,eva,,9,ESPERANDO", texto);
        assertEquals(partidas, Protocol.separarLista(texto));
    }

    @Test
    void listaVaciaEsTextoVacio() {
        assertEquals("", Protocol.unirLista(List.of()));
        assertEquals(List.of(), Protocol.separarLista(""));
    }

    @Test
    void listaDentroDeUnMensajeVaYVuelve() {
        String muertas = Protocol.unirLista(List.of(List.of("3", "4"), List.of("3", "5")));
        Mensaje m = new Mensaje(Protocol.Comando.DEAD, muertas);

        Mensaje leido = Mensaje.parsear(m.toLinea());

        assertEquals("DEAD|3,4;3,5", m.toLinea());
        assertEquals(List.of(List.of("3", "4"), List.of("3", "5")), leido.getLista(0));
    }

    @Test
    void datoConSeparadorEnUnaListaDaError() {
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.unirLista(List.of(List.of("ana,luis"))));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.unirLista(List.of(List.of("ana;luis"))));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.unirLista(List.of(List.of("ana|luis"))));
        assertThrows(IllegalArgumentException.class,
                () -> Protocol.unirLista(List.of(List.of())));
    }
}
