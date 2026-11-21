package es.uclm.go.server;

import es.uclm.go.common.protocol.Protocol;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServidorWebTest {

    private static final String SUMA = "a".repeat(64);
    private static final int ESPERA_MS = 5_000;

    @TempDir
    Path carpeta;
    private GoServer juego;
    private ServidorWeb web;
    private final HttpClient cliente = HttpClient.newHttpClient();

    @BeforeEach
    void arrancar() throws Exception {
        Files.writeString(carpeta.resolve("go-cliente-3.0.0.msi"), "contenido del msi");
        Files.writeString(carpeta.resolve("SHA256SUMS.txt"), SUMA + "  go-cliente-3.0.0.msi\n");
        Files.writeString(carpeta.resolve(".oculto"), "no");
        Files.writeString(carpeta.resolve("con espacio.msi"), "no");
        juego = new GoServer(0, new RepositorioMemoria());
        juego.iniciar();
        web = new ServidorWeb(0, carpeta, 5000, juego);
        web.iniciar();
    }

    @AfterEach
    void parar() {
        web.detener();
        juego.detener();
    }

    private HttpResponse<String> pedir(String metodo, String ruta) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + web.getPuerto() + ruta))
                .method(metodo, HttpRequest.BodyPublishers.noBody()).build();
        return cliente.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String cabecera(HttpResponse<?> r, String nombre) {
        return r.headers().firstValue(nombre).orElse("");
    }

    /** Envía bytes a mano por un socket, cierra su salida y devuelve todo lo que conteste hasta que cierre. */
    private static String enCrudo(ServidorWeb servidor, String peticion) throws IOException {
        try (Socket s = new Socket("127.0.0.1", servidor.getPuerto())) {
            s.setSoTimeout(ESPERA_MS);
            s.getOutputStream().write(peticion.getBytes(StandardCharsets.ISO_8859_1));
            s.shutdownOutput();   // «ya no envío más»: el servidor ve el final
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void laRaizEsElClienteWebConLasCabecerasDeSeguridad() throws Exception {
        HttpResponse<String> r = pedir("GET", "/");
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("Go en red"));
        assertTrue(r.body().contains("href=\"/descargas/\""));
        assertTrue(r.body().contains("src=\"/app.js\""));
        assertTrue(r.body().contains("href=\"/app.css\""));
        assertFalse(r.body().contains("<script>"));   // nada en línea: la política no lo dejaría
        assertFalse(r.body().contains(" style="));
        assertFalse(r.body().contains(" onclick="));
        assertEquals("text/html; charset=utf-8", cabecera(r, "Content-Type"));
        assertEquals("nosniff", cabecera(r, "X-Content-Type-Options"));
        assertEquals(ServidorWeb.POLITICA_CONTENIDO, cabecera(r, "Content-Security-Policy"));
        assertTrue(cabecera(r, "Content-Security-Policy").contains("default-src 'self'"));
        assertEquals("no-cache", cabecera(r, "Cache-Control"));
        assertFalse(cabecera(r, "Date").isEmpty());
        HttpResponse<String> h = pedir("HEAD", "/");
        assertEquals(200, h.statusCode());
        assertEquals("", h.body());
        assertEquals(cabecera(r, "Content-Length"), cabecera(h, "Content-Length"));
    }

    @Test
    void sirveLosFicherosDeLaCarpetaWebConSuTipo() throws Exception {
        HttpResponse<String> css = pedir("GET", "/pagina.css");
        assertEquals(200, css.statusCode());
        assertEquals("text/css; charset=utf-8", cabecera(css, "Content-Type"));
        HttpResponse<String> js = pedir("GET", "/prueba-del-test.js?v=2");
        assertEquals(200, js.statusCode());
        assertEquals("text/javascript; charset=utf-8", cabecera(js, "Content-Type"));
        assertTrue(js.body().contains("ServidorWebTest"));
        assertEquals(200, pedir("GET", "/index.html").statusCode());
        // La página y todos los módulos que importa tienen que estar (si falta uno, el cliente no arranca)
        for (String modulo : new String[] {"app.js", "conexion.js", "sala.js", "protocolo.js", "reglas.js", "reloj.js",
            "partida.js", "recuento.js", "tablero.js", "app.css"}) {
            assertEquals(200, pedir("GET", "/" + modulo).statusCode(), modulo);
        }
        assertTrue(pedir("GET", "/conexion.js").body().contains("WebSocket"));
    }

    @Test
    void laPwaSeSirveCompletaYElServiceWorkerSoloGuardaFicherosQueExisten() throws Exception {
        HttpResponse<String> manifiesto = pedir("GET", "/manifest.webmanifest");
        assertEquals(200, manifiesto.statusCode());
        assertEquals("application/manifest+json", cabecera(manifiesto, "Content-Type"));
        assertTrue(manifiesto.body().contains("\"display\": \"standalone\""));
        assertTrue(manifiesto.body().contains("\"purpose\": \"maskable\""));
        assertTrue(pedir("GET", "/").body().contains("rel=\"manifest\""));
        for (String icono : new String[] {"icono-192.png", "icono-512.png", "icono-maskable-512.png"}) {
            assertTrue(manifiesto.body().contains("/" + icono), icono);
            assertEquals(200, pedir("GET", "/" + icono).statusCode(), icono);
        }
        HttpResponse<String> sw = pedir("GET", "/sw.js");
        assertEquals(200, sw.statusCode());
        assertEquals("text/javascript; charset=utf-8", cabecera(sw, "Content-Type"));
        assertTrue(sw.body().contains("'/ws'") && sw.body().contains("/descargas"));
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("const FICHEROS = \\[(.*?)\\];", java.util.regex.Pattern.DOTALL).matcher(sw.body());
        assertTrue(m.find());
        java.util.regex.Matcher rutas = java.util.regex.Pattern.compile("'(/[^']*)'").matcher(m.group(1));
        int cuantas = 0;
        while (rutas.find()) {
            assertEquals(200, pedir("GET", rutas.group(1)).statusCode(), rutas.group(1));
            cuantas++;
        }
        assertTrue(cuantas >= 12);
    }

    @Test
    void noSirveNadaFueraDeLaCarpetaWebNiConNombresRaros() throws Exception {
        assertEquals(404, pedir("GET", "/db.properties").statusCode());   // está en la raíz del classpath
        assertEquals(404, pedir("GET", "/logback.xml").statusCode());
        assertEquals(404, pedir("GET", "/Index.html").statusCode());
        assertEquals(404, pedir("GET", "/sin-punto").statusCode());
        assertEquals(404, pedir("GET", "/no-existe.js").statusCode());
        assertEquals(404, pedir("GET", "/web/index.html").statusCode());
        assertEquals(404, pedir("GET", "/..%2Fdb.properties").statusCode());
        assertEquals(404, pedir("GET", "/%2e%2e/db.properties").statusCode());
        assertEquals(404, pedir("GET", "/.js").statusCode());
    }

    @Test
    void laPaginaDeDescargaListaLosInstaladoresConSuSuma() throws Exception {
        HttpResponse<String> r = pedir("GET", "/descargas/");
        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("go-cliente-3.0.0.msi"));
        assertTrue(r.body().contains(SUMA));
        assertTrue(r.body().contains("href=\"/\""));   // «Jugar en el navegador»
        assertTrue(r.body().contains("/pagina.css"));
        assertFalse(r.body().contains("<style"));   // la política no dejaría aplicarlo
        assertFalse(r.body().contains("SHA256SUMS.txt"));
        assertFalse(r.body().contains(".oculto"));
        assertFalse(r.body().contains("con espacio"));
        assertTrue(r.body().contains("127.0.0.1"));
        HttpResponse<String> sinBarra = pedir("GET", "/descargas");
        assertEquals(301, sinBarra.statusCode());
        assertEquals("/descargas/", cabecera(sinBarra, "Location"));
    }

    @Test
    void descargaUnArchivoDeLaLista() throws Exception {
        HttpResponse<String> r = pedir("GET", "/descargas/go-cliente-3.0.0.msi");
        assertEquals(200, r.statusCode());
        assertEquals("contenido del msi", r.body());
        assertEquals("attachment; filename=\"go-cliente-3.0.0.msi\"", cabecera(r, "Content-Disposition"));
        assertEquals("application/octet-stream", cabecera(r, "Content-Type"));
        HttpResponse<String> h = pedir("HEAD", "/descargas/go-cliente-3.0.0.msi");
        assertEquals(200, h.statusCode());
        assertEquals("17", cabecera(h, "Content-Length"));
        assertEquals("", h.body());
    }

    @Test
    void noDescargaNadaFueraDeLaLista() throws Exception {
        Files.createDirectory(carpeta.resolve("sub"));
        assertEquals(404, pedir("GET", "/descargas/no-existe").statusCode());
        assertEquals(404, pedir("GET", "/descargas/.oculto").statusCode());
        assertEquals(404, pedir("GET", "/descargas/SHA256SUMS.txt").statusCode());
        assertEquals(404, pedir("GET", "/descargas/sub").statusCode());
        assertEquals(404, pedir("GET", "/descargas/con%20espacio.msi").statusCode());
        assertEquals(404, pedir("GET", "/descargas/..%2Fpom.xml").statusCode());
        assertEquals(404, pedir("GET", "/otra").statusCode());
    }

    @Test
    void soloAtiendeGetYHead() throws Exception {
        HttpResponse<String> r = pedir("POST", "/");
        assertEquals(405, r.statusCode());
        assertEquals("GET, HEAD", cabecera(r, "Allow"));
        assertEquals(405, pedir("PUT", "/descargas/go-cliente-3.0.0.msi").statusCode());
        assertEquals(405, pedir("DELETE", "/").statusCode());
    }

    @Test
    void elCuatrocientosCincoLlegaAunqueLaPeticionTraigaUnCuerpo() throws Exception {
        // El servidor no usa el cuerpo: si cerrara de golpe con él a medio llegar, el RST se comería la respuesta.
        // Descarta hasta 64 KiB con calma; con un cuerpo mayor cortaría y la respuesta dependería de la carrera
        byte[] cuerpo = new byte[32 * 1024];
        for (int i = 0; i < 3; i++) {
            HttpRequest r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + web.getPuerto() + "/"))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo)).build();
            assertEquals(405, cliente.send(r, HttpResponse.BodyHandlers.ofString()).statusCode());
        }
    }

    @Test
    void elHeadDelWebSocketNoLlevaCuerpo() throws Exception {
        String r = enCrudo(web, "HEAD /ws HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
        assertTrue(r.startsWith("HTTP/1.1 405 "), r);
        assertTrue(r.endsWith("\r\n\r\n"), "Lleva cuerpo: " + r);
    }

    @Test
    void contestaCuatrocientosALasPeticionesMalas() throws Exception {
        assertTrue(enCrudo(web, "basura\r\n\r\n").startsWith("HTTP/1.1 400 Bad Request\r\n"));
        assertTrue(enCrudo(web, "GET / HTTP/1.1\r\n\r\n").startsWith("HTTP/1.1 400 "));   // sin Host
        assertTrue(enCrudo(web, "GET / HTTP/1.1\r\nHost: a\r\nX: " + "a".repeat(9000) + "\r\n\r\n")
                .startsWith("HTTP/1.1 400 "));
        String bien = enCrudo(web, "GET /descargas HTTP/1.0\r\n\r\n");
        assertTrue(bien.startsWith("HTTP/1.1 301 Moved Permanently\r\n"));
        assertTrue(bien.contains("\r\nConnection: close\r\n"));
        assertEquals("", enCrudo(web, ""));   // se conecta y se va: no se contesta nada
    }

    @Test
    void laPeticionTieneQueLlegarATiempoAunqueVengaPocoAPoco() throws Exception {
        ServidorWeb lento = new ServidorWeb(0, carpeta, 5000, juego);
        lento.setPlazoPeticionMs(400);
        lento.iniciar();
        try (Socket s = new Socket("127.0.0.1", lento.getPuerto())) {
            s.setSoTimeout(ESPERA_MS);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            long inicio = System.nanoTime();
            // Un byte cada 100 ms: cada lectura llega antes de 400 ms, pero el total no
            String trozo = "GET / HTTP/1.1\r\nHost: a\r\n";
            for (int i = 0; i < trozo.length() && in.available() == 0; i++) {
                out.write(trozo.charAt(i));
                out.flush();
                Thread.sleep(100);
            }
            String leido = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            long ms = (System.nanoTime() - inicio) / 1_000_000;
            assertTrue(leido.startsWith("HTTP/1.1 408 Request Timeout\r\n"), leido);
            assertTrue(ms < 2_000, "ha tardado " + ms + " ms");
        } finally {
            lento.detener();
        }
    }

    @Test
    void conDemasiadasConexionesALaVezContestaQueEsperen() throws Exception {
        ServidorWeb pequeno = new ServidorWeb(0, carpeta, 5000, juego);
        pequeno.setMaximoSimultaneas(1);
        pequeno.iniciar();
        try (Socket ocupa = new Socket("127.0.0.1", pequeno.getPuerto())) {
            ocupa.getOutputStream().write('G');   // empieza una petición y no la acaba
            String r = enCrudo(pequeno, "GET / HTTP/1.1\r\nHost: a\r\n\r\n");
            assertTrue(r.startsWith("HTTP/1.1 503 Service Unavailable\r\n"), r);
        } finally {
            pequeno.detener();
        }
    }

    @Test
    void detenerCortaLasConexionesAMediasYCierraElPuerto() throws Exception {
        int puerto = web.getPuerto();
        try (Socket s = new Socket("127.0.0.1", puerto)) {
            s.setSoTimeout(ESPERA_MS);
            s.getOutputStream().write("GET / HTTP/1.1\r\n".getBytes(StandardCharsets.ISO_8859_1));
            Thread.sleep(200);   // que el servidor la tenga ya en marcha
            web.detener();
            InputStream in = s.getInputStream();
            try {
                assertEquals(-1, in.read());
            } catch (IOException e) {
                // también vale que la corte de golpe
            }
        }
        assertThrows(ConnectException.class, () -> new Socket("127.0.0.1", puerto).close());
        web.detener();   // dos veces no pasa nada
        assertThrows(IllegalStateException.class, () -> {
            ServidorWeb otra = new ServidorWeb(0, carpeta, 5000, juego);
            otra.iniciar();
            try {
                otra.iniciar();
            } finally {
                otra.detener();
            }
        });
    }

    @Test
    void sinCarpetaDiceQueNoHayInstaladores() {
        String html = ServidorWeb.pagina(new ServidorWeb(0, carpeta.resolve("nada"), 5000, juego).listar(), "", 5000);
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
    void sacaElNombreDelHostSinPuertoYElTipoDeCadaFichero() {
        assertEquals("homelab.ts.net", ServidorWeb.nombreDelHost("homelab.ts.net:8080"));
        assertEquals("homelab.ts.net", ServidorWeb.nombreDelHost("homelab.ts.net"));
        assertEquals("[::1]", ServidorWeb.nombreDelHost("[::1]:8080"));
        assertEquals("", ServidorWeb.nombreDelHost(null));
        assertEquals("", ServidorWeb.nombreDelHost("[roto"));
        // Lo que manda el cliente se limpia antes de escribirlo en el registro
        assertEquals("https://a?[31mrojo", ServidorWeb.paraElRegistro("https://a\u001b[31mrojo"));
        assertEquals("a?b", ServidorWeb.paraElRegistro("a\u202eb"));
        assertEquals("x".repeat(200) + "…", ServidorWeb.paraElRegistro("x".repeat(500)));
        assertNull(ServidorWeb.paraElRegistro(null));
        assertEquals("application/pdf", ServidorWeb.tipo("a.PDF"));
        assertEquals("application/manifest+json", ServidorWeb.tipo("manifest.webmanifest"));
        assertEquals("image/png", ServidorWeb.tipo("icono-192.png"));
        assertEquals("image/svg+xml", ServidorWeb.tipo("a.svg"));
        assertEquals("image/x-icon", ServidorWeb.tipo("a.ico"));
        assertEquals("application/json", ServidorWeb.tipo("partidas.json"));
        assertEquals("text/javascript; charset=utf-8", ServidorWeb.tipo("modulo.mjs"));
        assertEquals("text/plain; charset=utf-8", ServidorWeb.tipo("SHA256SUMS.txt"));
        assertEquals("application/octet-stream", ServidorWeb.tipo("sin-extension"));
        assertEquals("Windows (instalador)", ServidorWeb.descripcion("x.msi"));
        assertEquals("Linux (comprimido, sirve en cualquier distribución)", ServidorWeb.descripcion("x.tar.gz"));
        assertEquals("", ServidorWeb.descripcion("x.bin"));
        assertEquals("Forbidden", ServidorWeb.frase(403));
        assertEquals("Error", ServidorWeb.frase(599));
        assertTrue(ServidorWeb.NOMBRE_RECURSO.matcher("icono-512.png").matches());
        assertFalse(ServidorWeb.NOMBRE_RECURSO.matcher("a/b.js").matches());
        assertFalse(ServidorWeb.NOMBRE_RECURSO.matcher("..js").matches());
    }

    // --- WebSocket en /ws ---

    /** La clave y la respuesta del ejemplo del RFC 6455 (sección 1.3). */
    private static final String CLAVE_RFC = "dGhlIHNhbXBsZSBub25jZQ==";
    private static final String ACEPTACION_RFC = "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=";

    /** Una petición con la primera línea dada, el Host de la página y las cabeceras que se digan. */
    private String saludo(String primeraLinea, String cabeceras) {
        return primeraLinea + "\r\nHost: 127.0.0.1:" + web.getPuerto() + "\r\n" + cabeceras + "\r\n";
    }

    private static String cabecerasWs(String clave, String version) {
        return "Upgrade: websocket\r\nConnection: keep-alive, Upgrade\r\n"
                + (clave == null ? "" : "Sec-WebSocket-Key: " + clave + "\r\n")
                + "Sec-WebSocket-Version: " + version + "\r\n";
    }

    /** Lee la respuesta HTTP hasta la línea vacía (sin pasarse: detrás vienen las tramas). */
    private static String leerCabeceras(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        while (!sb.toString().endsWith("\r\n\r\n")) {
            int c = in.read();
            if (c < 0) {
                break;
            }
            sb.append((char) c);
        }
        return sb.toString();
    }

    /** Una trama de texto (o de otro tipo) con máscara, como las de un navegador. */
    private static byte[] tramaCliente(int operacion, byte[] datos) {
        byte[] mascara = {1, 2, 3, 4};
        byte[] t = new byte[6 + datos.length];
        t[0] = (byte) (0x80 | operacion);
        t[1] = (byte) (0x80 | datos.length);   // los tests envían menos de 126 bytes
        System.arraycopy(mascara, 0, t, 2, 4);
        for (int i = 0; i < datos.length; i++) {
            t[6 + i] = (byte) (datos[i] ^ mascara[i % 4]);
        }
        return t;
    }

    @Test
    void conElSaludoDelRfcSeAbreElWebSocketYSeHablaElProtocolo() throws Exception {
        try (Socket s = new Socket("127.0.0.1", web.getPuerto())) {
            s.setSoTimeout(ESPERA_MS);
            OutputStream out = s.getOutputStream();
            InputStream in = s.getInputStream();
            out.write(saludo("GET /ws?v=1 HTTP/1.1", cabecerasWs(CLAVE_RFC, "13")
                    + "Origin: http://127.0.0.1:" + web.getPuerto() + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            String respuesta = leerCabeceras(in);
            assertTrue(respuesta.startsWith("HTTP/1.1 101 Switching Protocols\r\n"), respuesta);
            assertTrue(respuesta.contains("\r\nSec-WebSocket-Accept: " + ACEPTACION_RFC + "\r\n"), respuesta);
            assertTrue(respuesta.contains("\r\nUpgrade: websocket\r\n"));
            assertTrue(respuesta.contains("\r\nConnection: Upgrade\r\n"));

            out.write(tramaCliente(0x1, ("HELLO|" + Protocol.VERSION).getBytes(StandardCharsets.UTF_8)));
            int primero = in.read();
            int longitud = in.read();
            assertEquals(0x81, primero);   // texto, sin fragmentar
            assertTrue(longitud < 126);    // y sin máscara: el bit alto a 0
            String hola = new String(in.readNBytes(longitud), StandardCharsets.UTF_8);
            assertTrue(hola.startsWith("HELLO|" + Protocol.VERSION + "|RELOJ"), hola);

            out.write(tramaCliente(0x8, new byte[]{0x03, (byte) 0xE8}));   // cierre normal, 1000
            assertArrayEquals(new byte[]{(byte) 0x88, 2, 0x03, (byte) 0xE8}, in.readNBytes(4));
            assertEquals(-1, in.read());   // y el servidor cierra la conexión
        }
    }

    @Test
    void rechazaLosSaludosQueNoValen() throws Exception {
        String sinUpgrade = enCrudo(web, saludo("GET /ws HTTP/1.1", ""));
        assertTrue(sinUpgrade.startsWith("HTTP/1.1 426 Upgrade Required\r\n"), sinUpgrade);
        assertTrue(sinUpgrade.contains("\r\nUpgrade: websocket\r\n"));
        String otraVersion = enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs(CLAVE_RFC, "8")));
        assertTrue(otraVersion.startsWith("HTTP/1.1 426 "), otraVersion);
        assertTrue(otraVersion.contains("\r\nSec-WebSocket-Version: 13\r\n"));
        assertTrue(enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs(null, "13"))).startsWith("HTTP/1.1 400 "));
        assertTrue(enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs("corta", "13"))).startsWith("HTTP/1.1 400 "));
        assertTrue(enCrudo(web, saludo("GET /ws HTTP/1.0", cabecerasWs(CLAVE_RFC, "13"))).startsWith("HTTP/1.1 400 "));
        String post = enCrudo(web, saludo("POST /ws HTTP/1.1", cabecerasWs(CLAVE_RFC, "13")));
        assertTrue(post.startsWith("HTTP/1.1 405 "), post);
        assertTrue(post.contains("\r\nAllow: GET\r\n"));
        String ajeno = enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs(CLAVE_RFC, "13")
                + "Origin: https://otra-web.example\r\n"));
        assertTrue(ajeno.startsWith("HTTP/1.1 403 Forbidden\r\n"), ajeno);
        assertTrue(enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs(CLAVE_RFC, "13") + "Origin: null\r\n"))
                .startsWith("HTTP/1.1 403 "));
        // El mismo host en otro puerto tampoco (sería otra web): detrás de Funnel no pasa, porque
        // Funnel conserva el Host sin puerto y el Origin tampoco lo lleva
        String otroPuerto = enCrudo(web, saludo("GET /ws HTTP/1.1", cabecerasWs(CLAVE_RFC, "13")
                + "Origin: https://127.0.0.1\r\n"));
        assertTrue(otroPuerto.startsWith("HTTP/1.1 403 "), otroPuerto);
        // Sin pedir el cambio, desde el navegador: se explica qué es esta dirección
        HttpResponse<String> normal = pedir("GET", "/ws");
        assertEquals(426, normal.statusCode());
        assertTrue(normal.body().contains("WebSocket"));
        assertEquals(405, pedir("HEAD", "/ws").statusCode());
    }

    @Test
    void elWebSocketSaleDelLimiteDeLaPaginaYPasaAlDelJuego() throws Exception {
        ServidorWeb pequeno = new ServidorWeb(0, carpeta, 5000, juego);
        pequeno.setMaximoSimultaneas(1);
        pequeno.iniciar();
        try (Socket ws = new Socket("127.0.0.1", pequeno.getPuerto())) {
            ws.setSoTimeout(ESPERA_MS);
            ws.getOutputStream().write(("GET /ws HTTP/1.1\r\nHost: a\r\n" + cabecerasWs(CLAVE_RFC, "13") + "\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            assertTrue(leerCabeceras(ws.getInputStream()).startsWith("HTTP/1.1 101 "));
            // Con el WebSocket abierto, la página sigue atendiendo: ya no ocupa su único sitio
            String r = "";
            for (int intento = 0; intento < 50 && !r.startsWith("HTTP/1.1 200"); intento++) {
                r = enCrudo(pequeno, "GET / HTTP/1.1\r\nHost: a\r\n\r\n");
                Thread.sleep(20);
            }
            assertTrue(r.startsWith("HTTP/1.1 200 "), r);
            // Detener la página no corta a quien ya juega; detener el juego, sí
            pequeno.detener();
            ws.getOutputStream().write(tramaCliente(0x1, "PING".getBytes(StandardCharsets.UTF_8)));
            assertEquals(0x81, ws.getInputStream().read());
            assertEquals(4, ws.getInputStream().read());
            assertEquals("PONG", new String(ws.getInputStream().readNBytes(4), StandardCharsets.UTF_8));
            juego.detener();
            try {
                assertEquals(-1, ws.getInputStream().read());
            } catch (IOException e) {
                // también vale que la corte de golpe
            }
        } finally {
            pequeno.detener();
        }
    }
}
