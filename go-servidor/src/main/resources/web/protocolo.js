// Protocolo de Go en red (versión 2): copia en JavaScript de common/protocol/Protocol.java y Mensaje.java.
// Una línea de texto por mensaje: COMANDO|campo1|campo2|... Ver docs/protocolo.md.
// Sin dependencias: lo usan el navegador y, en los tests, Node.

// Constantes
export const SEPARADOR = '|';
export const SEPARADOR_LISTA = ';';
export const SEPARADOR_ELEMENTO = ',';

export const VERSION = 2;
export const INTERVALO_PING_MS = 10000;
export const TIEMPO_SIN_NOTICIAS_MS = 3 * INTERVALO_PING_MS;
export const PLAZO_RECONEXION_S = 60;
export const LONGITUD_MAXIMA_LINEA = 4096;
export const LONGITUD_MAXIMA_NOMBRE = 20;
export const LONGITUD_MAXIMA_CHAT = 500;
export const KOMI_PARTIDA_RAPIDA = 7.5;
export const TIEMPO_PRINCIPAL_MAXIMO_S = 3 * 60 * 60;
export const BYOYOMI_MAXIMO_S = 5 * 60;
export const PERIODOS_MAXIMOS = 20;

export const CAPACIDADES = Object.freeze(['RELOJ', 'RECONEXION', 'REVANCHA', 'HANDICAP', 'RETO', 'RAPIDA', 'DESHACER']);

export const COLOR_NEGRA = 'NEGRA';
export const COLOR_BLANCA = 'BLANCA';
export const COLOR_VACIA = 'VACIA';
export const COLOR_AZAR = 'AZAR';
export const ROL_ESPECTADOR = 'ESPECTADOR';

export const ESTADO_SALA = 'SALA';
export const ESTADO_JUGANDO = 'JUGANDO';
export const ESTADO_MIRANDO = 'MIRANDO';

export const PARTIDA_ESPERANDO = 'ESPERANDO';
export const PARTIDA_JUGANDO = 'JUGANDO';
export const PARTIDA_RECUENTO = 'RECUENTO';

export const MOTIVO_PUNTOS = 'PUNTOS';
export const MOTIVO_ABANDONO = 'ABANDONO';
export const MOTIVO_TIEMPO = 'TIEMPO';
export const MOTIVO_DESCONEXION = 'DESCONEXION';

/** Los mismos comandos que el enum Protocol.Comando (los mismos nombres, en el mismo orden). */
export const COMANDOS = Object.freeze([
  'LOGIN', 'CREATE', 'JOIN', 'WATCH', 'LEAVE', 'MOVE', 'PASS', 'RESIGN', 'MARK', 'ACCEPT', 'RESUME', 'BYE',
  'CHALLENGE_ACCEPT', 'QUICK', 'QUICK_CANCEL',
  'LOGIN_OK', 'LOGIN_ERROR', 'PLAYERS', 'GAMES', 'START', 'MOVED', 'PASSED', 'INVALID', 'SCORING', 'DEAD',
  'ACCEPTED', 'RESUMED', 'GAME_OVER', 'INFO', 'ERROR', 'CLOCK', 'AWAY', 'BACK', 'UNDONE',
  'CHALLENGE', 'CHALLENGE_DECLINE', 'UNDO', 'UNDO_DECLINE', 'REMATCH',
  'CHAT', 'STATS', 'RANKING', 'HISTORY', 'REPLAY', 'PING', 'PONG', 'HELLO',
]);

const CONJUNTO_COMANDOS = new Set(COMANDOS);
const ENTERO = /^[+-]?\d+$/;
const DECIMAL = /^[+-]?\d+(\.\d+)?$/;
const NOMBRE_VALIDO = new RegExp(`^[\\p{L}\\p{N}_]{1,${LONGITUD_MAXIMA_NOMBRE}}$`, 'u');

