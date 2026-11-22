package es.uclm.go.web;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprueba que los ficheros que usan los tests de JavaScript ({@code src/test/js/*-cruce.json}) son
 * los que salen ahora de las reglas, el reloj y el protocolo de Java. Si cambian las reglas, hay que regenerarlos:
 * {@code ./mvnw test -pl go-servidor -Dtest=GeneradorCruceTest -Dcruce.regenerar=true}.
 */
class GeneradorCruceTest {

    // Constantes
    private static final Path CARPETA = Path.of("src", "test", "js");
    private static final String REGENERAR = "cruce.regenerar";

    // Metodos
    @Test
    void laPartidasCruceJsonCoincideConLasReglasDeJava() throws IOException {
        comprobar("partidas-cruce.json", GeneradorCruce.partidas());
    }

    @Test
    void elProtocoloCruceJsonCoincideConElProtocoloDeJava() throws IOException {
        comprobar("protocolo-cruce.json", GeneradorCruce.protocolo());
    }

    @Test
    void elRelojesCruceJsonCoincideConElRelojDeJava() throws IOException {
        comprobar("relojes-cruce.json", GeneradorCruce.relojes());
    }

    @Test
    void elRecuentosCruceJsonCoincideConElRecuentoDeJava() throws IOException {
        comprobar("recuentos-cruce.json", GeneradorCruce.recuentos());
    }

    @Test
    void laRepeticionesCruceJsonCoincideConElReproductorDeJava() throws IOException {
        comprobar("repeticiones-cruce.json", GeneradorCruce.repeticiones());
    }

    @Test
    void lasRepeticionesGeneradasTienenHandicapPasesAbandonoYCapturas() {
        String repeticiones = GeneradorCruce.repeticiones();
        assertTrue(repeticiones.contains(",ABANDONO,"), "falta un abandono");
        assertTrue(repeticiones.contains("|PUNTOS|"), "falta una partida por puntos");
        assertTrue(repeticiones.contains(",PASE,"), "faltan pases");
        assertTrue(repeticiones.matches("(?s).*,JUGADA,\\d+,\\d+,[1-9]\\d*,.*"), "faltan capturas");
        assertTrue(repeticiones.contains("\"fase\":\"RECUENTO\""), "falta un recuento");
    }

    @Test
    void losRecuentosGeneradosTienenTerritorioDeLosDosYPiedrasMuertas() {
        String recuentos = GeneradorCruce.recuentos();
        assertTrue(recuentos.matches("(?s).*\"territorio\":\"[^\"]*X[^\"]*\".*"), "falta territorio negro");
        assertTrue(recuentos.matches("(?s).*\"territorio\":\"[^\"]*O[^\"]*\".*"), "falta territorio blanco");
        assertTrue(recuentos.contains("\"muertas\":[[") && recuentos.contains("\"muertas\":[]"),
                "faltan recuentos con y sin piedras muertas");
    }

    @Test
    void lasPartidasGeneradasTienenCapturasKosYJugadasQueNoValen() {
        String partidas = GeneradorCruce.partidas();
        assertTrue(partidas.contains("\"motivo\":\"KO\""), "falta un ko");
        assertTrue(partidas.contains("\"motivo\":\"SUICIDIO\""), "falta un suicidio");
        assertTrue(partidas.contains("\"motivo\":\"CASILLA_OCUPADA\""), "falta una casilla ocupada");
        assertTrue(partidas.contains("\"motivo\":\"NO_ES_TU_TURNO\""), "falta un turno equivocado");
        assertTrue(partidas.contains("\"motivo\":\"FUERA_DEL_TABLERO\""), "falta una jugada fuera");
        assertTrue(partidas.contains("\"motivo\":\"PARTIDA_NO_EN_JUEGO\""), "falta una jugada con la partida parada");
        assertTrue(partidas.contains("\"fase\":\"RECUENTO\""), "falta un recuento");
        assertTrue(partidas.contains("\"capturadas\":[["), "faltan capturas");
    }

    @Test
    void sinCambiarNadaSaleSiempreLoMismo() {
        assertEquals(GeneradorCruce.partidas(), GeneradorCruce.partidas());
        assertEquals(GeneradorCruce.relojes(), GeneradorCruce.relojes());
        assertEquals(GeneradorCruce.protocolo(), GeneradorCruce.protocolo());
        assertEquals(GeneradorCruce.recuentos(), GeneradorCruce.recuentos());
        assertEquals(GeneradorCruce.repeticiones(), GeneradorCruce.repeticiones());
    }

    /** Compara el fichero subido con lo que sale ahora (o lo reescribe, si se pide). */
    private static void comprobar(String nombre, String esperado) throws IOException {
        Path fichero = CARPETA.resolve(nombre);
        if (Boolean.getBoolean(REGENERAR)) {
            Files.writeString(fichero, esperado, StandardCharsets.UTF_8);
            return;
        }
        String subido = Files.readString(fichero, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertEquals(esperado, subido, nombre + " ya no coincide con GoRules/Reloj/ScoreCalculator. "
                + "Regenéralo: ./mvnw test "
                + "-pl go-servidor -Dtest=GeneradorCruceTest -D" + REGENERAR + "=true");
    }
}
