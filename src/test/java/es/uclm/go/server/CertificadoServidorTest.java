package es.uclm.go.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CertificadoServidorTest {

    @TempDir
    Path carpeta;

    @Test
    void laPrimeraVezLoCreaYLasSiguientesCargaElMismo() throws IOException {
        Path almacen = carpeta.resolve("sub/go.p12");

        CertificadoServidor nuevo = CertificadoServidor.cargarOCrear(almacen, "secreta");
        CertificadoServidor otraVez = CertificadoServidor.cargarOCrear(almacen, "secreta");

        assertTrue(Files.exists(almacen));
        assertTrue(nuevo.isRecienCreado());
        assertFalse(otraVez.isRecienCreado());
        assertEquals(nuevo.getHuella(), otraVez.getHuella());
        assertEquals(95, nuevo.getHuella().length());   // 32 bytes: 64 cifras y 31 separadores
        assertEquals("TLSv1.3", nuevo.getContexto().getProtocol());
        if (Files.getFileStore(almacen).supportsFileAttributeView("posix")) {   // lleva la clave privada
            assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(
                    Files.getPosixFilePermissions(almacen)));
        }
    }

    @Test
    void cadaAlmacenNuevoTieneSuPropiaHuella() throws IOException {
        String a = CertificadoServidor.cargarOCrear(carpeta.resolve("a.p12"), "x1234567").getHuella();
        String b = CertificadoServidor.cargarOCrear(carpeta.resolve("b.p12"), "x1234567").getHuella();

        assertNotEquals(a, b);
    }

    @Test
    void conOtraContrasenaNoSePuedeLeer() throws IOException {
        Path almacen = carpeta.resolve("go.p12");
        CertificadoServidor.cargarOCrear(almacen, "buena123");

        IOException e = assertThrows(IOException.class, () -> CertificadoServidor.cargarOCrear(almacen, "mala1234"));
        assertTrue(e.getMessage().contains("contraseña"));
    }

    @Test
    void sinTlsEnLaConfiguracionNoHaceNada() throws IOException {
        GoServer servidor = new GoServer(0, new es.uclm.go.server.datos.RepositorioMemoria());
        ConfiguracionServidor config = ConfiguracionServidor.leer(new String[0], java.util.Map.of(), carpeta);

        assertEquals(null, CertificadoServidor.prepararTls(servidor, config));
        assertEquals(GoServer.ModoTls.NO, servidor.getModoTls());
        assertEquals("", servidor.getHuella());
    }

    @Test
    void conTlsEnLaConfiguracionSeLoDaAlServidor() throws IOException {
        GoServer servidor = new GoServer(0, new es.uclm.go.server.datos.RepositorioMemoria());
        String almacen = carpeta.resolve("go.p12").toString();
        ConfiguracionServidor config = ConfiguracionServidor.leer(
                new String[]{"--tls=obligatorio"}, java.util.Map.of("GO_TLS_ALMACEN", almacen), carpeta);

        CertificadoServidor certificado = CertificadoServidor.prepararTls(servidor, config);

        assertEquals(GoServer.ModoTls.OBLIGATORIO, servidor.getModoTls());
        assertEquals(certificado.getHuella(), servidor.getHuella());
    }
}