// Clases
/**
 * Un mensaje del protocolo: un comando y sus campos (inmutable). Se escribe con toLinea() y se
 * lee con parsear(). El último campo puede llevar '|' (el texto de un CHAT): getResto(i) lo une.
 * Cualquier error de formato lanza un Error.
 */
export class Mensaje {
  #comando;
  #campos;

  /**
   * @param {string} comando uno de COMANDOS
   * @param {...string} campos los campos, en orden (ninguno es obligatorio); si no son texto se convierten
   * @throws {Error} si el comando no existe, si un campo tiene un salto de línea o si uno que no es el
   *   último tiene '|'
   */
  constructor(comando, ...campos) {
    if (!CONJUNTO_COMANDOS.has(comando)) {
      throw new Error(`Comando desconocido: "${comando}"`);
    }
    campos = campos.map((campo) => {
      if (campo === null || campo === undefined) {
        throw new Error(`Un campo de ${comando} es nulo.`);
      }
      return String(campo);
    });
    campos.forEach((campo, i) => {
      if (campo.includes('\n') || campo.includes('\r')) {
        throw new Error(`El campo ${i} de ${comando} tiene un salto de línea.`);
      }
      if (i < campos.length - 1 && campo.includes(SEPARADOR)) {
        throw new Error(`El campo ${i} de ${comando} contiene '${SEPARADOR}' y no es el último.`);
      }
    });
    this.#comando = comando;
    this.#campos = Object.freeze(campos);
    Object.freeze(this);
  }

  /**
   * Lee un mensaje de una línea recibida (sin el salto de línea final).
   *
   * @param {string} linea por ejemplo "MOVED|NEGRA|3|4"
   * @returns {Mensaje}
   * @throws {Error} si la línea está vacía o el comando no existe
   */
  static parsear(linea) {
    // Los campos son lo que va detrás del comando. Si el último traía '|', llega partido en varios
    // trozos y getResto() los vuelve a unir.
    const partes = String(linea).split(SEPARADOR);
    return new Mensaje(partes[0], ...partes.slice(1));
  }

  /** @returns {string} la línea de texto, sin el salto de línea final ("MOVE|3|4", "PASS", "DEAD|") */
  toLinea() {
    return [this.#comando, ...this.#campos].join(SEPARADOR);
  }

  toString() {
    return this.toLinea();
  }

  #comprobarIndice(i) {
    if (!Number.isInteger(i) || i < 0 || i >= this.#campos.length) {
      throw new Error(`El mensaje ${this.#comando} no tiene el campo ${i} (tiene ${this.#campos.length}).`);
    }
  }

  // Getters
  get comando() {
    return this.#comando;
  }

  get numeroCampos() {
    return this.#campos.length;
  }

  /** @returns {string} el campo i (desde 0) */
  getCampo(i) {
    this.#comprobarIndice(i);
    return this.#campos[i];
  }

  /** @returns {number} el campo i como entero; lanza Error si no lo es */
  getEntero(i) {
    const texto = this.getCampo(i);
    if (!ENTERO.test(texto)) {
      throw new Error(`El campo ${i} de ${this.#comando} no es un entero: "${texto}"`);
    }
    return Number.parseInt(texto, 10);
  }

  /** @returns {number} el campo i como decimal escrito con punto ("7.5"); lanza Error si no lo es */
  getDecimal(i) {
    const texto = this.getCampo(i);
    if (!DECIMAL.test(texto)) {
      throw new Error(`El campo ${i} de ${this.#comando} no es un decimal: "${texto}"`);
    }
    return Number.parseFloat(texto);
  }

  /** @returns {string} el texto desde el campo i hasta el final, unido con '|' (el texto libre de un CHAT) */
  getResto(i) {
    this.#comprobarIndice(i);
    return this.#campos.slice(i).join(SEPARADOR);
  }

  /** @returns {string[][]} el campo i separado en elementos y datos (ver separarLista) */
  getLista(i) {
    return separarLista(this.getCampo(i));
  }
}

// Metodos
/**
 * Escribe un mensaje como línea de texto (atajo de new Mensaje(...).toLinea()).
 *
 * @returns {string}
 */
