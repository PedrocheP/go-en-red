package es.uclm.go.common.protocol;

import es.uclm.go.common.protocol.Protocol.Comando;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MensajeTest {

    // Ida y vuelta: escribir la línea y volver a leerla

    @Test
    void mensajeSinCamposDaSoloElComando() {
        Mensaje m = new Mensaje(Comando.PASS);

        assertEquals("PASS", m.toLinea());
        Mensaje leido = Mensaje.parsear("PASS");
        assertEquals(Comando.PASS, leido.getComando());
        assertEquals(0, leido.getNumeroCampos());
    }

    @Test
    void mensajeConVariosCamposVaYVuelve() {
        Mensaje m = new Mensaje(Comando.START, "7", "19", "7.5", "ana", "luis", "NEGRA");

        Mensaje leido = Mensaje.parsear(m.toLinea());

        assertEquals("START|7|19|7.5|ana|luis|NEGRA", m.toLinea());
        assertEquals(Comando.START, leido.getComando());
        assertEquals(6, leido.getNumeroCampos());
        assertEquals(7, leido.getEntero(0));
        assertEquals(7.5, leido.getDecimal(2));
        assertEquals("NEGRA", leido.getCampo(5));
    }

    @Test
    void unCampoVacioSeConserva() {
        Mensaje m = new Mensaje(Comando.DEAD, "");

        assertEquals("DEAD|", m.toLinea());
        Mensaje leido = Mensaje.parsear("DEAD|");
        assertEquals(1, leido.getNumeroCampos());
        assertEquals("", leido.getCampo(0));
        assertEquals(List.of(), leido.getLista(0));
    }

    @Test
    void camposVaciosEnMedioYAlFinalSeConservan() {
        Mensaje leido = Mensaje.parsear("GAME_OVER|NEGRA||");

        assertEquals(3, leido.getNumeroCampos());
        assertEquals("", leido.getCampo(1));
        assertEquals("", leido.getCampo(2));
    }

    // El último campo puede llevar '|'

    @Test
    void chatConSeparadorSeLeeEnteroConGetResto() {
        Mensaje m = new Mensaje(Comando.CHAT, "ana", "hola | qué tal; bien, gracias");

        Mensaje leido = Mensaje.parsear(m.toLinea());

        assertEquals("ana", leido.getCampo(0));
        assertEquals("hola | qué tal; bien, gracias", leido.getResto(1));
    }

    @Test
    void getRestoDeUnSoloCampoDevuelveEseCampo() {
        Mensaje leido = Mensaje.parsear("CHAT|ana|hola");

        assertEquals("hola", leido.getResto(1));
    }

    // Números

    @Test
    void enteroMalEscritoDaError() {
        Mensaje leido = Mensaje.parsear("MOVE|tres|4");

        assertThrows(IllegalArgumentException.class, () -> leido.getEntero(0));
    }

    @Test
    void decimalConComaDaError() {
        Mensaje leido = Mensaje.parsear("CREATE|19|7,5|NEGRA");

        assertThrows(IllegalArgumentException.class, () -> leido.getDecimal(1));
    }

    @Test
    void decimalNegativoSeLeeBien() {
        Mensaje leido = Mensaje.parsear("CREATE|9|-0.5|AZAR");

        assertEquals(-0.5, leido.getDecimal(1));
    }

    // Errores de formato

    @Test
    void pedirUnCampoQueNoExisteDaError() {
        Mensaje leido = Mensaje.parsear("MOVE|3");

        assertThrows(IllegalArgumentException.class, () -> leido.getCampo(1));
        assertThrows(IllegalArgumentException.class, () -> leido.getEntero(-1));
        assertThrows(IllegalArgumentException.class, () -> leido.getResto(5));
    }

    @Test
    void comandoDesconocidoDaError() {
        assertThrows(IllegalArgumentException.class, () -> Mensaje.parsear("SALTAR|3|4"));
        assertThrows(IllegalArgumentException.class, () -> Mensaje.parsear("move|3|4"));
    }

    @Test
    void lineaVaciaDaError() {
        assertThrows(IllegalArgumentException.class, () -> Mensaje.parsear(""));
    }

    @Test
    void saltoDeLineaEnUnCampoDaError() {
        assertThrows(IllegalArgumentException.class, () -> new Mensaje(Comando.CHAT, "hola\nadios"));
        assertThrows(IllegalArgumentException.class, () -> new Mensaje(Comando.CHAT, "hola\radios"));
    }

    @Test
    void separadorEnUnCampoQueNoEsElUltimoDaError() {
        assertThrows(IllegalArgumentException.class, () -> new Mensaje(Comando.CHAT, "a|na", "hola"));
    }

    @Test
    void campoNullDaError() {
        assertThrows(IllegalArgumentException.class, () -> new Mensaje(Comando.CHAT, (String) null));
    }
}
