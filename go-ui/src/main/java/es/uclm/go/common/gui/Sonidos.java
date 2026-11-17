package es.uclm.go.common.gui;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.LineUnavailableException;

/**
 * Los efectos de sonido del juego. No hay ficheros de audio: cada sonido se fabrica con unas
 * pocas fórmulas (ruido que se apaga, tonos con su envolvente) y se guarda la primera vez.
 * Suenan en un hilo aparte, para no frenar la ventana. Si el equipo no tiene salida de sonido,
 * no pasa nada: simplemente no suenan. Se pueden silenciar (se recuerda en las Preferencias).
 */
public final class Sonidos {

    /** Los efectos que hay. */
    public enum Efecto {
        /** Una piedra sobre la madera: un golpe seco y corto. */
        PIEDRA,
        /** Una piedra que captura: el golpe y, enseguida, piedras que caen en el cuenco. */
        CAPTURA,
        /** Pasar: un tono suave que baja. */
        PASE,
        /** Cada segundo de los últimos de un periodo de byo-yomi. */
        TICTAC,
        /** Fin de la partida: dos notas. */
        FIN
    }

    // Constantes
    private static final float MUESTREO = 44_100f;
    private static final AudioFormat FORMATO = new AudioFormat(MUESTREO, 16, 1, true, false);

    // Atributos
    private static final Map<Efecto, byte[]> MUESTRAS = new EnumMap<>(Efecto.class);
    private static final ExecutorService HILO = Executors.newSingleThreadExecutor(t -> {
        Thread h = new Thread(t, "Sonidos");
        h.setDaemon(true);
        return h;
    });
    private static volatile boolean sinAudio;   // no hay salida de sonido: no se vuelve a intentar

    // Constructores
    /** Clase de utilidades: no se crean objetos de ella. Con -Dgo.sinSonido=true no suena nada (los tests). */
    private Sonidos() {
    }

    // Metodos
    /**
     * Hace sonar un efecto, si el sonido está activado. No espera a que termine.
     *
     * @param efecto el efecto
     */
    public static void sonar(Efecto efecto) {
        if (sinAudio || Boolean.getBoolean("go.sinSonido") || !Preferencias.get().isSonido()) {
            return;
        }
        HILO.execute(() -> reproducir(efecto));
    }

    private static void reproducir(Efecto efecto) {
        try {
            byte[] datos = muestras(efecto);
            Clip clip = AudioSystem.getClip();
            clip.open(FORMATO, datos, 0, datos.length);
            clip.addLineListener(e -> {
                if (e.getType() == javax.sound.sampled.LineEvent.Type.STOP) {
                    clip.close();
                }
            });
            clip.start();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            sinAudio = true;   // sin tarjeta de sonido (o en un servidor sin ventana): silencio
        }
    }

    /**
     * Las muestras PCM (16 bits, mono, 44,1 kHz) de un efecto; se fabrican la primera vez.
     *
     * @param efecto el efecto
     * @return los bytes, listos para un Clip
     */
    static synchronized byte[] muestras(Efecto efecto) {
        return MUESTRAS.computeIfAbsent(efecto, Sonidos::fabricar);
    }

    private static byte[] fabricar(Efecto efecto) {
        return switch (efecto) {
            case PIEDRA -> aBytes(golpe(0.11, 0, new Random(1)));
            case CAPTURA -> {
                double[] golpe = golpe(0.11, 0, new Random(2));
                double[] todo = new double[(int) (MUESTREO * 0.42)];
                sumar(todo, golpe, 0, 1);
                Random azar = new Random(3);
                for (int k = 0; k < 4; k++) {   // piedras pequeñas que caen al cuenco
                    sumar(todo, golpe(0.05, 2200 + azar.nextInt(1500), azar),
                            (int) (MUESTREO * (0.12 + 0.06 * k)), 0.35);
                }
                yield aBytes(todo);
            }
            case PASE -> aBytes(tono(520, 380, 0.22, 0.25));
            case TICTAC -> aBytes(golpe(0.03, 3500, new Random(4)));
            case FIN -> {
                double[] todo = new double[(int) (MUESTREO * 0.75)];
                sumar(todo, tono(660, 660, 0.35, 0.3), 0, 1);
                sumar(todo, tono(880, 880, 0.4, 0.3), (int) (MUESTREO * 0.18), 1);
                yield aBytes(todo);
            }
        };
    }

    /**
     * Un golpe de piedra: ruido filtrado que se apaga enseguida, más un "toc" grave de la madera.
     *
     * @param segundos lo que dura
     * @param agudo    si no es 0, la frecuencia de un resonador que lo hace más agudo
     */
    private static double[] golpe(double segundos, double agudo, Random azar) {
        int n = (int) (MUESTREO * segundos);
        double[] s = new double[n];
        double filtrado = 0;
        for (int i = 0; i < n; i++) {
            double t = i / MUESTREO;
            double envolvente = Math.exp(-t * 70);
            filtrado += 0.35 * (azar.nextDouble() * 2 - 1 - filtrado);   // pasa-bajos sencillo
            double toc = Math.sin(2 * Math.PI * 180 * t) * Math.exp(-t * 45);
            double resonancia = agudo == 0 ? 0 : Math.sin(2 * Math.PI * agudo * t) * Math.exp(-t * 90);
            s[i] = 0.55 * filtrado * envolvente + 0.45 * toc + 0.4 * resonancia;
        }
        return s;
    }

    /** Un tono que va de una frecuencia a otra, con ataque rápido y final suave. */
    private static double[] tono(double desde, double hasta, double segundos, double volumen) {
        int n = (int) (MUESTREO * segundos);
        double[] s = new double[n];
        double fase = 0;
        for (int i = 0; i < n; i++) {
            double avance = i / (double) n;
            double frecuencia = desde + (hasta - desde) * avance;
            fase += 2 * Math.PI * frecuencia / MUESTREO;
            double envolvente = Math.min(1, i / (MUESTREO * 0.01)) * Math.pow(1 - avance, 2);
            s[i] = volumen * envolvente * (Math.sin(fase) + 0.25 * Math.sin(2 * fase));
        }
        return s;
    }

    /** Suma b en a a partir de la posición desde, multiplicado por peso (lo que no cabe se pierde). */
    private static void sumar(double[] a, double[] b, int desde, double peso) {
        for (int i = 0; i < b.length && desde + i < a.length; i++) {
            a[desde + i] += peso * b[i];
        }
    }

    /** De muestras entre -1 y 1 a PCM de 16 bits (little endian), recortando lo que se pase. */
    private static byte[] aBytes(double[] s) {
        byte[] bytes = new byte[s.length * 2];
        for (int i = 0; i < s.length; i++) {
            int v = (int) Math.round(Math.max(-1, Math.min(1, s[i] * 0.8)) * Short.MAX_VALUE);
            bytes[2 * i] = (byte) v;
            bytes[2 * i + 1] = (byte) (v >> 8);
        }
        return bytes;
    }
}
