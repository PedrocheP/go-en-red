package es.uclm.go.server;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.model.Point;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas con piedras de ventaja para las negras. */
class SalaHandicapTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");

    @AfterEach
    void cerrar() {
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    /** ana (negras, con 4 piedras de ventaja) y luis (blancas) en un 9x9 sin límite de tiempo. */
    private void partidaConVentaja() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        enviar(ana, "CREATE|9|0.5|NEGRA|0|0|0|4");
        enviar(luis, "JOIN|1");
    }

    @Test
    void startYLaListaDePartidasLlevanElHandicap() {
        partidaConVentaja();

        assertEquals("START|1|9|0.5|ana|luis|BLANCA|0|0|0|4", luis.getUltimoQueEmpiezaPor("START"));
        assertEquals("GAMES|1,ana,luis,9,JUGANDO,0,0,0,4", luis.getUltimoQueEmpiezaPor("GAMES"));
        assertEquals(4, sala.getPartidas().get(0).getEstado().getHandicap());
    }

    @Test
    void empiezanLasBlancasYLasCasillasDeVentajaEstanOcupadas() {
        partidaConVentaja();

        enviar(ana, "MOVE|4|4");
        assertEquals("INVALID|NO_ES_TU_TURNO", ana.getUltimo());
        enviar(luis, "MOVE|6|2");   // ahí hay una piedra de ventaja
        assertTrue(luis.getUltimo().startsWith("INVALID|"));
        enviar(luis, "MOVE|4|4");
        assertEquals("MOVED|BLANCA|4|4", ana.getUltimo());
    }

    @Test
    void conTiempoElRelojQueArrancaEsElDeLasBlancas() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        enviar(ana, "CREATE|9|0.5|NEGRA|600|0|0|2");
        enviar(luis, "JOIN|1");

        assertTrue(luis.getUltimoQueEmpiezaPor("CLOCK").startsWith("CLOCK|BLANCA|"));
    }

    @Test
    void unHandicapQueNoExisteNoCreaLaPartida() {
        sala.entrar(ana, "ana", "a");

        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|0.5|NEGRA|0|0|0|1"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "CREATE|9|0.5|NEGRA|0|0|0|10"));
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void laPartidaGuardadaYSuRepeticionConservanElHandicap() {
        partidaConVentaja();
        enviar(luis, "MOVE|4|4");
        enviar(ana, "RESIGN");

        assertEquals(4, repo.getPartidas().get(0).getHandicap());
        Repeticion repeticion = repo.getRepeticion(1).orElseThrow();
        assertEquals(4, repeticion.getHandicap());
        // Y sobrevive al viaje por la red: el cliente la reconstruye igual
        Repeticion recibida = Repeticion.desdeMensaje(Mensaje.parsear(repeticion.aMensaje().toLinea()));
        assertEquals(4, recibida.getHandicap());
        assertEquals(Piedra.BLANCA, recibida.getMovimientos().get(0).getColor());
        assertEquals(new Point(4, 4), recibida.getMovimientos().get(0).getCasilla().orElseThrow());
    }

    @Test
    void enLaRevanchaConHandicapNoSeCambianLosColores() {
        partidaConVentaja();
        enviar(ana, "RESIGN");

        enviar(ana, "REMATCH");
        enviar(luis, "REMATCH");

        // ana sigue con negras y con sus 4 piedras
        assertEquals("START|2|9|0.5|ana|luis|NEGRA|0|0|0|4", ana.getUltimoQueEmpiezaPor("START"));
    }
}
