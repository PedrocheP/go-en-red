package es.uclm.go.server;

import ch.qos.logback.classic.AsyncAppender;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import ch.qos.logback.core.util.FileSize;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * El registro de actividad del servidor en fichero. Todo lo que el servidor apunta con SLF4J
 * (quién entra, qué partidas terminan, fallos de la base de datos...) se guarda, además de
 * salir por la consola, en {@code go-servidor.log}. Cada día se empieza un fichero nuevo y
 * los antiguos se borran solos, así que el registro no llena el disco.
 * <p>
 * Escribir en disco puede ser lento, y la Sala apunta cosas con su cerrojo cogido. Por eso el
 * fichero se escribe desde un hilo aparte (AsyncAppender): quien apunta solo deja la línea en
 * una cola y, si la cola se llena, la línea se pierde antes que parar al servidor.
 * <p>
 * Se activa desde el programa del servidor y no en logback.xml porque el cliente comparte
 * esa configuración y no debe crear ficheros.
 */
public final class RegistroServidor {

    // Constantes
    /** Carpeta del registro si no se indica otra, junto a donde se arranca el servidor. */
    public static final String CARPETA_POR_DEFECTO = "logs";
    /** Nombre del fichero del día en curso. */
    public static final String FICHERO = "go-servidor.log";
    private static final String NOMBRE_APPENDER = "FICHERO";
    private static final String FORMATO_LINEA = "%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level [%thread] %logger{0} - %msg%n";
    private static final int DIAS_QUE_SE_CONSERVAN = 14;
    private static final String TAMANO_MAXIMO_TOTAL = "50MB";
    private static final int LINEAS_EN_COLA = 2048;
    /** Al parar, cuánto se espera a que se escriban las líneas que quedan en la cola. */
    private static final int ESPERA_AL_PARAR_MS = 2000;

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. */
    private RegistroServidor() {
    }

    // Metodos
    /**
     * Empieza a guardar el registro en un fichero de esa carpeta (se crea si no existe).
     * Si ya estaba activado, lo deja de guardar en la carpeta anterior.
     *
     * @param carpeta dónde guardar los ficheros del registro
     */
    public static synchronized void activarFichero(Path carpeta) {
        desactivarFichero();
        LoggerContext contexto = (LoggerContext) LoggerFactory.getILoggerFactory();

        PatternLayoutEncoder formato = new PatternLayoutEncoder();
        formato.setContext(contexto);
        formato.setPattern(FORMATO_LINEA);
        formato.setCharset(StandardCharsets.UTF_8);
        formato.start();

        RollingFileAppender<ILoggingEvent> fichero = new RollingFileAppender<>();
        fichero.setContext(contexto);
        fichero.setFile(carpeta.resolve(FICHERO).toString());
        fichero.setEncoder(formato);

        TimeBasedRollingPolicy<ILoggingEvent> rotacion = new TimeBasedRollingPolicy<>();
        rotacion.setContext(contexto);
        rotacion.setParent(fichero);
        rotacion.setFileNamePattern(carpeta.resolve("go-servidor.%d{yyyy-MM-dd}.log").toString());
        rotacion.setMaxHistory(DIAS_QUE_SE_CONSERVAN);
        rotacion.setTotalSizeCap(FileSize.valueOf(TAMANO_MAXIMO_TOTAL));
        rotacion.start();
        fichero.setRollingPolicy(rotacion);
        fichero.start();

        AsyncAppender enSegundoPlano = new AsyncAppender();
        enSegundoPlano.setContext(contexto);
        enSegundoPlano.setName(NOMBRE_APPENDER);
        enSegundoPlano.setQueueSize(LINEAS_EN_COLA);
        enSegundoPlano.setNeverBlock(true);              // con la cola llena se pierde la línea: nunca espera
        enSegundoPlano.setMaxFlushTime(ESPERA_AL_PARAR_MS);
        enSegundoPlano.addAppender(fichero);
        enSegundoPlano.start();

        contexto.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(enSegundoPlano);
    }

    /**
     * Deja de guardar el registro en fichero, después de escribir las líneas pendientes.
     * Si no estaba activado, no hace nada.
     */
    public static synchronized void desactivarFichero() {
        LoggerContext contexto = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger raiz = contexto.getLogger(Logger.ROOT_LOGGER_NAME);
        Appender<ILoggingEvent> anterior = raiz.getAppender(NOMBRE_APPENDER);
        if (anterior != null) {
            raiz.detachAppender(anterior);
            anterior.stop();   // vacía la cola y cierra el fichero
        }
    }
}
