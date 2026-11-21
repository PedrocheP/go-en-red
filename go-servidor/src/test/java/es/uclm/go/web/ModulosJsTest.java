package es.uclm.go.web;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Lanza los tests de los módulos JavaScript del cliente web ({@code src/test/js/*.test.mjs}) con
 * {@code node --test}, para que {@code ./mvnw test} los ejecute junto a los demás. Hace falta Node 22
 * o más moderno (los módulos son ES con la extensión .js, sin package.json). Sin Node se saltan, salvo
 * en la integración continua (variable {@code CI}), donde la falta de Node es un error. Además comprueba con
 * {@code node --check} que todos los módulos de la página ({@code src/main/resources/web/*.js}) se entienden.
 */
class ModulosJsTest {

    // Constantes
    private static final Path CARPETA = Path.of("src", "test", "js");
    private static final Path MODULOS = Path.of("src", "main", "resources", "web");
    private static final int NODE_MINIMO = 22;
    private static final int ESPERA_MAXIMA_S = 120;
    private static final Pattern VERSION = Pattern.compile("v(\\d+)\\.");

    // Metodos
    @Test
    void todosLosTestsDeLosModulosJsPasan() throws Exception {
        Assumptions.assumeTrue(nodeSirve(), "Sin Node " + NODE_MINIMO + " o más moderno: se saltan los tests de JS");
        List<String> ordenes = new ArrayList<>(List.of("node", "--test"));
        try (Stream<Path> ficheros = Files.list(CARPETA)) {
            ficheros.filter(f -> f.getFileName().toString().endsWith(".test.mjs")).sorted()
                    .forEach(f -> ordenes.add(f.toString()));
        }
        assertFalse(ordenes.size() == 2, "No hay ningún *.test.mjs en " + CARPETA);

        // La salida va a un fichero (no a una tubería) para poder esperar con plazo sin que se atasque
        Path salida = Files.createTempFile("modulos-js", ".txt");
        try {
            Process proceso = new ProcessBuilder(ordenes).redirectErrorStream(true).redirectOutput(salida.toFile())
                    .start();
            if (!proceso.waitFor(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                fail("Los tests de JavaScript tardan más de " + ESPERA_MAXIMA_S + " s:\n" + Files.readString(salida));
            }
            assertEquals(0, proceso.exitValue(), "Fallan los tests de JavaScript:\n" + Files.readString(salida));
        } finally {
            Files.deleteIfExists(salida);
        }
    }

    /**
     * Los módulos que no tienen tests en Node (app.js usa el DOM nada más cargarse) también tienen que estar bien
     * escritos: un nombre declarado dos veces, por ejemplo, deja la página en blanco sin que falle nada más.
     */
    @Test
    void todosLosModulosJsDeLaPaginaSeEntiendenSinErrores() throws Exception {
        Assumptions.assumeTrue(nodeSirve(), "Sin Node " + NODE_MINIMO + " o más moderno: se salta");
        List<Path> modulos;
        try (Stream<Path> ficheros = Files.list(MODULOS)) {
            modulos = ficheros.filter(f -> f.getFileName().toString().endsWith(".js")).sorted().toList();
        }
        assertFalse(modulos.isEmpty(), "No hay ningún .js en " + MODULOS);
        for (Path modulo : modulos) {
            Process proceso = new ProcessBuilder("node", "--check", modulo.toString()).redirectErrorStream(true)
                    .start();
            String salida = new String(proceso.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!proceso.waitFor(ESPERA_MAXIMA_S, TimeUnit.SECONDS)) {
                proceso.destroyForcibly();
                fail("node --check tarda demasiado con " + modulo);
            }
            assertEquals(0, proceso.exitValue(), modulo + " tiene errores de sintaxis:\n" + salida);
        }
    }

    /** @return true si hay un Node suficientemente moderno; en la CI, si no lo hay, falla en vez de saltarse */
    private static boolean nodeSirve() {
        boolean enLaCi = System.getenv("CI") != null;
        try {
            Process proceso = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
            String version = new String(proceso.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            proceso.waitFor(ESPERA_MAXIMA_S, TimeUnit.SECONDS);
            Matcher m = VERSION.matcher(version);
            boolean sirve = m.find() && Integer.parseInt(m.group(1)) >= NODE_MINIMO;
            if (!sirve && enLaCi) {
                fail("La CI necesita Node " + NODE_MINIMO + " o más moderno y tiene " + version);
            }
            return sirve;
        } catch (IOException e) {
            if (enLaCi) {
                fail("La CI necesita Node " + NODE_MINIMO + " o más moderno y no encuentra «node»: " + e.getMessage());
            }
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
