package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Los bots residentes: viven en la sala y juegan contra quien les rete. */
class BotResidenteTest {

    // Atributos
    private final RepositorioMemoria repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private BotResidente bot;

    @AfterEach
    void cerrar() {
        if (bot != null) {
            bot.cerrar();
        }
        sala.cerrar();
    }

    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    /** Un bot del nivel Fácil (piensa al instante) en la sala, y ana dentro. */
    private void botYAna() {
        bot = new BotResidente(BotResidente.Nivel.FACIL, sala, 50);
        assertTrue(bot.iniciar());
        sala.entrar(ana, "ana", "a");
    }

    /** Espera, como mucho cinco segundos, a que se cumpla una condición. */
    private static boolean esperarA(BooleanSupplier condicion) throws InterruptedException {
        long limite = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < limite) {
            if (condicion.getAsBoolean()) {
                return true;
            }
            Thread.sleep(10);
        }
        return condicion.getAsBoolean();
    }

    @Test
    void entraEnLaSalaConSuCuentaYSuNombreEspecial() throws InterruptedException {
        botYAna();

        assertTrue(sala.getNombresConectados().contains("IA·Fácil"));
        assertTrue(repo.getNombres().contains("IA·Fácil"));
        assertTrue(esperarA(() -> bot.getElo() > 0), "No ha recibido sus estadísticas");
        assertEquals(1, sala.getBots().size());

        // Ninguna persona puede entrar con su nombre
        ParticipanteFalso impostor = new ParticipanteFalso("x");
        assertFalse(sala.entrar(impostor, "IA·Fácil", BotResidente.SECRETO));
    }

    @Test
    void aceptaElRetoYContestaACadaJugada() throws InterruptedException {
        botYAna();

        enviar(ana, "CHALLENGE|IA·Fácil|9|7.5|NEGRA");
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("START")), "El bot no ha aceptado el reto");
        assertEquals("START|1|9|7.5|ana|IA·Fácil|NEGRA|0|0|0|0", ana.getUltimoQueEmpiezaPor("START"));

        enviar(ana, "MOVE|4|4");
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("MOVED|BLANCA")), "El bot no ha jugado");
        enviar(ana, "MOVE|2|2");
        assertTrue(esperarA(() -> sala.getPartidas().get(0).getEstado().getNumeroJugada() == 4));
    }

    @Test
    void siLlevaNegrasEmpiezaElSolo() throws InterruptedException {
        botYAna();

        enviar(ana, "CHALLENGE|IA·Fácil|9|7.5|BLANCA");

        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("MOVED|NEGRA")));
    }

    @Test
    void trasLaPartidaQuedaLibreYAceptaLaRevancha() throws InterruptedException {
        botYAna();
        enviar(ana, "CHALLENGE|IA·Fácil|9|7.5|NEGRA");
        assertTrue(esperarA(() -> !sala.getPartidas().isEmpty()));

        enviar(ana, "RESIGN");
        assertTrue(esperarA(() -> sala.getPartidas().isEmpty()));
        enviar(ana, "REMATCH");

        assertTrue(esperarA(() -> ana.getUltimoQueEmpiezaPor("START").startsWith("START|2|")), "No hay revancha");
        assertEquals("START|2|9|7.5|IA·Fácil|ana|BLANCA|0|0|0|0", ana.getUltimoQueEmpiezaPor("START"));
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("MOVED|NEGRA")));   // y ahora empieza él
    }

    @Test
    void siNadieAparecePartidaRapidaContraElBot() throws InterruptedException {
        botYAna();
        sala.setEsperaAntesDeBot(300);

        enviar(ana, "QUICK|9");

        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("START")), "No le ha tocado el bot");
        assertTrue(ana.getUltimoQueEmpiezaPor("START").contains("IA·Fácil"));
    }

    @Test
    void enElRecuentoMarcaYAcepta() throws InterruptedException {
        botYAna();
        enviar(ana, "CHALLENGE|IA·Fácil|9|7.5|NEGRA");
        assertTrue(esperarA(() -> !sala.getPartidas().isEmpty()));
        enviar(ana, "PASS");
        assertTrue(esperarA(() -> ana.getRecibidos().size() > 0
                && sala.getPartidas().get(0).getEstado().getNumeroJugada() == 2));

        // Si el bot ha jugado, ana pasa otra vez hasta que el bot pase también
        for (int i = 0; i < 40 && !sala.getPartidas().isEmpty()
                && sala.getPartidas().get(0).getEstadoTexto().equals("JUGANDO"); i++) {
            int antes = sala.getPartidas().get(0).getEstado().getNumeroJugada();
            if (sala.getPartidas().get(0).getEstado().getTurno() == es.uclm.go.common.model.Piedra.NEGRA) {
                enviar(ana, "PASS");
            }
            esperarA(() -> sala.getPartidas().isEmpty()
                    || sala.getPartidas().get(0).getEstado().getNumeroJugada() > antes + 1
                    || !sala.getPartidas().get(0).getEstadoTexto().equals("JUGANDO"));
        }
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("ACCEPTED|BLANCA")), "El bot no ha aceptado");
        enviar(ana, "ACCEPT");
        assertTrue(esperarA(() -> ana.haRecibidoAlgoQueEmpiecePor("GAME_OVER")));
    }
}
