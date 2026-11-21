// La conexión del cliente web con el servidor: el WebSocket a /ws, el saludo, el LOGIN, el latido y la
// reconexión. Hace lo mismo que client/Conexion.java y client/gui/ClienteGo.java del escritorio.
// Sin dependencias del navegador: el WebSocket y los temporizadores se pueden sustituir (los tests de Node
// usan un socket y un reloj falsos).

import {
  INTERVALO_PING_MS, PLAZO_RECONEXION_S, TIEMPO_SIN_NOTICIAS_MS, VERSION, Mensaje, escribir,
} from './protocolo.js';

// Constantes
/** En qué punto está la conexión. */
export const ESTADO = Object.freeze({
  /** Todavía no se ha llamado a entrar(). */
  INACTIVA: 'INACTIVA',
  /** Abriendo el WebSocket y esperando la respuesta al LOGIN (la primera vez). */
  CONECTANDO: 'CONECTANDO',
  /** Hemos entrado: se puede enviar y llegan los mensajes. */
  DENTRO: 'DENTRO',
  /** Se ha cortado y se está volviendo a entrar con el mismo nombre y contraseña. */
  RECONECTANDO: 'RECONECTANDO',
  /** Se ha acabado el plazo de la reconexión: hay que volver a entrar a mano. */
  PERDIDA: 'PERDIDA',
  /** La hemos cerrado nosotros (BYE) o ha fallado el primer intento de entrar. */
  CERRADA: 'CERRADA',
});

/**
 * Cuánto se sigue intentando reconectar: lo que tarda el servidor en notar que nos hemos ido (hasta
 * entonces contesta «ya está conectado») más lo que nos espera en la partida.
 */
export const PLAZO_RECONEXION_MS = TIEMPO_SIN_NOTICIAS_MS + PLAZO_RECONEXION_S * 1000;
export const ESPERA_INICIAL_MS = 500;
export const ESPERA_MAXIMA_MS = 8000;
/** Cuánto se espera a que se abra el WebSocket en cada intento. */
export const ESPERA_APERTURA_MS = 8000;
/** Cuánto se espera la respuesta al LOGIN en cada intento. */
export const ESPERA_RESPUESTA_MS = 5000;
/** Al volver a la pestaña: si el servidor no contesta al PING en este tiempo, la conexión se da por muerta. */
export const ESPERA_COMPROBACION_MS = 4000;

const ABIERTO = 1;   // WebSocket.OPEN
const CODIGO_NORMAL = 1000;

/** Los temporizadores de verdad (los tests pasan otros). `ahora` es la hora del reloj de pared: sigue con el móvil dormido. */
export const TEMPORIZADOR_REAL = Object.freeze({
  ahora: () => Date.now(),
  esperar: (ms, funcion) => setTimeout(funcion, ms),
  cancelar: (id) => clearTimeout(id),
  repetir: (ms, funcion) => setInterval(funcion, ms),
  cancelarRepeticion: (id) => clearInterval(id),
});

/** @returns {string} la dirección del WebSocket del mismo servidor que ha servido la página */
export function direccionWebSocket(ubicacion) {
  return `${ubicacion.protocol === 'https:' ? 'wss:' : 'ws:'}//${ubicacion.host}/ws`;
}

// Clases
/**
 * La conexión con el servidor. Se llama a entrar() una vez; después enviar() manda líneas y lo que llega se
 * entrega a `alMensaje` (todo menos HELLO, PONG y las respuestas al LOGIN). Si se corta después de haber
 * entrado, vuelve a conectar y a entrar sola con esperas cada vez más largas; el servidor espera a un jugador
 * desconectado, así que quien vuelve a tiempo sigue con su partida. Los cambios se avisan con `alEstado`.
 */