export function escribir(comando, ...campos) {
  return new Mensaje(comando, ...campos).toLinea();
}

/**
 * Separa un campo en elementos (por ';') y datos (por ','). Conserva los datos vacíos.
 *
 * @param {string} texto
 * @returns {string[][]} una lista vacía si el texto está vacío
 */
export function separarLista(texto) {
  if (texto === '') {
    return [];
  }
  return texto.split(SEPARADOR_LISTA).map((elemento) => elemento.split(SEPARADOR_ELEMENTO));
}

/**
 * Une elementos en un solo campo (lo contrario de separarLista).
 *
 * @param {string[][]} elementos cada uno, con sus datos
 * @returns {string}
 * @throws {Error} si un elemento no tiene datos o algún dato lleva un separador o un salto de línea
 */
export function unirLista(elementos) {
  return elementos.map((elemento) => {
    if (elemento.length === 0) {
      throw new Error('Un elemento de la lista no tiene datos.');
    }
    return elemento.map((dato) => {
      dato = String(dato);
      if (/[|;,\r\n]/.test(dato)) {
        throw new Error(`Dato no válido en una lista: "${dato}"`);
      }
      return dato;
    }).join(SEPARADOR_ELEMENTO);
  }).join(SEPARADOR_LISTA);
}

/** @returns {string} el número con punto y un decimal ("7.5"), sea cual sea el idioma del navegador */
export function formatearDecimal(valor) {
  return valor.toFixed(1);
}

/** @returns {boolean} true si el nombre tiene de 1 a 20 letras (también con ñ y tildes), números o '_' */
export function esNombreValido(nombre) {
  return typeof nombre === 'string' && NOMBRE_VALIDO.test(nombre);
}

/** @returns {string} NEGRA ↔ BLANCA (VACIA se queda como está) */
export function opuesto(color) {
  if (color === COLOR_NEGRA) {
    return COLOR_BLANCA;
  }
  return color === COLOR_BLANCA ? COLOR_NEGRA : color;
}

// Lectura de los mensajes del servidor que traen datos estructurados

/**
 * HELLO|versión|capacidades (la respuesta al saludo).
 *
 * @returns {{version: number, capacidades: string[]}}
 */
export function leerSaludo(m) {
  const capacidades = m.numeroCampos > 1 && m.getCampo(1) !== '' ? m.getCampo(1).split(SEPARADOR_ELEMENTO) : [];
  return { version: m.getEntero(0), capacidades };
}

/**
 * PLAYERS|nombre,estado;...
 *
 * @returns {{nombre: string, estado: string}[]}
 */
export function leerJugadores(m) {
  return m.getLista(0).map(([nombre, estado]) => ({ nombre, estado }));
}

/**
 * Las opciones de tiempo y hándicap que se repiten en START, GAMES, CREATE y CHALLENGE.
 *
 * @returns {{principalS: number, byoyomiS: number, periodos: number, handicap: number}}
 */
function opcionesDePartida(principal, byoyomi, periodos, handicap) {
  return {
    principalS: Number.parseInt(principal, 10),
    byoyomiS: Number.parseInt(byoyomi, 10),
    periodos: Number.parseInt(periodos, 10),
    handicap: handicap === undefined ? 0 : Number.parseInt(handicap, 10),
  };
}

/**
 * GAMES|id,negras,blancas,tamaño,estado,principal,byoyomi,periodos,handicap;... (las partidas más
 * viejas no traen tiempo ni hándicap: valen 0).
 *
 * @returns {{id: number, negras: string, blancas: string, tamano: number, estado: string,
 *   principalS: number, byoyomiS: number, periodos: number, handicap: number}[]}
 */
export function leerPartidas(m) {
  return m.getLista(0).map(([id, negras, blancas, tamano, estado, principal = '0', byoyomi = '0',
    periodos = '0', handicap = '0']) => ({
    id: Number.parseInt(id, 10),
    negras,
    blancas,
    tamano: Number.parseInt(tamano, 10),
    estado,
    ...opcionesDePartida(principal, byoyomi, periodos, handicap),
  }));
}

