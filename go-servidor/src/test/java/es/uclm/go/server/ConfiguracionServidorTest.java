package es.uclm.go.server;

import es.uclm.go.server.datos.ConexionBD;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfiguracionServidorTest {

    @TempDir
    Path carpeta;

    private ConfiguracionServidor leer(Map<String, String> entorno, String... args) {
        return ConfiguracionServidor.leer(args, entorno, carpeta);
    }

    @Test
    void sinNadaSonLosValoresDeLaPractica() {
        ConfiguracionServidor c = leer(Map.of());

        assertEquals(5000, c.getPuerto());
        assertTrue(c.isVentana());
        assertTrue(c.isBots());
        assertEquals("jdbc:mysql://localhost:3306/juego_go", c.getBaseDeDatos().getProperty(ConexionBD.CLAVE_URL));
        assertEquals("", c.getOrigenFichero());
    }

    @Test
    void laPaginaDeDescargaEstaApagadaSalvoQueSePida() throws IOException {
        assertEquals(0, leer(Map.of()).getPuertoWeb());
        assertEquals("descargas", leer(Map.of()).getCarpetaWeb());
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), "web.puerto=8081\nweb.carpeta=otra\n");
        assertEquals(8081, leer(Map.of()).getPuertoWeb());
        assertEquals("otra", leer(Map.of()).getCarpetaWeb());
        assertEquals(8082, leer(Map.of("GO_WEB_PUERTO", "8082")).getPuertoWeb());
        assertEquals(8083, leer(Map.of("GO_WEB_PUERTO", "8082"), "--web=8083").getPuertoWeb());
        assertEquals("d", leer(Map.of("GO_WEB_CARPETA", "d")).getCarpetaWeb());
        assertEquals(5000, leer(Map.of()).getPuertoPublico());
        assertEquals(10000, leer(Map.of("GO_PUERTO_PUBLICO", "10000")).getPuertoPublico());
    }

    @Test
    void unNumeroSueltoEsElPuertoComoEnLaPractica() {
        assertEquals(6000, leer(Map.of(), "6000").getPuerto());
    }

    @Test
    void elFicheroCambiaLoQueDiga() throws IOException {
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), """
                puerto = 7000
                bots = false
                db.url = jdbc:mysql://otro:3306/juego_go
                db.contrasena = con espacios
                """);

        ConfiguracionServidor c = leer(Map.of());

        assertEquals(7000, c.getPuerto());
        assertFalse(c.isBots());
        assertEquals("jdbc:mysql://otro:3306/juego_go", c.getBaseDeDatos().getProperty(ConexionBD.CLAVE_URL));
        assertEquals("con espacios", c.getBaseDeDatos().getProperty(ConexionBD.CLAVE_CONTRASENA));
        assertEquals("go_app", c.getBaseDeDatos().getProperty(ConexionBD.CLAVE_USUARIO));   // lo demás, por defecto
        assertTrue(c.getOrigenFichero().endsWith(ConfiguracionServidor.FICHERO));
    }

    @Test
    void elEntornoGanaAlFicheroYLosArgumentosATodo() throws IOException {
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), "puerto=7000\n");

        assertEquals(8000, leer(Map.of("GO_PUERTO", "8000")).getPuerto());
        assertEquals(9000, leer(Map.of("GO_PUERTO", "8000"), "--puerto=9000").getPuerto());
        assertEquals("jdbc:mysql://mysql:3306/juego_go",
                leer(Map.of("GO_DB_URL", "jdbc:mysql://mysql:3306/juego_go"))
                        .getBaseDeDatos().getProperty(ConexionBD.CLAVE_URL));
    }

    @Test
    void lasOpcionesDeLosArgumentos() {
        ConfiguracionServidor c = leer(Map.of(), "--sin-ventana", "--sin-bots", "--ayuda");

        assertFalse(c.isVentana());
        assertFalse(c.isBots());
        assertTrue(c.isAyuda());
        assertTrue(ConfiguracionServidor.textoAyuda().contains("--sin-ventana"));
        assertFalse(c.isVersion());
        assertTrue(leer(Map.of(), "--version").isVersion());
        assertTrue(leer(Map.of(), "-v").isVersion());
    }

    @Test
    void otroFicheroConConfig() throws IOException {
        Path otro = carpeta.resolve("prueba.properties");
        Files.writeString(otro, "maximo.conexiones=20\n");

        assertEquals(20, leer(Map.of(), "--config=" + otro).getMaximoConexiones());
        assertThrows(IllegalArgumentException.class,
                () -> leer(Map.of(), "--config=" + carpeta.resolve("no.properties")));
    }

    @Test
    void losErroresSeExplican() throws IOException {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> leer(Map.of(), "--puerto=99999"));
        assertTrue(e.getMessage().contains("65535"));
        assertThrows(IllegalArgumentException.class, () -> leer(Map.of(), "--volar"));
        assertThrows(IllegalArgumentException.class, () -> leer(Map.of("GO_PUERTO", "cinco mil")));
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), "colores=muchos\n");
        e = assertThrows(IllegalArgumentException.class, () -> leer(Map.of()));
        assertTrue(e.getMessage().contains("colores"));
    }

    @Test
    void sinDecirNadaNoHayTls() {
        ConfiguracionServidor c = leer(Map.of());

        assertEquals(GoServer.ModoTls.NO, c.getModoTls());
        assertEquals(CertificadoServidor.ALMACEN_POR_DEFECTO, c.getAlmacenTls());
        assertEquals(CertificadoServidor.CONTRASENA_POR_DEFECTO, c.getContrasenaTls());
    }

    @Test
    void elTlsSeActivaDesdeElFicheroElEntornoOLosArgumentos() throws IOException {
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), """
                tls = si
                tls.almacen = certs/go.p12
                tls.contrasena = otra
                """);

        assertEquals(GoServer.ModoTls.ADMITIDO, leer(Map.of()).getModoTls());
        assertEquals("certs/go.p12", leer(Map.of()).getAlmacenTls());
        assertEquals("otra", leer(Map.of()).getContrasenaTls());
        assertEquals(GoServer.ModoTls.OBLIGATORIO, leer(Map.of("GO_TLS", "obligatorio")).getModoTls());
        assertEquals(GoServer.ModoTls.NO, leer(Map.of("GO_TLS", "obligatorio"), "--tls=no").getModoTls());
        assertEquals(GoServer.ModoTls.ADMITIDO, leer(Map.of("GO_TLS", "no"), "--tls").getModoTls());
    }

    @Test
    void unModoTlsDesconocidoSeExplica() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> leer(Map.of(), "--tls=quizas"));
        assertTrue(e.getMessage().contains("obligatorio"));
    }

    @Test
    void elProxyProtocolEstaApagadoSalvoQueSePida() throws IOException {
        assertFalse(leer(Map.of()).isProxyProtocol());
        assertTrue(leer(Map.of(), "--proxy-protocol").isProxyProtocol());
        assertTrue(leer(Map.of("GO_PROXY_PROTOCOL", "si")).isProxyProtocol());
        assertFalse(leer(Map.of("GO_PROXY_PROTOCOL", "si"), "--proxy-protocol=no").isProxyProtocol());
        Files.writeString(carpeta.resolve(ConfiguracionServidor.FICHERO), "proxy.protocol = true\n");
        assertTrue(leer(Map.of()).isProxyProtocol());
        assertFalse(leer(Map.of("GO_PROXY_PROTOCOL", "false")).isProxyProtocol());
    }

    @Test
    void unValorDudosoDelProxyProtocolNoSeAdivina() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> leer(Map.of("GO_PROXY_PROTOCOL", "2")));
        assertTrue(e.getMessage().contains("proxy.protocol"));
        assertThrows(IllegalArgumentException.class, () -> leer(Map.of(), "--proxy-protocol=quizas"));
    }

    @Test
    void avisaDeLaContrasenaDeDesarrolloSoloSiMySqlEstaEnOtroEquipo() {
        assertTrue(leer(Map.of()).avisoContrasenaDesarrollo().isEmpty(), "por defecto, localhost");
        assertTrue(leer(Map.of("GO_DB_URL", "jdbc:mysql://192.168.1.20:3306/juego_go"))
                .avisoContrasenaDesarrollo().isPresent());
        assertTrue(leer(Map.of("GO_DB_URL", "jdbc:mysql://192.168.1.20:3306/juego_go",
                "GO_DB_CONTRASENA", "otra")).avisoContrasenaDesarrollo().isEmpty());
    }

    @Test
    void reconoceLasUrlDeEsteEquipo() {
        assertTrue(ConfiguracionServidor.esEsteEquipo("jdbc:mysql://localhost:3306/juego_go"));
        assertTrue(ConfiguracionServidor.esEsteEquipo("jdbc:mysql://127.0.0.1/juego_go"));
        assertTrue(ConfiguracionServidor.esEsteEquipo("jdbc:mysql://[::1]:3306/juego_go"));
        assertFalse(ConfiguracionServidor.esEsteEquipo("jdbc:mysql://mysql:3306/juego_go"));
        assertFalse(ConfiguracionServidor.esEsteEquipo("jdbc:mysql://servidor.example.org/juego_go"));
    }
}
