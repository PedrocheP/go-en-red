package es.uclm.go.server.datos;

import es.uclm.go.common.model.Piedra;
import es.uclm.go.common.protocol.PartidaHistorial;
import es.uclm.go.common.protocol.Repeticion;
import es.uclm.go.server.datos.RepositorioJugadores.ResultadoLogin;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositorioMemoriaTest {

    /** Hace que "nombre" gane y pierda las partidas indicadas contra "rival". */
    private static void jugar(RepositorioJugadores repo, String nombre, int ganadas, int perdidas) {
        repo.login("rival", "x");
        for (int i = 0; i < ganadas; i++) {
            repo.registrarPartida(PartidasDePrueba.terminada(nombre, "rival", Piedra.NEGRA));
        }
        for (int i = 0; i < perdidas; i++) {
            repo.registrarPartida(PartidasDePrueba.terminada(nombre, "rival", Piedra.BLANCA));
        }
    }

    // Login

    @Test
    void unJugadorNuevoSeRegistraAutomaticamente() {
        RepositorioJugadores repo = new RepositorioMemoria();

        assertEquals(ResultadoLogin.REGISTRADO, repo.login("ana", "1234"));
        assertTrue(repo.getEstadisticas("ana").isPresent());
        assertEquals(0, repo.getEstadisticas("ana").get().getPartidas());
    }

    @Test
    void conLaContrasenaCorrectaEntra() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "1234");

        assertEquals(ResultadoLogin.CORRECTO, repo.login("ana", "1234"));
    }

    @Test
    void conOtraContrasenaDaErrorYNoLaCambia() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "1234");

        assertEquals(ResultadoLogin.CONTRASENA_INCORRECTA, repo.login("ana", "4321"));
        assertEquals(ResultadoLogin.CORRECTO, repo.login("ana", "1234"));
    }

    @Test
    void unJugadorQueNoExisteNoTieneEstadisticas() {
        RepositorioJugadores repo = new RepositorioMemoria();

        assertTrue(repo.getEstadisticas("nadie").isEmpty());
    }

    // Resultados

    @Test
    void unaVictoriaDeNegrasSeApuntaALosDos() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));

        assertEquals(1, repo.getEstadisticas("ana").get().getGanadas());
        assertEquals(1, repo.getEstadisticas("luis").get().getPerdidas());
    }

    @Test
    void unEmpateSeApuntaALosDos() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.VACIA));

        assertEquals(1, repo.getEstadisticas("ana").get().getEmpatadas());
        assertEquals(1, repo.getEstadisticas("luis").get().getEmpatadas());
    }

    @Test
    void siUnJugadorFueEliminadoSeApuntaSoloAlOtro() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        repo.eliminar("luis");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.BLANCA));

        assertEquals(1, repo.getEstadisticas("ana").get().getPerdidas());
        assertTrue(repo.getEstadisticas("luis").isEmpty());
    }

    @Test
    void guardaLasPartidasEnOrden() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));
        repo.registrarPartida(PartidasDePrueba.terminada("luis", "ana", Piedra.VACIA));

        List<PartidaTerminada> partidas = repo.getPartidas();
        assertEquals(2, partidas.size());
        assertEquals(Piedra.NEGRA, partidas.get(0).getGanador());
        assertEquals("luis", partidas.get(1).getNegras());
    }

    // Ranking

    @Test
    void rankingOrdenadoPorPorcentajeYConMinimoDePartidas() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        repo.login("eva", "e");
        jugar(repo, "ana", 3, 2);    // 60 %
        jugar(repo, "luis", 5, 0);   // 100 %
        jugar(repo, "eva", 4, 0);    // 100 %, pero solo 4 partidas: no entra

        List<Estadisticas> ranking = repo.ranking();

        // "rival" ha jugado 14 partidas y ganado 2 (14 %): entra el último
        assertEquals(3, ranking.size());
        assertEquals("luis", ranking.get(0).getNombre());
        assertEquals("ana", ranking.get(1).getNombre());
        assertEquals("rival", ranking.get(2).getNombre());
    }

    @Test
    void aIgualPorcentajeVaPrimeroQuienTieneMasVictorias() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        jugar(repo, "ana", 5, 5);     // 50 %, 5 victorias
        jugar(repo, "luis", 10, 10);  // 50 %, 10 victorias

        List<String> orden = new ArrayList<>();
        for (Estadisticas e : repo.ranking()) {
            orden.add(e.getNombre());
        }

        // "rival" también está al 50 % (15 de 30), así que solo comparamos a ana y luis
        assertTrue(orden.indexOf("luis") < orden.indexOf("ana"));
    }

    // Nombres y eliminar

    @Test
    void nombresEnOrdenAlfabeticoSinDistinguirMayusculas() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("luis", "l");
        repo.login("Ana", "a");
        repo.login("eva", "e");

        assertEquals(List.of("Ana", "eva", "luis"), repo.getNombres());
    }

    @Test
    void eliminarUnJugador() {
        RepositorioJugadores repo = new RepositorioMemoria();
        repo.login("ana", "a");

        assertTrue(repo.eliminar("ana"));
        assertFalse(repo.eliminar("ana"));
        assertTrue(repo.getNombres().isEmpty());
        assertEquals(ResultadoLogin.REGISTRADO, repo.login("ana", "otra"));   // puede volver a registrarse
    }

    // Ficha, historial y repetición

    @Test
    void laFichaTieneLaFechaDeRegistroYElUltimoAcceso() {
        RepositorioMemoria repo = new RepositorioMemoria();
        LocalDateTime antes = LocalDateTime.now();
        repo.login("ana", "a");

        FichaJugador ficha = repo.getFicha("ana").get();

        assertFalse(ficha.getFechaRegistro().isBefore(antes));
        assertFalse(ficha.getUltimoAcceso().get().isBefore(ficha.getFechaRegistro()));
        assertEquals(0, ficha.getEstadisticas().getPartidas());
        assertTrue(repo.getFicha("nadie").isEmpty());
    }

    @Test
    void elHistorialVaDeLaMasRecienteALaMasAntiguaYRespetaElMaximo() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));     // 1
        repo.registrarPartida(PartidasDePrueba.terminada("luis", "ana", Piedra.NEGRA));     // 2
        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.VACIA));     // 3

        List<PartidaHistorial> deAna = repo.historial("ana", 10);

        assertEquals(List.of(3, 2, 1), List.of(deAna.get(0).getId(), deAna.get(1).getId(), deAna.get(2).getId()));
        assertEquals(PartidaHistorial.Resultado.EMPATADA, deAna.get(0).getResultado());
        assertEquals(PartidaHistorial.Resultado.PERDIDA, deAna.get(1).getResultado());
        assertEquals(Piedra.BLANCA, deAna.get(1).getMiColor());
        assertEquals("luis", deAna.get(1).getRival());
        assertEquals(PartidaHistorial.Resultado.GANADA, deAna.get(2).getResultado());
        assertEquals(2, repo.historial("ana", 2).size());
        assertTrue(repo.historial("eva", 10).isEmpty());
    }

    @Test
    void laRepeticionTieneLosMovimientosYLosNombres() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.BLANCA));

        Repeticion r = repo.getRepeticion(1).get();

        assertEquals("ana", r.getNegras());
        assertEquals("luis", r.getBlancas());
        assertEquals(Piedra.BLANCA, r.getGanador());
        assertTrue(repo.getRepeticion(2).isEmpty());
        assertTrue(repo.getRepeticion(0).isEmpty());
    }

    @Test
    void alEliminarUnJugadorSusPartidasSeQuedanSinSuNombre() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");
        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));

        repo.eliminar("ana");
        repo.login("ana", "otra");   // alguien nuevo con el mismo nombre

        assertEquals("", repo.getRepeticion(1).get().getNegras());
        assertEquals("", repo.historial("luis", 10).get(0).getRival());
        assertTrue(repo.historial("ana", 10).isEmpty());
    }

    @Test
    void elEloSeCalculaYQuedaEnElHistorial() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");
        repo.login("luis", "l");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));

        assertEquals(1216, repo.getEstadisticas("ana").get().getElo());
        assertEquals(1184, repo.getEstadisticas("luis").get().getElo());
        PartidaHistorial deLuis = repo.historial("luis", 1).get(0);
        assertEquals(1184, deLuis.getElo().getAsInt());
        assertEquals(-16, deLuis.getCambioElo().getAsInt());
    }

    @Test
    void siUnJugadorYaNoEstaRegistradoNoSeCalculaElElo() {
        RepositorioMemoria repo = new RepositorioMemoria();
        repo.login("ana", "a");

        repo.registrarPartida(PartidasDePrueba.terminada("ana", "luis", Piedra.NEGRA));   // luis no existe

        assertEquals(1200, repo.getEstadisticas("ana").get().getElo());
        assertTrue(repo.historial("ana", 1).get(0).getElo().isEmpty());
    }
}