/**
 * START|id|tamaño|komi|negras|blancas|papel|principal|byoyomi|periodos|handicap
 *
 * @returns {{id: number, tamano: number, komi: number, negras: string, blancas: string, papel: string,
 *   principalS: number, byoyomiS: number, periodos: number, handicap: number}}
 */
export function leerInicio(m) {
  return {
    id: m.getEntero(0),
    tamano: m.getEntero(1),
    komi: m.getDecimal(2),
    negras: m.getCampo(3),
    blancas: m.getCampo(4),
    papel: m.getCampo(5),
    ...opcionesDePartida(m.getCampo(6), m.getCampo(7), m.getCampo(8),
      m.numeroCampos > 9 ? m.getCampo(9) : undefined),
  };
}

/**
 * CHALLENGE|retador|tamaño|komi|colorDelRetador|principal|byoyomi|periodos|handicap (el que recibe el retado).
 *
 * @returns {{retador: string, tamano: number, komi: number, color: string, principalS: number,
 *   byoyomiS: number, periodos: number, handicap: number}}
 */
export function leerReto(m) {
  return {
    retador: m.getCampo(0),
    tamano: m.getEntero(1),
    komi: m.getDecimal(2),
    color: m.getCampo(3),
    ...opcionesDePartida(m.numeroCampos > 4 ? m.getCampo(4) : '0', m.numeroCampos > 5 ? m.getCampo(5) : '0',
      m.numeroCampos > 6 ? m.getCampo(6) : '0', m.numeroCampos > 7 ? m.getCampo(7) : undefined),
  };
}

/**
 * CLOCK|enMarcha|principalN|periodosN|relojN|principalB|periodosB|relojB (tiempos en milisegundos).
 *
 * @returns {{enMarcha: string, negras: number[], blancas: number[]}} cada color, como
 *   [tiempo principal, periodos, lo que marca su reloj]
 */
export function leerReloj(m) {
  return {
    enMarcha: m.getCampo(0),
    negras: [m.getEntero(1), m.getEntero(2), m.getEntero(3)],
    blancas: [m.getEntero(4), m.getEntero(5), m.getEntero(6)],
  };
}

/**
 * DEAD|x,y;x,y;... (la lista completa de piedras muertas marcadas).
 *
 * @returns {{x: number, y: number}[]}
 */
export function leerMuertas(m) {
  return m.getLista(0).map(([x, y]) => ({ x: Number.parseInt(x, 10), y: Number.parseInt(y, 10) }));
}

/**
 * GAME_OVER|ganador|motivo|puntosNegras|puntosBlancas
 *
 * @returns {{ganador: string, motivo: string, puntosNegras: number, puntosBlancas: number}}
 */
export function leerFinal(m) {
  return {
    ganador: m.getCampo(0),
    motivo: m.getCampo(1),
    puntosNegras: m.getDecimal(2),
    puntosBlancas: m.getDecimal(3),
  };
}

/**
 * STATS|partidas|ganadas|perdidas|empatadas|elo
 *
 * @returns {{partidas: number, ganadas: number, perdidas: number, empatadas: number, elo: number}}
 */
export function leerEstadisticas(m) {
  return {
    partidas: m.getEntero(0),
    ganadas: m.getEntero(1),
    perdidas: m.getEntero(2),
    empatadas: m.getEntero(3),
    elo: m.getEntero(4),
  };
}

/**
 * RANKING|nombre,partidas,ganadas,elo;...
 *
 * @returns {{nombre: string, partidas: number, ganadas: number, elo: number}[]}
 */
export function leerRanking(m) {
  return m.getLista(0).map(([nombre, partidas, ganadas, elo]) => ({
    nombre,
    partidas: Number.parseInt(partidas, 10),
    ganadas: Number.parseInt(ganadas, 10),
    elo: Number.parseInt(elo, 10),
  }));
}

