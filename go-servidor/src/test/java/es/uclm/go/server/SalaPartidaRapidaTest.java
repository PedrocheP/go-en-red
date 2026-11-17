package es.uclm.go.server;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.PartidaTerminada;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** La partida rápida: el servidor busca rival. La lógica del Elo está probada en ColaEmparejamientoTest. */
class SalaPartidaRapidaTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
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
    void elPrimeroEsperaYCuandoLlegaOtroEmpiezaLaPartida() {
        enviar(ana, "QUICK|9|300|20|3");
        assertTrue(ana.getUltimo().startsWith("INFO|Buscando rival"));
        assertTrue(sala.getPartidas().isEmpty());
        assertEquals(1, sala.getPlanificador().getPendientes());   // el repaso periódico de la cola

        enviar(luis, "QUICK|9|300|20|3");

        String start = ana.getUltimoQueEmpiezaPor("START");
        assertTrue(start.startsWith("START|1|9|" + Protocol.formatearDecimal(Protocol.KOMI_PARTIDA_RAPIDA) + "|"));
        assertTrue(start.endsWith("|300|20|3|0"));
        assertTrue(luis.haRecibidoAlgoQueEmpiecePor("START|1|9|"));
        assertEquals("PLAYERS|ana,JUGANDO;luis,JUGANDO;eva,SALA", eva.getUltimoQueEmpiezaPor("PLAYERS"));
        assertEquals(1, sala.getPlanificador().getPendientes());   // solo la bandera: la cola está vacía
    }

    @Test
    void quienesQuierenCosasDistintasNoSeEmparejan() {
        enviar(ana, "QUICK|9|300|20|3");
        enviar(luis, "QUICK|19|300|20|3");
        enviar(eva, "QUICK|9");   // 9x9, pero sin límite de tiempo

        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void conEloMuyDistintoNoSeEmparejanDeEntrada() {
        for (int i = 0; i < 12; i++) {   // ana gana doce partidas a eva: su Elo se dispara
            java.time.LocalDateTime fin = java.time.LocalDateTime.now();
            repo.registrarPartida(new PartidaTerminada("ana", "eva", Piedra.NEGRA, Protocol.MOTIVO_ABANDONO, 9, 7.5,
                    null, fin.minusMinutes(1), fin, java.util.List.of()));
        }
        int diferencia = repo.getEstadisticas("ana").get().getElo() - repo.getEstadisticas("luis").get().getElo();
        assertTrue(diferencia > ColaEmparejamiento.MARGEN_INICIAL, "La diferencia de Elo es solo " + diferencia);

        enviar(ana, "QUICK|9");
        enviar(luis, "QUICK|9");

        assertTrue(sala.getPartidas().isEmpty());   // habrá que esperar a que crezca el margen
    }

    @Test
    void cancelarSacaDeLaColaYParaElRepaso() {
        enviar(ana, "QUICK|9");

        enviar(ana, "QUICK_CANCEL");

        assertTrue(ana.getUltimo().startsWith("INFO|Has dejado de buscar"));
        assertEquals(0, sala.getPlanificador().getPendientes());
        enviar(luis, "QUICK|9");
        assertTrue(sala.getPartidas().isEmpty());
    }

    @Test
    void quienSeVaOSePoneAJugarSaleDeLaCola() {
        enviar(ana, "QUICK|9");
        sala.salir(ana);
        enviar(eva, "QUICK|9");
        enviar(eva, "CREATE|9|7.5|NEGRA");

        enviar(luis, "QUICK|9");

        assertFalse(luis.haRecibidoAlgoQueEmpiecePor("START"));
    }

    @Test
    void desdeUnaPartidaNoSePuedeBuscarOtra() {
        enviar(ana, "CREATE|9|7.5|NEGRA");

        enviar(ana, "QUICK|9");

        assertTrue(ana.getUltimo().startsWith("ERROR|Ya estás en una partida"));
    }

    @Test
    void elTableroYElTiempoSeComprueban() {
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "QUICK|10"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "QUICK|9|60|30|0"));
    }
}