export class Conexion {
  // Atributos
  #url;
  #crearSocket;
  #reloj;
  #alMensaje;
  #alEstado;
  #nombre = '';
  #contrasena = '';        // solo en memoria, para reconectar
  #estado = ESTADO.INACTIVA;
  #socket = null;          // null si no hay ninguno al que hacer caso
  #cerrada = false;        // la hemos cerrado nosotros: nada de reconectar
  #intento = null;         // el intento de entrar en marcha: {ws, acabar(resultado), plazo}
  #reconectando = false;
  #esperaReconexion = null;
  #latido = null;
  #vigilante = null;       // el plazo de la comprobación al volver a la pestaña
  #ultimaNoticia = 0;
  #esperaInicialMs;

  // Constructores
  /**
   * @param {object} opciones
   * @param {string} opciones.url dirección del WebSocket (ver direccionWebSocket)
   * @param {function(Mensaje): void} opciones.alMensaje cada mensaje del servidor
   * @param {function(string, string): void} [opciones.alEstado] se llama con (estadoNuevo, estadoAnterior);
   *   al volver a entrar tras un corte, el estado nuevo es DENTRO y el anterior RECONECTANDO
   * @param {function(string): object} [opciones.crearSocket] crea el WebSocket (por defecto, el del navegador)
   * @param {object} [opciones.reloj] los temporizadores (por defecto, los de verdad)
   * @param {number} [opciones.esperaInicialMs] la primera espera al reconectar (los tests usan menos)
   */
  constructor({ url, alMensaje, alEstado = () => {}, crearSocket = (direccion) => new WebSocket(direccion),
    reloj = TEMPORIZADOR_REAL, esperaInicialMs = ESPERA_INICIAL_MS }) {
    this.#url = url;
    this.#alMensaje = alMensaje;
    this.#alEstado = alEstado;
    this.#crearSocket = crearSocket;
    this.#reloj = reloj;
    this.#esperaInicialMs = esperaInicialMs;
  }

