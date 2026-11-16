package es.uclm.go.server;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.ErrorBaseDatos;
import es.uclm.go.server.datos.RepositorioJugadores;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.Test;

import java.util.List;
import es.uclm.go.common.model.Piedra;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SalaTest {

    // Atributos
    private final RepositorioJugadores repo = new RepositorioMemoria();
    private final Sala sala = new Sala(repo);
    private final ParticipanteFalso ana = new ParticipanteFalso("ana");
    private final ParticipanteFalso luis = new ParticipanteFalso("luis");
    private final ParticipanteFalso eva = new ParticipanteFalso("eva");

    /** Envía a la sala una línea del protocolo como si la mandara p. */
    private void enviar(ParticipanteFalso p, String linea) {
        sala.procesar(p, Mensaje.parsear(linea));
    }

    /** ana y luis entran; ana crea una partida 9x9 con negras y luis se une. */
    private void partidaEmpezada() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        enviar(ana, "CREATE|9|7.5|NEGRA");
        enviar(luis, "JOIN|1");
        ana.limpiar();
        luis.limpiar();
    }

    // Entrar

    @Test
    void unJugadorNuevoEntraYSeRegistra() {
        assertTrue(sala.entrar(ana, "ana", "1234"));

        assertEquals(List.of(
                "LOGIN_OK|ana",
                "INFO|Bienvenido: te has registrado como jugador nuevo.",
                "PLAYERS|ana,SALA",
                "GAMES|"), ana.getRecibidos());
    }

    @Test
    void conLaContrasenaIncorrectaNoEntra() {
        repo.login("ana", "1234");

        assertFalse(sala.entrar(ana, "ana", "mala"));
        assertTrue(ana.getUltimo().startsWith("LOGIN_ERROR|"));
        assertTrue(sala.getNombresConectados().isEmpty());
    }

    @Test
    void noSePuedeEntrarDosVecesConElMismoNombre() {
        sala.entrar(ana, "ana", "a");
        ParticipanteFalso otraAna = new ParticipanteFalso("ana");

        assertFalse(sala.entrar(otraAna, "ana", "a"));
        assertTrue(otraAna.getUltimo().startsWith("LOGIN_ERROR|"));
    }

    @Test
    void unNombreNoValidoNoEntra() {
        assertFalse(sala.entrar(ana, "ana luis", "a"));
        assertFalse(sala.entrar(ana, "", "a"));
    }

    @Test
    void todosRecibenLaListaCuandoAlguienEntra() {
        sala.entrar(ana, "ana", "a");

        sala.entrar(luis, "luis", "l");

        assertTrue(ana.getRecibidos().contains("PLAYERS|ana,SALA;luis,SALA"));
    }

    // Partidas

    @Test
    void crearYUnirseActualizaLasListas() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");

        enviar(ana, "CREATE|9|7.5|NEGRA");
        assertTrue(luis.getRecibidos().contains("GAMES|1,ana,,9,ESPERANDO,0,0,0"));

        enviar(luis, "JOIN|1");
        assertTrue(luis.getRecibidos().contains("START|1|9|7.5|ana|luis|BLANCA|0|0|0"));
        assertTrue(ana.getRecibidos().contains("PLAYERS|ana,JUGANDO;luis,JUGANDO"));
        assertEquals("GAMES|1,ana,luis,9,JUGANDO,0,0,0", ana.getUltimo());
    }

    @Test
    void conAzarElCreadorRecibeUnColorDeVerdad() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");

        enviar(ana, "CREATE|13|6.5|AZAR");
        enviar(luis, "JOIN|1");

        String start = ana.getRecibidos().stream().filter(l -> l.startsWith("START|")).findFirst().orElse("");
        assertTrue(start.endsWith("|NEGRA|0|0|0") || start.endsWith("|BLANCA|0|0|0"));
    }

    @Test
    void unirseAUnaPartidaQueNoExisteDaError() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "JOIN|7");

        assertTrue(ana.getUltimo().startsWith("ERROR|"));
    }

    @Test
    void lasJugadasPasanALaPartida() {
        partidaEmpezada();

        enviar(ana, "MOVE|4|4");

        assertEquals("MOVED|NEGRA|4|4", luis.getUltimo());
    }

    @Test
    void datosMalEscritosLanzanExcepcionParaQueElHiloRespondaError() {
        partidaEmpezada();

        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "MOVE|cuatro|4"));
        assertThrows(IllegalArgumentException.class, () -> enviar(ana, "MOVE|4"));
        assertThrows(IllegalArgumentException.class, () -> enviar(eva, "CREATE|9|7.5|VERDE"));
    }

    @Test
    void alTerminarLaPartidaLosJugadoresVuelvenALaSala() {
        partidaEmpezada();

        enviar(ana, "RESIGN");

        assertTrue(luis.getRecibidos().contains("GAME_OVER|BLANCA|ABANDONO|0.0|0.0"));
        assertTrue(sala.getPartidas().isEmpty());
        assertTrue(ana.getRecibidos().contains("PLAYERS|ana,SALA;luis,SALA"));
        enviar(ana, "CREATE|9|7.5|BLANCA");   // ya puede crear otra
        assertEquals(1, sala.getPartidas().size());
    }

    @Test
    void siUnJugadorSeDesconectaGanaElOtro() {
        partidaEmpezada();

        sala.salir(luis);

        assertTrue(ana.getRecibidos().contains("GAME_OVER|NEGRA|DESCONEXION|0.0|0.0"));
        assertEquals(List.of("ana"), sala.getNombresConectados());
        assertEquals("GAMES|", ana.getUltimo());
        assertEquals(1, repo.getEstadisticas("ana").get().getGanadas());
    }

    @Test
    void unEspectadorPuedeMirarYSalirSinAfectarALaPartida() {
        partidaEmpezada();
        sala.entrar(eva, "eva", "e");

        enviar(eva, "WATCH|1");
        assertTrue(ana.getRecibidos().contains("PLAYERS|ana,JUGANDO;luis,JUGANDO;eva,MIRANDO"));

        enviar(eva, "LEAVE");
        assertEquals(1, sala.getPartidas().size());
        assertEquals("PLAYERS|ana,JUGANDO;luis,JUGANDO;eva,SALA", ana.getRecibidos().get(ana.getRecibidos().size() - 2));
    }

    // Chat, estadísticas y ranking

    @Test
    void elChatDeLaSalaNoLlegaALosQueJuegan() {
        partidaEmpezada();
        sala.entrar(eva, "eva", "e");
        ParticipanteFalso pablo = new ParticipanteFalso("pablo");
        sala.entrar(pablo, "pablo", "p");

        enviar(eva, "CHAT|hola a todos | ¿alguien juega?");

        assertEquals("CHAT|eva|hola a todos | ¿alguien juega?", pablo.getUltimo());
        assertFalse(ana.getUltimo().startsWith("CHAT|"));
    }

    @Test
    void quienEsperaRivalSigueEnElChatDeLaSala() {
        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "luis", "l");
        enviar(ana, "CREATE|9|7.5|NEGRA");   // ana espera rival: su ventana sigue siendo la sala

        enviar(ana, "CHAT|¿alguien se une?");
        assertEquals("CHAT|ana|¿alguien se une?", luis.getUltimo());
        assertEquals("CHAT|ana|¿alguien se une?", ana.getUltimo());   // se ve su propio mensaje

        enviar(luis, "CHAT|voy");
        assertEquals("CHAT|luis|voy", ana.getUltimo());
    }

    @Test
    void estadisticasYRanking() {
        partidaEmpezada();
        enviar(luis, "RESIGN");

        enviar(ana, "STATS");
        assertEquals("STATS|1|1|0|0|1216", ana.getUltimo());   // ganar a alguien de su mismo Elo: +16

        enviar(ana, "RANKING");
        assertEquals("RANKING|", ana.getUltimo());   // nadie tiene aún 5 partidas
    }

    @Test
    void pingRecibePong() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "PING");

        assertEquals("PONG", ana.getUltimo());
    }

    @Test
    void unClienteNoPuedeEnviarMensajesDelServidor() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "GAME_OVER|NEGRA|PUNTOS|1|0");

        assertTrue(ana.getUltimo().startsWith("ERROR|"));
    }

    // Oyente (la ventana del servidor)

    @Test
    void alPonerElOyenteRecibeEnseguidaLaFoto() {
        OyenteFalso oyente = new OyenteFalso();

        sala.setOyente(oyente);

        assertEquals(1, oyente.getAvisos());
        assertTrue(oyente.getConectados().isEmpty());
    }

    @Test
    void elOyenteSeEnteraDeQuienEntraYDeLaContrasenaIncorrecta() {
        OyenteFalso oyente = new OyenteFalso();
        sala.setOyente(oyente);

        sala.entrar(ana, "ana", "a");
        sala.entrar(luis, "ana", "otra");

        assertEquals(Map.of("ana", "SALA"), oyente.getConectados());
        assertEquals(List.of(
                "ana se ha registrado y ha entrado (desde prueba)",
                "ana: ya estaba conectado (intento desde prueba)"), oyente.getRegistro());
    }

    @Test
    void laFotoDeLaPartidaTieneJugadaYTurno() {
        OyenteFalso oyente = new OyenteFalso();
        sala.setOyente(oyente);
        partidaEmpezada();

        enviar(ana, "MOVE|4|4");

        ResumenPartida foto = oyente.getPartidas().get(0);
        assertEquals("ana", foto.getNegras());
        assertEquals("luis", foto.getBlancas());
        assertEquals(1, foto.getJugada());
        assertEquals(Piedra.BLANCA, foto.getTurno());
        assertEquals("JUGANDO", foto.getEstado());
        assertEquals("JUGANDO", oyente.getConectados().get("luis"));
    }

    @Test
    void elRegistroCuentaComoTerminaLaPartida() {
        OyenteFalso oyente = new OyenteFalso();
        sala.setOyente(oyente);
        partidaEmpezada();

        enviar(ana, "RESIGN");

        assertEquals("Partida 1 terminada: gana luis (ABANDONO)", oyente.getUltimoRegistro());
        assertTrue(oyente.getPartidas().isEmpty());
    }

    @Test
    void noSePuedeEliminarAUnJugadorConectado() {
        sala.entrar(ana, "ana", "a");
        repo.login("luis", "l");   // registrado, pero no conectado

        assertFalse(sala.eliminarJugador("ana"));
        assertTrue(sala.eliminarJugador("luis"));
        assertEquals(List.of("ana"), repo.getNombres());
    }

    // Base de datos caída

    @Test
    void siLaBBDDNoRespondeElLoginDaErrorYQuedaEnElRegistro() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        Sala conFallos = new Sala(roto);
        OyenteFalso oyente = new OyenteFalso();
        conFallos.setOyente(oyente);
        roto.romper();

        assertFalse(conFallos.entrar(ana, "ana", "a"));

        assertTrue(ana.getUltimo().startsWith("LOGIN_ERROR|El servidor no puede acceder a la base de datos"));
        assertTrue(conFallos.getNombresConectados().isEmpty());
        assertTrue(oyente.getUltimoRegistro().startsWith("Error de BBDD en el login de ana"));
    }

    @Test
    void siLaBBDDNoRespondeStatsYRankingDanErrorPeroSeSigueConectado() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        Sala conFallos = new Sala(roto);
        conFallos.entrar(ana, "ana", "a");
        roto.romper();

        conFallos.procesar(ana, Mensaje.parsear("STATS"));
        assertTrue(ana.getUltimo().startsWith("ERROR|El servidor no puede acceder a la base de datos"));
        conFallos.procesar(ana, Mensaje.parsear("RANKING"));
        assertTrue(ana.getUltimo().startsWith("ERROR|El servidor no puede acceder a la base de datos"));

        assertEquals(List.of("ana"), conFallos.getNombresConectados());
    }

    @Test
    void unaPartidaQueNoSePuedeGuardarTerminaYQuedaEnElRegistro() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        Sala conFallos = new Sala(roto);
        OyenteFalso oyente = new OyenteFalso();
        conFallos.setOyente(oyente);
        conFallos.entrar(ana, "ana", "a");
        conFallos.entrar(luis, "luis", "l");
        conFallos.procesar(ana, Mensaje.parsear("CREATE|9|7.5|NEGRA"));
        conFallos.procesar(luis, Mensaje.parsear("JOIN|1"));
        roto.romper();

        conFallos.procesar(ana, Mensaje.parsear("RESIGN"));

        assertTrue(oyente.getPartidas().isEmpty());   // la partida se ha quitado de la sala
        assertTrue(oyente.getUltimoRegistro().startsWith("No se pudo guardar la partida 1"));
    }

    @Test
    void eliminarConLaBBDDCaidaLanzaErrorBaseDatos() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        Sala conFallos = new Sala(roto);
        roto.romper();

        assertThrows(ErrorBaseDatos.class, () -> conFallos.eliminarJugador("ana"));
    }

    // Historial y repetición

    @Test
    void historyDevuelveLasPartidasDeQuienLoPide() {
        partidaEmpezada();
        enviar(ana, "MOVE|2|2");
        enviar(luis, "RESIGN");

        enviar(ana, "HISTORY");

        Mensaje m = Mensaje.parsear(ana.getUltimo());
        assertEquals(Comando.HISTORY, m.getComando());
        PartidaHistorial fila = PartidaHistorial.desdeElemento(m.getLista(0).get(0));
        assertEquals("luis", fila.getRival());
        assertEquals(PartidaHistorial.Resultado.GANADA, fila.getResultado());
        assertEquals(2, fila.getMovimientos());
    }

    @Test
    void sinPartidasElHistorialEstaVacio() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "HISTORY");

        assertEquals("HISTORY|", ana.getUltimo());
    }

    @Test
    void replayEnviaLaPartidaConSusMovimientos() {
        partidaEmpezada();
        enviar(ana, "MOVE|2|2");
        enviar(luis, "MOVE|6|6");
        enviar(ana, "RESIGN");

        enviar(luis, "REPLAY|1");

        Repeticion r = Repeticion.desdeMensaje(Mensaje.parsear(luis.getUltimo()));
        assertEquals("ana", r.getNegras());
        assertEquals(Piedra.BLANCA, r.getGanador());
        assertEquals(3, r.getMovimientos().size());
    }

    @Test
    void replayDeUnaPartidaQueNoExisteDaError() {
        sala.entrar(ana, "ana", "a");

        enviar(ana, "REPLAY|7");

        assertEquals("ERROR|No existe la partida 7.", ana.getUltimo());
    }

    @Test
    void historyYReplayConLaBBDDCaidaDanError() {
        RepositorioQueFalla roto = new RepositorioQueFalla();
        Sala conFallos = new Sala(roto);
        conFallos.entrar(ana, "ana", "a");
        roto.romper();

        conFallos.procesar(ana, Mensaje.parsear("HISTORY"));
        assertTrue(ana.getUltimo().startsWith("ERROR|El servidor no puede acceder a la base de datos"));
        conFallos.procesar(ana, Mensaje.parsear("REPLAY|1"));
        assertTrue(ana.getUltimo().startsWith("ERROR|El servidor no puede acceder a la base de datos"));
    }

    // Login fuera del cerrojo

    @Test
    void mientrasAlguienEntraLosDemasSiguenSiendoAtendidos() throws Exception {
        RepositorioLento lento = new RepositorioLento("ana");
        Sala conLogin = new Sala(lento);
        conLogin.entrar(luis, "luis", "l");
        luis.limpiar();

        Thread entrada = new Thread(() -> conLogin.entrar(ana, "ana", "a"));
        entrada.start();
        lento.esperarAQueEmpiece();               // ana está comprobando su contraseña...

        Thread otro = new Thread(() -> conLogin.procesar(luis, Mensaje.parsear("STATS")));
        otro.start();
        otro.join(2000);                          // ...y luis no tiene que esperar a que acabe
        assertFalse(otro.isAlive(), "STATS se ha quedado esperando al login de ana");
        assertTrue(luis.getUltimo().startsWith("STATS|"));

        lento.soltar();
        entrada.join(2000);
        assertEquals("LOGIN_OK|ana", ana.getRecibidos().get(0));
    }

    @Test
    void siOtroEntraConElMismoNombreMientrasSeComprobabaLaContrasenaSeRechaza() throws Exception {
        RepositorioLento lento = new RepositorioLento("ana");
        Sala conLogin = new Sala(lento);
        ParticipanteFalso otraAna = new ParticipanteFalso("ana");

        Thread entrada = new Thread(() -> conLogin.entrar(ana, "ana", "a"));
        entrada.start();
        lento.esperarAQueEmpiece();
        assertTrue(conLogin.entrar(otraAna, "ana", "a"));   // su login no es lento: entra antes

        lento.soltar();
        entrada.join(2000);

        assertEquals("LOGIN_ERROR|Ese jugador ya está conectado.", ana.getUltimo());
        assertEquals(List.of("ana"), conLogin.getNombresConectados());
    }
}