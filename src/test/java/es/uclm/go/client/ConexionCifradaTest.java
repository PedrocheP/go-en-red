package es.uclm.go.client;

import es.uclm.go.common.protocol.Mensaje;
import es.uclm.go.common.protocol.Protocol.Comando;
import es.uclm.go.server.CertificadoServidor;
import es.uclm.go.server.GoServer;
import es.uclm.go.server.datos.RepositorioMemoria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas de la conexión cifrada (TLS) entre el cliente y un servidor de verdad en localhost. */
class ConexionCifradaTest {

    // Atributos
    @TempDir
    static Path carpeta;
    private static CertificadoServidor certificado;
    private GoServer servidor;

    @BeforeAll
    static void crearCertificado() throws IOException {
        certificado = CertificadoServidor.cargarOCrear(carpeta.resolve("go.p12"), "prueba12");
    }

    @AfterEach
    void pararServidor() {
        servidor.detener();
    }

    private void arrancar(GoServer.ModoTls modo) throws IOException {
        servidor = new GoServer(0, new RepositorioMemoria());
        if (modo != GoServer.ModoTls.NO) {
            servidor.setTls(certificado, modo);
        }
        servidor.iniciar();
    }

    /** Entra con un nombre por una conexión y comprueba que el servidor contesta. */
    private static void entrar(Conexion conexion, String nombre) throws InterruptedException {
        OyenteDePrueba oyente = new OyenteDePrueba();
        conexion.empezarALeer(oyente);
        conexion.enviar(new Mensaje(Comando.LOGIN, nombre, "1234"));
        assertEquals("LOGIN_OK|" + nombre, oyente.esperar("LOGIN_"));
        conexion.cerrar();
    }

    @Test
    void conTlsAdmitidoEntranLosCifradosYLosQueVanEnClaro() throws Exception {
        arrancar(GoServer.ModoTls.ADMITIDO);
        AlmacenHuellas huellas = AlmacenHuellas.enMemoria();

        Conexion cifrada = Conexion.abrir("localhost", servidor.getPuerto(), huellas);
        assertTrue(cifrada.isCifrada());
        assertEquals(certificado.getHuella(), cifrada.getHuella());
        assertEquals(certificado.getHuella(), huellas.huella("localhost:" + servidor.getPuerto()));
        entrar(cifrada, "ana");

        Conexion enClaro = Conexion.abrir("localhost", servidor.getPuerto());
        assertFalse(enClaro.isCifrada());
        assertEquals("", enClaro.getHuella());
        entrar(enClaro, "luis");
    }

    @Test
    void conTlsObligatorioAlQueVaEnClaroSeLeExplicaYSeLeEcha() throws Exception {
        arrancar(GoServer.ModoTls.OBLIGATORIO);

        Conexion enClaro = Conexion.abrir("localhost", servidor.getPuerto());
        OyenteDePrueba oyente = new OyenteDePrueba();
        enClaro.empezarALeer(oyente);

        assertTrue(oyente.esperar("ERROR|").contains("cifradas"));
        assertTrue(oyente.conexionPerdidaAvisada(3000));

        entrar(Conexion.abrir("localhost", servidor.getPuerto(), AlmacenHuellas.enMemoria()), "ana");
    }

    @Test
    void siElCertificadoNoEsElDeOtrasVecesNoSeConecta() throws Exception {
        arrancar(GoServer.ModoTls.ADMITIDO);
        AlmacenHuellas huellas = AlmacenHuellas.enMemoria();
        String clave = "localhost:" + servidor.getPuerto();
        huellas.guardar(clave, "AA:BB:CC");

        HuellaCambiadaException e = assertThrows(HuellaCambiadaException.class,
                () -> Conexion.abrir("localhost", servidor.getPuerto(), huellas));

        assertEquals(clave, e.getServidor());
        assertEquals("AA:BB:CC", e.getAnterior());
        assertEquals(certificado.getHuella(), e.getNueva());
        assertEquals("AA:BB:CC", huellas.huella(clave));   // no se sustituye sin preguntar
        assertTrue(servidor.getSala().getNombresConectados().isEmpty());
    }

    @Test
    void contraUnServidorSinTlsLaConexionCifradaFallaConUnMensajeClaro() throws Exception {
        arrancar(GoServer.ModoTls.NO);

        SSLException e = assertThrows(SSLException.class,
                () -> Conexion.abrir("localhost", servidor.getPuerto(), AlmacenHuellas.enMemoria()));

        assertTrue(e.getMessage().contains("no admite conexiones cifradas"));
    }
}
