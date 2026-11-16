package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La revancha: REMATCH después de una partida terminada. */
class SalaRevanchaTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");

    @AfterEach
    void cerrar() {
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    /** ana (negras) y luis (blancas) juegan una 13x13 con komi 6.5 y 10 min + 3x30 s; luis abandona. */
    private void partidaTerminada() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        sala.entrar(eva, "eva", "e");
        enviar(ana, "CREATE|13|6.5|NEGRA|600|30|3");
        enviar(luis, "JOIN|1");
        enviar(luis, "RESIGN");
        ana.limpiar();
        luis.limpiar();
    }

    @Test
    void quienLaPideAvisaAlRivalYEspera() {
        partidaTerminada();

        enviar(ana, "REMATCH");

        assertEquals("REMATCH|ana", luis.getUltimo());
        assertTrue(ana.getUltimo().startsWith("INFO|Revancha pedida"));
        assertTrue(sala.getPartidas().isEmpty());

        enviar(ana, "REMATCH");   // pedirla dos veces no la acepta por el rival
        assertTrue(sala.getPartidas().isEmpty());
        assertTrue(ana.getUltimo().startsWith("INFO|Ya has pedido"));
    }

    @Test
    void cuandoLaPidenLosDosEmpiezaOtraIgualConLosColoresCambiados() {
        partidaTerminada();
        enviar(ana, "REMATCH");

        enviar(luis, "REMATCH");

        // mismo tablero, komi y tiempo; luis, que llevaba blancas, ahora lleva negras
        assertEquals("START|2|13|6.5|luis|ana|NEGRA|600|30|3|0", luis.getUltimoQueEmpiezaPor("START"));
        assertEquals("START|2|13|6.5|luis|ana|BLANCA|600|30|3|0", ana.getUltimoQueEmpiezaPor("START"));
        assertEquals("PLAYERS|ana,JUGANDO;luis,JUGANDO;eva,SALA", eva.getUltimoQueEmpiezaPor("PLAYERS"));
        assertEquals(1, sala.getPlanificador().getPendientes());   // con su caída de bandera programada

        enviar(luis, "MOVE|3|3");
        assertTrue(ana.getRecibidos().contains("MOVED|NEGRA|3|3"));
    }

    @Test
    void trasLaRevanchaSePuedePedirOtraVezYLosColoresVuelvenACambiar() {
        partidaTerminada();
        enviar(ana, "REMATCH");
        enviar(luis, "REMATCH");
        enviar(ana, "RESIGN");

        enviar(luis, "REMATCH");
        enviar(ana, "REMATCH");

        assertEquals("START|3|13|6.5|ana|luis|NEGRA|600|30|3|0", ana.getUltimoQueEmpiezaPor("START"));
    }

    @Test
    void sinPartidaAnteriorNoHayRevancha() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "REMATCH");

        assertTrue(ana.getUltimo().startsWith("ERROR|No hay ninguna partida"));
    }

    @Test
    void siElRivalSeHaIdoOEstaEnOtraPartidaYaNoSePuede() {
        partidaTerminada();
        enviar(luis, "CREATE|9|7.5|NEGRA");   // luis ya está con otra cosa

        enviar(ana, "REMATCH");

        assertTrue(ana.getUltimo().startsWith("ERROR|"));
        assertFalse(luis.haRecibidoAlgoQueEmpiecePor("REMATCH"));
        enviar(luis, "LEAVE");
        enviar(luis, "REMATCH");   // y luis tampoco puede ya pedirla
        assertTrue(luis.getUltimo().startsWith("ERROR|No hay ninguna partida"));
    }

    @Test
    void siQuienLaPidioSeDesconectaLaRevanchaSeOlvida() {
        partidaTerminada();
        enviar(ana, "REMATCH");
        sala.salir(ana);

        enviar(luis, "REMATCH");

        assertTrue(luis.getUltimo().startsWith("ERROR|"));
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void unaPartidaCanceladaSinRivalNoDaDerechoARevancha() {
        sala.entrar(ana, "ana", "a");
        enviar(ana, "CREATE|9|7.5|NEGRA");
        enviar(ana, "LEAVE");

        enviar(ana, "REMATCH");

        assertTrue(ana.getUltimo().startsWith("ERROR|No hay ninguna partida"));
    }

    @Test
    void estandoEnOtraPartidaNoSePuedePedir() {
        partidaTerminada();
        enviar(eva, "CREATE|9|7.5|NEGRA");
        enviar(ana, "WATCH|2");   // no se puede mirar (falta rival), así que ana sigue libre
        enviar(ana, "JOIN|2");    // ana se pone a jugar con eva

        enviar(luis, "REMATCH");

        assertTrue(luis.getUltimo().startsWith("ERROR|"));
    }
}
