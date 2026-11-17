package es.uclm.go.client;

import es.uclm.go.common.protocol.Tls;
import es.uclm.go.server.CertificadoServidor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VerificadorHuellaTest {

    // Atributos
    @TempDir
    static Path carpeta;
    private static X509Certificate certificado;

    @BeforeAll
    static void crearCertificado() throws Exception {
        Path almacen = carpeta.resolve("go.p12");
        CertificadoServidor.cargarOCrear(almacen, "prueba12");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream entrada = Files.newInputStream(almacen)) {
            ks.load(entrada, "prueba12".toCharArray());
        }
        certificado = (X509Certificate) ks.getCertificate("go");
    }

    @Test
    void laPrimeraVezSeFiaYLoRecuerda() {
        AlmacenHuellas almacen = AlmacenHuellas.enMemoria();
        VerificadorHuella v = new VerificadorHuella("srv:5000", almacen);

        assertDoesNotThrow(() -> v.checkServerTrusted(new X509Certificate[]{certificado}, "EC"));

        assertEquals(Tls.huella(certificado), almacen.huella("srv:5000"));
        assertEquals(Tls.huella(certificado), v.getHuella());
        assertNull(v.getHuellaAnterior());
    }

    @Test
    void conLaMismaHuellaDeOtrasVecesSeFia() {
        AlmacenHuellas almacen = AlmacenHuellas.enMemoria();
        almacen.guardar("srv:5000", Tls.huella(certificado));

        assertDoesNotThrow(() -> new VerificadorHuella("srv:5000", almacen)
                .checkServerTrusted(new X509Certificate[]{certificado}, "EC"));
    }

    @Test
    void siLaHuellaHaCambiadoNoSeFiaNiLaSustituye() {
        AlmacenHuellas almacen = AlmacenHuellas.enMemoria();
        almacen.guardar("srv:5000", "AA:BB");
        VerificadorHuella v = new VerificadorHuella("srv:5000", almacen);

        assertThrows(CertificateException.class,
                () -> v.checkServerTrusted(new X509Certificate[]{certificado}, "EC"));

        assertEquals("AA:BB", v.getHuellaAnterior());
        assertEquals("AA:BB", almacen.huella("srv:5000"));
        assertEquals(Tls.huella(certificado), v.getHuella());
    }

    @Test
    void cadaServidorTieneSuHuella() {
        AlmacenHuellas almacen = AlmacenHuellas.enMemoria();
        almacen.guardar("otro:5000", "AA:BB");

        assertDoesNotThrow(() -> new VerificadorHuella("srv:5000", almacen)
                .checkServerTrusted(new X509Certificate[]{certificado}, "EC"));
    }

    @Test
    void sinCertificadoNoSeFia() {
        VerificadorHuella v = new VerificadorHuella("srv:5000", AlmacenHuellas.enMemoria());

        assertThrows(CertificateException.class, () -> v.checkServerTrusted(new X509Certificate[0], "EC"));
    }
}