/**
 * HISTORY|id,fecha,tamaño,miColor,rival,ganador,motivo,puntosN,puntosB,movimientos,elo,cambioElo;... (las
 * partidas del jugador, de la más reciente a la más antigua). Los puntos, el Elo y su cambio van vacíos si no
 * hay (`null`).
 *
 * @returns {{id: number, fecha: string, tamano: number, miColor: string, rival: string, ganador: string,
 *   motivo: string, puntosNegras: number|null, puntosBlancas: number|null, movimientos: number,
 *   elo: number|null, cambioElo: number|null}[]}
 */
export function leerHistorial(m) {
  const numero = (texto) => (texto === '' ? null : Number(texto));
  return m.getLista(0).map(([id, fecha, tamano, miColor, rival, ganador, motivo, puntosN, puntosB, movimientos,
    elo = '', cambio = '']) => ({
    id: Number.parseInt(id, 10),
    fecha,
    tamano: Number.parseInt(tamano, 10),
    miColor,
    rival,
    ganador,
    motivo,
    puntosNegras: numero(puntosN),
    puntosBlancas: numero(puntosB),
    movimientos: Number.parseInt(movimientos, 10),
    elo: numero(elo),
    cambioElo: numero(cambio),
  }));
}

/**
 * REPLAY|id|fecha|tamaño|komi|negras|blancas|ganador|motivo|puntosN|puntosB|movimientos|handicap, donde cada
 * movimiento es «color,tipo,x,y,capturas,tiempoMs» (`tipo`: JUGADA, PASE o ABANDONO; x e y vacíos si no es una
 * jugada) y el hándicap puede faltar (0).
 *
 * @returns {{id: number, fecha: string, tamano: number, komi: number, negras: string, blancas: string,
 *   ganador: string, motivo: string, puntosNegras: number|null, puntosBlancas: number|null, handicap: number,
 *   movimientos: {color: string, tipo: string, x: number|null, y: number|null, capturas: number,
 *   tiempoMs: number}[]}}
 * @throws {Error} si falta algún dato o un movimiento está mal escrito
 */
export function leerRepeticion(m) {
  const hayPuntos = m.getCampo(8) !== '';
  return {
    id: m.getEntero(0),
    fecha: m.getCampo(1),
    tamano: m.getEntero(2),
    komi: m.getDecimal(3),
    negras: m.getCampo(4),
    blancas: m.getCampo(5),
    ganador: m.getCampo(6),
    motivo: m.getCampo(7),
    puntosNegras: hayPuntos ? m.getDecimal(8) : null,
    puntosBlancas: hayPuntos ? m.getDecimal(9) : null,
    movimientos: m.getLista(10).map(leerMovimiento),
    handicap: m.numeroCampos > 11 ? m.getEntero(11) : 0,
  };
}

/** Un movimiento de REPLAY: «color,tipo,x,y,capturas,tiempoMs». */
function leerMovimiento(datos) {
  if (datos.length !== 6) {
    throw new Error(`Un movimiento tiene 6 datos, no ${datos.length}.`);
  }
  const [color, tipo, x, y, capturas, tiempo] = datos;
  if (tipo !== 'JUGADA' && tipo !== 'PASE' && tipo !== 'ABANDONO') {
    throw new Error(`Tipo de movimiento desconocido: "${tipo}"`);
  }
  if (color !== COLOR_NEGRA && color !== COLOR_BLANCA) {
    throw new Error(`Color de movimiento no válido: "${color}"`);
  }
  const entero = (texto) => {
    if (!ENTERO.test(texto)) {
      throw new Error(`Número no válido en un movimiento: "${texto}"`);
    }
    return Number.parseInt(texto, 10);
  };
  if (tipo === 'JUGADA' && (x === '' || y === '')) {
    throw new Error('Una jugada sin casilla.');
  }
  return {
    color,
    tipo,
    x: tipo === 'JUGADA' ? entero(x) : null,
    y: tipo === 'JUGADA' ? entero(y) : null,
    capturas: entero(capturas),
    tiempoMs: entero(tiempo),
  };
}