  // Metodos
  /**
   * Abre la conexión, saluda y entra. Si el nombre no existe, el servidor crea la cuenta con esa contraseña.
   *
   * @param {string} nombre
   * @param {string} contrasena se guarda solo en memoria, para volver a entrar si se corta
   * @returns {Promise<void>} se cumple al llegar LOGIN_OK; se rechaza con un Error cuyo texto es el motivo
   *   (contraseña incorrecta, servidor lleno, sin conexión...)
   */
  entrar(nombre, contrasena) {
    if (this.#estado !== ESTADO.INACTIVA) {
      return Promise.reject(new Error('La conexión ya se ha usado: hay que crear otra.'));
    }
    this.#nombre = nombre;
    this.#contrasena = contrasena;
    this.#cambiarEstado(ESTADO.CONECTANDO);
    return new Promise((cumplir, rechazar) => {
      this.#probar((resultado) => {
        if (resultado.ok) {
          this.#alEntrar();
          cumplir();
        } else {
          this.#soltarSocket();
          this.#cambiarEstado(ESTADO.CERRADA);
          rechazar(new Error(resultado.motivo));
        }
      });
    });
  }

  /**
   * Envía un mensaje al servidor. Si no hay conexión (por ejemplo, mientras se reconecta), no hace nada:
   * el mensaje se pierde, como en el escritorio.
   *
   * @returns {boolean} true si se ha enviado
   */
  enviar(comando, ...campos) {
    if (this.#estado !== ESTADO.DENTRO || this.#socket === null || this.#socket.readyState !== ABIERTO) {
      return false;
    }
    this.#socket.send(escribir(comando, ...campos));
    return true;
  }

  /** Se despide (BYE) y cierra. Si se estaba reconectando, deja de intentarlo. No vuelve a conectar. */
  cerrar() {
    if (this.#cerrada) {
      return;
    }
    this.#cerrada = true;
    if (this.#estado === ESTADO.CONECTANDO) {
      // Aún se estaba entrando por primera vez: quien espera a entrar() se entera (si no, esperaría siempre)
      this.#intento?.acabar({ ok: false, motivo: 'Se ha cancelado la entrada.' });
    }
    this.#pararTemporizadores();
    const ws = this.#socket;
    if (ws !== null && ws.readyState === ABIERTO) {
      try {
        ws.send(escribir('BYE'));
      } catch {
        // ya se estaba cerrando
      }
    }
    this.#soltarSocket(CODIGO_NORMAL);
    if (this.#estado !== ESTADO.CERRADA) {
      this.#cambiarEstado(ESTADO.CERRADA);
    }
  }

  /**
   * Para llamarlo al volver a la pestaña o al recuperar la red: un móvil con la pantalla apagada deja
   * los temporizadores parados y a veces la conexión se queda muerta sin avisar. Si el socket ya no
   * está abierto, se reconecta ya; si lo parece, se envía un PING y, si el servidor no contesta pronto,
   * se da por perdido.
   */
  comprobar() {
    if (this.#cerrada || this.#estado !== ESTADO.DENTRO) {
      return;
    }
    if (this.#socket === null || this.#socket.readyState !== ABIERTO) {
      this.#darPorCortada();
      return;
    }
    this.#socket.send(escribir('PING'));
    if (this.#vigilante === null) {
      this.#vigilante = this.#reloj.esperar(ESPERA_COMPROBACION_MS, () => {
        this.#vigilante = null;
        this.#darPorCortada();
      });
    }
  }

  /**
   * Un intento de entrar: abre un WebSocket nuevo, saluda, envía el LOGIN y espera la respuesta.
   * Llama a `acabar` una sola vez, en el acto, con {ok: true} o {ok: false, motivo}. Si sale bien, el
   * socket queda como el actual; si no, lo cierra.
   */
  #probar(acabar) {
    let ws;
    try {
      ws = this.#crearSocket(this.#url);
    } catch (error) {
      acabar({ ok: false, motivo: `No se ha podido conectar con el servidor (${error.message}).` });
      return;
    }
    this.#socket = ws;
    const intento = { ws, plazo: null, acabar: null };
    const terminar = (resultado) => {
      if (this.#intento !== intento) {
        return;
      }
      this.#intento = null;
      this.#reloj.cancelar(intento.plazo);
      if (!resultado.ok) {
        this.#soltarSocket();
      }
      acabar(resultado);
    };
    intento.acabar = terminar;
    this.#intento = intento;
    intento.plazo = this.#reloj.esperar(ESPERA_APERTURA_MS, () => {
      terminar({ ok: false, motivo: 'El servidor no contesta.' });
    });

    ws.onopen = () => {
      if (this.#socket !== ws) {
        return;
      }
      ws.send(escribir('HELLO', VERSION));
      ws.send(escribir('LOGIN', this.#nombre, this.#contrasena));
      if (this.#intento === intento) {
        this.#reloj.cancelar(intento.plazo);
        intento.plazo = this.#reloj.esperar(ESPERA_RESPUESTA_MS, () => {
          terminar({ ok: false, motivo: 'El servidor no ha contestado al intento de entrar.' });
        });
      }
    };
    ws.onmessage = (evento) => {
      if (this.#socket === ws) {
        this.#recibir(evento.data);
      }
    };
    ws.onclose = () => {
      if (this.#socket === ws) {
        this.#alCerrarseElSocket(ws);
      }
    };
    ws.onerror = () => {
      // Siempre va seguido de onclose: ahí se decide qué hacer
    };
  }

  /** Lo que llega por el socket actual. */
  #recibir(linea) {
    let mensaje;
    try {
      mensaje = Mensaje.parsear(linea);
    } catch {
      return;   // una línea que no se entiende: se ignora, como hace HiloLector
    }
    this.#ultimaNoticia = this.#reloj.ahora();
    this.#reloj.cancelar(this.#vigilante);
    this.#vigilante = null;
    const comando = mensaje.comando;
    if (comando === 'HELLO' || comando === 'PONG') {
      return;
    }
    if (this.#intento !== null) {
      // Mientras se entra, solo cuenta la respuesta al LOGIN; lo demás (el saludo) no es de nadie
      if (comando === 'LOGIN_OK') {
        this.#intento.acabar({ ok: true });
      } else if (comando === 'LOGIN_ERROR' || comando === 'ERROR') {
        this.#intento.acabar({ ok: false, motivo: mensaje.getResto(0) });
      }
      return;
    }
    this.#alMensaje(mensaje);
  }

  /** El WebSocket actual se ha cerrado (por el servidor, por la red o por nosotros). */
  #alCerrarseElSocket(ws) {
    if (this.#intento !== null && this.#intento.ws === ws) {
      this.#intento.acabar({ ok: false, motivo: 'No se ha podido conectar con el servidor.' });
      return;
    }
    if (this.#cerrada) {
      return;
    }
    this.#darPorCortada();
  }

  /** Se acaba de entrar (la primera vez o tras un corte): empieza el latido. */
  #alEntrar() {
    this.#ultimaNoticia = this.#reloj.ahora();
    this.#latido = this.#reloj.repetir(INTERVALO_PING_MS, () => this.#latir());
    this.#cambiarEstado(ESTADO.DENTRO);
  }

  /** Cada INTERVALO_PING_MS: PING, y si hace más de TIEMPO_SIN_NOTICIAS_MS que no sabemos nada, se da por cortada. */
  #latir() {
    if (this.#estado !== ESTADO.DENTRO || this.#socket === null) {
      return;
    }
    if (this.#reloj.ahora() - this.#ultimaNoticia > TIEMPO_SIN_NOTICIAS_MS) {
      this.#darPorCortada();
      return;
    }
    if (this.#socket.readyState === ABIERTO) {
      this.#socket.send(escribir('PING'));
    }
  }

  /**
   * La conexión ya no sirve (cerrada por el otro lado o muerta). Solo se llama con la sesión iniciada: se
   * intenta volver a entrar con el mismo nombre y contraseña.
   */
  #darPorCortada() {
    this.#pararTemporizadores();
    this.#soltarSocket();
    if (!this.#reconectando && !this.#cerrada) {
      this.#reconectar();
    }
  }

  /** Bucle de la reconexión: espera (cada vez el doble, hasta un máximo), prueba, y repite hasta que se acabe el plazo. */
  #reconectar() {
    this.#reconectando = true;
    this.#cambiarEstado(ESTADO.RECONECTANDO);
    const limite = this.#reloj.ahora() + PLAZO_RECONEXION_MS;
    let espera = this.#esperaInicialMs;
    const siguiente = () => {
      this.#esperaReconexion = this.#reloj.esperar(espera, () => {
        this.#esperaReconexion = null;
        espera = Math.min(espera * 2, ESPERA_MAXIMA_MS);
        this.#probar((resultado) => {
          if (this.#cerrada) {
            return;
          }
          if (resultado.ok) {
            this.#reconectando = false;
            this.#alEntrar();
          } else if (this.#reloj.ahora() >= limite) {
            this.#reconectando = false;
            this.#cambiarEstado(ESTADO.PERDIDA);
          } else {
            siguiente();
          }
        });
      });
    };
    siguiente();
  }

  #pararTemporizadores() {
    this.#reloj.cancelarRepeticion(this.#latido);
    this.#latido = null;
    this.#reloj.cancelar(this.#vigilante);
    this.#vigilante = null;
    this.#reloj.cancelar(this.#esperaReconexion);
    this.#esperaReconexion = null;
    if (this.#intento !== null) {
      this.#reloj.cancelar(this.#intento.plazo);
      this.#intento = null;
    }
  }

  /** Deja de hacer caso al socket actual y lo cierra (sin esperar a que avise de que se ha cerrado). */
  #soltarSocket(codigo) {
    const ws = this.#socket;
    this.#socket = null;
    if (ws === null) {
      return;
    }
    ws.onopen = null;
    ws.onmessage = null;
    ws.onclose = null;
    ws.onerror = null;
    try {
      ws.close(codigo);
    } catch {
      // ya estaba cerrado
    }
  }

  #cambiarEstado(nuevo) {
    const anterior = this.#estado;
    if (anterior === nuevo) {
      return;
    }
    this.#estado = nuevo;
    this.#alEstado(nuevo, anterior);
  }

  // Getters
  get estado() {
    return this.#estado;
  }

  get nombre() {
    return this.#nombre;
  }
}
