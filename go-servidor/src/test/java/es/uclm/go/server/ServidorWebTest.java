package es.uclm.go.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServidorWebTest {

    private static final String SUMA = "a".repeat(64);

    @TempDir
    Path carpeta;
    private ServidorWeb web;
    private final HttpClient cliente = HttpClient.newHttpClient();

    @BeforeEach
    void arrancar() throws Exception {
        Files.writeString(carpeta.resolve("go-cliente-3.0.0.msi"), "contenido del msi");
        Files.writeString(carpeta.resolve("SHA256SUMS.txt"), SUMA + "  go-cliente-3.0.0.msi\n");
        Files.writeString(carpeta.resolve(".oculto"), "no");
        web = new ServidorWeb(0, carpeta, 5000);
        web.iniciar();
    }

    @AfterEach
    void parar() {
        web.detener();
    }

    private HttpResponse<String> pedir(String metodo, String ruta) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + web.getPuerto() + ruta))
                .method(metodo, HttpRequest.BodyPublishers.noBody()).build();
        return cliente.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    @Test
    void laPaginaListaLosInstaladoresConSuSuma() throws Exception {
        HttpResponse<String> r = pedir("GET", "/");
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("go-cliente-3.0.0.msi"));
        assertTrue(r.body().contains(SUMA));
        assertFalse(r.body().contains("SHA256SUMS.txt"));
        assertFalse(r.body().contains(".oculto"));
        assertTrue(r.body().contains("127.0.0.1"));
    }

    @Test
    void descargaUnArchivoDeLaLista() throws Exception {
        HttpResponse<String> r = pedir("GET", "/descargas/go-cliente-3.0.0.msi");
        assertEquals(200, r.statusCode());
        assertEquals("contenido del msi", r.body());
        assertTrue(r.headers().firstValue("Content-Disposition").orElse("").contains("attachment"));
        assertEquals(200, pedir("HEAD", "/descargas/go-cliente-3.0.0.msi").statusCode());
    }

    @Test
    void noSirveNadaFueraDeLaLista() throws Exception {
        Files.createDirectory(carpeta.resolve("sub"));
        assertEquals(404, pedir("GET", "/descargas/no-existe").statusCode());
        assertEquals(404, pedir("GET", "/descargas/.oculto").statusCode());
        assertEquals(404, pedir("GET", "/descargas/SHA256SUMS.txt").statusCode());
        assertEquals(404, pedir("GET", "/descargas/sub").statusCode());
        assertEquals(404, pedir("GET", "/descargas/..%2Fpom.xml").statusCode());
        assertEquals(404, pedir("GET", "/otra").statusCode());
        assertEquals(405, pedir("POST", "/").statusCode());
    }

    @Test
    void sinCarpetaDiceQueNoHayInstaladores() {
        String html = ServidorWeb.pagina(new ServidorWeb(0, carpeta.resolve("nada"), 5000).listar(), "", 5000);
        assertTrue(html.contains("Todavía no hay instaladores"));
    }

    @Test
    void leeSumasEnLosDosFormatosYEscapaElHtml() throws Exception {
        Path f = carpeta.resolve("otras.txt");
        Files.writeString(f, SUMA + " *uno.deb\nbasura\n" + "B".repeat(64) + "  dos.dmg\n");
        Map<String, String> sumas = ServidorWeb.leerSumas(f);
        assertEquals(SUMA, sumas.get("uno.deb"));
        assertEquals("b".repeat(64), sumas.get("dos.dmg"));
        assertEquals(2, sumas.size());
        assertTrue(ServidorWeb.leerSumas(carpeta.resolve("no-hay")).isEmpty());
        String html = ServidorWeb.pagina(List.of(new ServidorWeb.Archivo("<b>.deb", 1, "")), "x\"y", 5000);
        assertFalse(html.contains("<b>.deb"));
        assertTrue(html.contains("&lt;b&gt;.deb"));
    }

    @Test
    void sacaElNombreDelHostSinPuerto() {
        assertEquals("homelab.ts.net", ServidorWeb.nombreDelHost("homelab.ts.net:8080"));
        assertEquals("homelab.ts.net", ServidorWeb.nombreDelHost("homelab.ts.net"));
        assertEquals("[::1]", ServidorWeb.nombreDelHost("[::1]:8080"));
        assertEquals("", ServidorWeb.nombreDelHost(null));
        assertEquals("application/pdf", ServidorWeb.tipo("a.PDF"));
        assertEquals("Windows (instalador)", ServidorWeb.descripcion("x.msi"));
        assertEquals("", ServidorWeb.descripcion("x.bin"));
    }
}
