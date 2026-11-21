package es.uclm.go.server;

import es.uclm.go.server.datos.ConexionBD;
import es.uclm.go.server.datos.RepositorioMySQL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * El servidor sin ventana: para un equipo sin pantalla o para Docker. Lo que haría la ventana
 * (avisar de que MySQL no responde, el registro de actividad) va a la consola y al fichero de
 * registro. Se para con Ctrl+C (o {@code docker compose down}): entonces desconecta a todos,
 * guarda las partidas pendientes y cierra las conexiones con MySQL.
 */
public final class ServidorSinVentana {

    // Constantes
    private static final Logger LOG = LoggerFactory.getLogger(ServidorSinVentana.class);
    /** Cuánto se espera a que MySQL responda al arrancar (en Docker puede tardar en estar listo). */
    private static final long ESPERA_BBDD_MS = 60_000;
    private static final long PAUSA_ENTRE_INTENTOS_MS = 2_000;

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private ServidorSinVentana() {
    }

    // Metodos
    /**
     * Arranca el servidor y se queda esperando hasta que se cierre el programa.
     *
     * @param config la configuración
     * @return el código de salida: 0 si ha ido bien, 1 si no ha podido arrancar
     */
    public static int ejecutar(ConfiguracionServidor config) {
        RegistroServidor.activarFichero(Path.of(config.getCarpetaLogs()));
        if (!config.getOrigenFichero().isEmpty()) {
            LOG.info("Configuración leída de {}", config.getOrigenFichero());
        }
        config.avisoContrasenaDesarrollo().ifPresent(LOG::warn);
        ConexionBD bd;
        try {
            bd = new ConexionBD(config.getBaseDeDatos());
        } catch (IllegalStateException e) {
            LOG.error("Configuración de la base de datos no válida: {}", e.getMessage());
            return 1;
        }
        if (!esperarBaseDeDatos(bd)) {
            LOG.error("No se puede conectar con MySQL en {}. ¿Está arrancado y creada la base de datos "
                    + "(sql/juego_go.sql)?", bd.getUrl());
            return 1;
        }
        GoServer servidor = new GoServer(config.getPuerto(), new RepositorioMySQL(bd));
        servidor.setMaximoConexiones(config.getMaximoConexiones());
        servidor.setProxyProtocol(config.isProxyProtocol());
        try {
            CertificadoServidor.prepararTls(servidor, config);
        } catch (IOException e) {
            LOG.error("No se puede preparar el cifrado TLS: {}", e.getMessage());
            bd.cerrar();
            return 1;
        }
        servidor.getSala().setOyente(new SalaListener() {
            @Override
            public void salaCambiada(java.util.Map<String, String> conectados,
                                     java.util.List<ResumenPartida> partidas) {
            }

            @Override
            public void registrar(String texto) {
                // Lo que la ventana pondría en su registro ya lo apunta la Sala con SLF4J
            }
        });
        try {
            servidor.iniciar();
        } catch (IOException e) {
            LOG.error("No se puede abrir el puerto {}: {}", config.getPuerto(), e.getMessage());
            bd.cerrar();
            return 1;
        }
        if (config.isProxyProtocol()) {
            LOG.info("PROXY protocol activado: cada conexión al juego debe traer la cabecera del proxy "
                    + "(solo se admite desde este equipo o una red privada)");
        }
        if (config.isBots()) {
            servidor.anadirBots();
        }
        ServidorWeb web = null;
        if (config.getPuertoWeb() > 0) {
            web = new ServidorWeb(config.getPuertoWeb(), Path.of(config.getCarpetaWeb()),
                    config.getPuertoPublico(), servidor);
            try {
                web.iniciar();
            } catch (IOException e) {
                LOG.error("No se puede abrir el puerto {} de la página web: {}",
                        config.getPuertoWeb(), e.getMessage());
                web = null;   // el juego sigue funcionando sin ella
            }
        }
        final ServidorWeb paginaWeb = web;
        CountDownLatch fin = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            LOG.info("Parando el servidor...");
            if (paginaWeb != null) {
                paginaWeb.detener();
            }
            servidor.detener();
            bd.cerrar();
            RegistroServidor.desactivarFichero();
            fin.countDown();
        }, "Cierre del servidor"));
        LOG.info("Servidor de Go escuchando en el puerto {} (datos en {}). Ctrl+C para pararlo.",
                servidor.getPuerto(), bd.getUrl());
        try {
            fin.await();   // hasta que se cierre el programa
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return 0;
    }

    /** Prueba a conectar con MySQL hasta que responda o se acabe la espera. */
    private static boolean esperarBaseDeDatos(ConexionBD bd) {
        long limite = System.currentTimeMillis() + ESPERA_BBDD_MS;
        while (true) {
            if (bd.probar()) {
                return true;
            }
            if (System.currentTimeMillis() > limite) {
                return false;
            }
            LOG.info("MySQL ({}) aún no responde; se vuelve a intentar...", bd.getUrl());
            try {
                Thread.sleep(PAUSA_ENTRE_INTENTOS_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }
}
