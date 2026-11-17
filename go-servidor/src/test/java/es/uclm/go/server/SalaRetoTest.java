package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Retar a un jugador concreto de la sala. */
class SalaRetoTest {

    // Atributos
    private final Sala sala = new Sala(new RepositorioMemoria());
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");

    @BeforeEach
    void entranLosTres() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        sala.entrar(eva, "eva", "e");
    }

    @AfterEach
    void cerrar() {
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    @Test
    void elRetadoRecibeElRetoConElNombreDeQuienLeRetaYLasOpciones() {
        enviar(ana, "CHALLENGE|luis|13|6.5|NEGRA|600|30|3|0");

        assertEquals("CHALLENGE|ana|13|6.5|NEGRA|600|30|3|0", luis.getUltimo());
        assertTrue(ana.getUltimo().startsWith("INFO|Has retado a luis"));
        assertFalse(eva.haRecibidoAlgoQueEmpiecePor("CHALLENGE"));
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void sinTiempoNiHandicapElRetoEsSinLimiteYSinVentaja() {
        enviar(ana, "CHALLENGE|luis|9|7.5|AZAR");

        assertEquals("CHALLENGE|ana|9|7.5|AZAR|0|0|0|0", luis.getUltimo());
    }

    @Test
    void alAceptarEmpiezaLaPartidaConElColorQuePidioElRetador() {
        enviar(ana, "CHALLENGE|luis|13|6.5|BLANCA|600|30|3|2");

        enviar(luis, "CHALLENGE_ACCEPT|ana");

        assertEquals("START|1|13|6.5|luis|ana|BLANCA|600|30|3|2", ana.getUltimoQueEmpiezaPor("START"));
        assertEquals("START|1|13|6.5|luis|ana|NEGRA|600|30|3|2", luis.getUltimoQueEmpiezaPor("START"));
        assertEquals("PLAYERS|ana,JUGANDO;luis,JUGANDO;eva,SALA", eva.getUltimoQueEmpiezaPor("PLAYERS"));

        enviar(luis, "CHALLENGE_ACCEPT|ana");   // el reto ya se ha gastado
        assertTrue(luis.getUltimo().startsWith("ERROR|"));
    }

    @Test
    void alRechazarElRetadorSeEnteraYNoHayPartida() {
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");

        enviar(luis, "CHALLENGE_DECLINE|ana");

        assertEquals("CHALLENGE_DECLINE|luis", ana.getUltimo());
        assertTrue(sala.getPartidas().isEmpty());
        enviar(luis, "CHALLENGE_ACCEPT|ana");
        assertTrue(luis.getUltimo().startsWith("ERROR|Ese reto ya no está disponible"));
    }

    @Test
    void noSePuedeRetarAUnoMismoNiAQuienNoEstaNiAQuienEstaJugando() {
        enviar(ana, "CHALLENGE|ana|9|7.5|NEGRA");
        assertTrue(ana.getUltimo().startsWith("ERROR|No puedes retarte"));

        enviar(ana, "CHALLENGE|nadie|9|7.5|NEGRA");
        assertTrue(ana.getUltimo().startsWith("ERROR|nadie no está conectado"));

        enviar(luis, "CREATE|9|7.5|NEGRA");
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");
        assertTrue(ana.getUltimo().startsWith("ERROR|luis está en una partida"));
    }

    @Test
    void lasOpcionesDelRetoSeCompruebanAlRetar() {
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CHALLENGE|luis|10|7.5|NEGRA"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CHALLENGE|luis|9|7.5|VERDE"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA|0|0|0|1"));
        assertFalse(luis.haRecibidoAlgoQueEmpiecePor("CHALLENGE"));
    }

    @Test
    void soloElRetadoPuedeAceptarElReto() {
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");

        enviar(eva, "CHALLENGE_ACCEPT|ana");

        assertTrue(eva.getUltimo().startsWith("ERROR|"));
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void unRetoNuevoSustituyeAlAnteriorDelMismoJugador() {
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");
        enviar(ana, "CHALLENGE|eva|19|7.5|NEGRA");

        enviar(luis, "CHALLENGE_ACCEPT|ana");

        assertTrue(luis.getUltimo().startsWith("ERROR|"));
        enviar(eva, "CHALLENGE_ACCEPT|ana");
        assertTrue(eva.getUltimoQueEmpiezaPor("START").startsWith("START|1|19|"));
    }

    @Test
    void siElRetadoSePoneAJugarOSeVaElRetadorRecibeElRechazo() {
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");
        enviar(luis, "CREATE|9|7.5|NEGRA");
        assertEquals("CHALLENGE_DECLINE|luis", ana.getUltimoQueEmpiezaPor("CHALLENGE_DECLINE"));

        ana.limpiar();
        enviar(ana, "CHALLENGE|eva|9|7.5|NEGRA");
        sala.salir(eva);
        assertEquals("CHALLENGE_DECLINE|eva", ana.getUltimoQueEmpiezaPor("CHALLENGE_DECLINE"));
    }

    @Test
    void siElRetadorSeVaElRetoDesaparece() {
        enviar(ana, "CHALLENGE|luis|9|7.5|NEGRA");
        sala.salir(ana);

        enviar(luis, "CHALLENGE_ACCEPT|ana");

        assertTrue(luis.getUltimo().startsWith("ERROR|Ese reto ya no está disponible"));
    }
}
