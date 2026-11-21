// Reglas del Go: copia en JavaScript de common/model (Board, GameState, GoRules y Handicap).
// Hace falta porque MOVED solo trae la jugada (no las capturas) y UNDONE obliga a volver atrás.
// OJO: quien decide si una jugada vale es el servidor; esto sirve para pintar el tablero, avisar
// antes de enviar una jugada y recalcular. partidas-cruce.json (generado por Java con GoRules)
// comprueba que las dos copias dan siempre lo mismo.

import { COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA, opuesto } from './protocolo.js';

// Constantes
export const TAMANOS = Object.freeze([9, 13, 19]);
export const HANDICAP_MINIMO = 2;
export const HANDICAP_MAXIMO = 9;

export const FASE_JUGANDO = 'JUGANDO';
export const FASE_RECUENTO = 'RECUENTO';
export const FASE_TERMINADA = 'TERMINADA';

/** Por qué no vale una jugada (los mismos nombres que ResultadoJugada.Tipo y que INVALID). */
export const MOTIVO_CASILLA_OCUPADA = 'CASILLA_OCUPADA';
export const MOTIVO_SUICIDIO = 'SUICIDIO';
export const MOTIVO_KO = 'KO';
export const MOTIVO_NO_ES_TU_TURNO = 'NO_ES_TU_TURNO';
export const MOTIVO_FUERA_DEL_TABLERO = 'FUERA_DEL_TABLERO';
export const MOTIVO_PARTIDA_NO_EN_JUEGO = 'PARTIDA_NO_EN_JUEGO';

const VACIA = 0;
const NEGRA = 1;
const BLANCA = 2;
const TAMANO_MAXIMO = 19;
const LETRAS = '.XO';   // para aTexto(): vacía, negra y blanca

// Metodos
/** @returns {boolean} true si son 0 piedras (sin ventaja) o de 2 a 9 */
export function esHandicapValido(piedras) {
  return Number.isInteger(piedras) && (piedras === 0 || (piedras >= HANDICAP_MINIMO && piedras <= HANDICAP_MAXIMO));
}

/**
 * Dónde van las piedras de ventaja de las negras (como common.model.Handicap): en los puntos
 * marcados, en el orden tradicional; en la línea 3 en 9x9 y en la 4 en los tableros grandes.
 *
 * @param {number} tamano 9, 13 o 19
 * @param {number} piedras 0 o de 2 a 9
 * @returns {{x: number, y: number}[]} las casillas, sin repetir (vacío si no hay ventaja)
 * @throws {Error} si el número de piedras no es válido
 */
export function casillasHandicap(tamano, piedras) {
  if (!esHandicapValido(piedras)) {
    throw new Error(`El hándicap debe ser 0 o de ${HANDICAP_MINIMO} a ${HANDICAP_MAXIMO} piedras.`);
  }
  const cerca = tamano < 13 ? 2 : 3;
  const lejos = tamano - 1 - cerca;
  const medio = Math.floor(tamano / 2);
  const esquinas = [{ x: lejos, y: cerca }, { x: cerca, y: lejos }, { x: lejos, y: lejos }, { x: cerca, y: cerca }];
  const lados = [{ x: cerca, y: medio }, { x: lejos, y: medio }, { x: medio, y: cerca }, { x: medio, y: lejos }];

  const casillas = esquinas.slice(0, Math.min(piedras, 4));
  // Con 5, 7 y 9 piedras una va al centro; el resto, a los lados (primero izquierda y derecha)
  const enLosLados = Math.floor(Math.max(0, piedras - 4) / 2) * 2;
  casillas.push(...lados.slice(0, enLosLados));
  if (piedras > 4 && piedras % 2 !== 0) {
    casillas.push({ x: medio, y: medio });
  }
  return casillas;
}

function aNumero(color) {
  return color === COLOR_NEGRA ? NEGRA : color === COLOR_BLANCA ? BLANCA : VACIA;
}

function aColor(numero) {
  return numero === NEGRA ? COLOR_NEGRA : numero === BLANCA ? COLOR_BLANCA : COLOR_VACIA;
}

// Clases
/**
 * Una partida: tablero, turno, fase, capturas, pases y el historial de posiciones (para el ko:
 * superko posicional, no se puede repetir ninguna posición anterior). Se puede deshacer: guarda
 * lo que había antes de cada jugada y cada pase.
 */
export class Partida {
  #tamano;
  #komi;
  #handicap;
  #celdas;                    // Uint8Array de tamano*tamano; la casilla (x, y) está en y*tamano + x
  #turno;
  #fase = FASE_JUGANDO;
  #capturas = [0, 0];         // piedras rivales capturadas por las negras y por las blancas
  #pases = 0;
  #numeroJugada = 0;
  #ultima = null;
  #ganador = null;
  #claves = [];               // la posición tras cada jugada, en orden; sirve para deshacer
  #historial = new Set();     // las mismas, para saber si una posición ya salió
  #anteriores = [];           // lo que había antes de cada jugada y cada pase

  /**
   * @param {number} tamano 9, 13 o 19 (cualquiera de 2 a 19 vale)
   * @param {number} komi puntos para las blancas
   * @param {number} [handicap] piedras de ventaja de las negras: 0 (empiezan las negras) o de 2 a 9
   *   (ya puestas; empiezan las blancas)
   * @throws {Error} si el tamaño o el hándicap no son válidos
   */
  constructor(tamano, komi, handicap = 0) {
    if (!Number.isInteger(tamano) || tamano < 2 || tamano > TAMANO_MAXIMO) {
      throw new Error(`Tamaño de tablero no válido: ${tamano}`);
    }
    this.#tamano = tamano;
    this.#komi = komi;
    this.#handicap = handicap;
    this.#celdas = new Uint8Array(tamano * tamano);
    for (const { x, y } of casillasHandicap(tamano, handicap)) {
      this.#celdas[y * tamano + x] = NEGRA;
    }
    this.#turno = handicap === 0 ? COLOR_NEGRA : COLOR_BLANCA;
    this.#registrarPosicion();
  }

  // Metodos
  /**
   * Intenta colocar una piedra. Si es legal actualiza la partida; si no, no cambia nada.
   *
   * @param {string} color NEGRA o BLANCA
   * @returns {{valida: true, capturadas: {x: number, y: number}[]} | {valida: false, motivo: string}}
   */
  jugar(color, x, y) {
    const simulacion = this.#simular(color, x, y);
    if (simulacion.motivo !== null) {
      return { valida: false, motivo: simulacion.motivo };
    }
    this.#guardarAnterior();
    this.#celdas = simulacion.celdas;
    this.#capturas[this.#turno === COLOR_NEGRA ? 0 : 1] += simulacion.capturadas.length;
    this.#ultima = { x, y };
    this.#pases = 0;
    this.#numeroJugada++;
    this.#turno = opuesto(this.#turno);
    this.#registrarPosicion();
    return { valida: true, capturadas: simulacion.capturadas };
  }

  /** @returns {boolean} true si la jugada es legal ahora, sin cambiar nada */
  esLegal(color, x, y) {
    return this.#simular(color, x, y).motivo === null;
  }

  /** @returns {string|null} por qué no vale la jugada ahora (un MOTIVO_*), o null si vale; no cambia nada */
  porQueNoVale(color, x, y) {
    return this.#simular(color, x, y).motivo;
  }

  /**
   * Pasar turno. Dos pases seguidos llevan al recuento.
   *
   * @returns {{valida: true} | {valida: false, motivo: string}}
   */
  pasar(color) {
    if (this.#fase !== FASE_JUGANDO) {
      return { valida: false, motivo: MOTIVO_PARTIDA_NO_EN_JUEGO };
    }
    if (color !== this.#turno) {
      return { valida: false, motivo: MOTIVO_NO_ES_TU_TURNO };
    }
    this.#guardarAnterior();
    this.#pases++;
    this.#numeroJugada++;
    this.#ultima = null;
    this.#turno = opuesto(this.#turno);
    if (this.#pases >= 2) {
      this.#fase = FASE_RECUENTO;
    }
    return { valida: true };
  }

  /** RESUMED: no hubo acuerdo en el recuento y se sigue jugando. */
  reanudar() {
    if (this.#fase !== FASE_RECUENTO) {
      return { valida: false, motivo: MOTIVO_PARTIDA_NO_EN_JUEGO };
    }
    this.#fase = FASE_JUGANDO;
    this.#pases = 0;
    return { valida: true };
  }

  /**
   * Abandonar: se puede en cualquier momento (también fuera de turno o en el recuento) y gana el
   * rival; solo se rechaza si la partida ya había terminado.
   */
  abandonar(color) {
    if (this.#fase === FASE_TERMINADA) {
      return { valida: false, motivo: MOTIVO_PARTIDA_NO_EN_JUEGO };
    }
    if (color === COLOR_VACIA) {
      return { valida: false, motivo: MOTIVO_NO_ES_TU_TURNO };
    }
    this.terminar(opuesto(color));
    return { valida: true };
  }

  /** GAME_OVER: cierra la partida con ese ganador (VACIA = empate). */
  terminar(ganador) {
    this.#fase = FASE_TERMINADA;
    this.#ganador = ganador;
  }

  /**
   * UNDONE: vuelve a la posición de antes de la última jugada o pase.
   *
   * @returns {boolean} false si no había nada que deshacer
   */
  deshacer() {
    const antes = this.#anteriores.pop();
    if (antes === undefined) {
      return false;
    }
    this.#celdas = antes.celdas;
    this.#turno = antes.turno;
    this.#fase = antes.fase;
    this.#capturas = antes.capturas;
    this.#pases = antes.pases;
    this.#numeroJugada = antes.numeroJugada;
    this.#ultima = antes.ultima;
    for (const clave of this.#claves.splice(antes.posiciones)) {
      this.#historial.delete(clave);
    }
    return true;
  }

  /**
   * @param {number} x columna, desde 0 a la izquierda
   * @param {number} y fila, desde 0 arriba
   * @returns {string} NEGRA, BLANCA o VACIA
   */
  get(x, y) {
    return aColor(this.#celdas[y * this.#tamano + x]);
  }

  /** @returns {string} el tablero fila a fila (de arriba abajo) con X negra, O blanca y . vacía, sin separadores */
  aTexto() {
    let texto = '';
    for (const celda of this.#celdas) {
      texto += LETRAS[celda];
    }
    return texto;
  }

  #dentro(x, y) {
    return Number.isInteger(x) && Number.isInteger(y) && x >= 0 && x < this.#tamano && y >= 0 && y < this.#tamano;
  }

  /** Las casillas de al lado: 2 en las esquinas, 3 en los bordes, 4 en el centro. */
  #vecinos(indice) {
    const n = this.#tamano;
    const x = indice % n;
    const vecinos = [];
    if (x > 0) {
      vecinos.push(indice - 1);
    }
    if (x < n - 1) {
      vecinos.push(indice + 1);
    }
    if (indice >= n) {
      vecinos.push(indice - n);
    }
    if (indice < n * (n - 1)) {
      vecinos.push(indice + n);
    }
    return vecinos;
  }

  /** El grupo de la piedra de esa casilla en ese tablero: sus casillas y si le queda alguna libertad. */
  #grupo(celdas, inicio) {
    const color = celdas[inicio];
    const piedras = [inicio];
    const vistas = new Set(piedras);
    let libre = false;
    for (let i = 0; i < piedras.length; i++) {
      for (const vecino of this.#vecinos(piedras[i])) {
        if (celdas[vecino] === VACIA) {
          libre = true;
        } else if (celdas[vecino] === color && !vistas.has(vecino)) {
          vistas.add(vecino);
          piedras.push(vecino);
        }
      }
    }
    return { piedras, libre };
  }

  /**
   * Prueba una jugada sobre una copia del tablero y comprueba todas las reglas (en el mismo
   * orden que GoRules): fase, turno, dentro, ocupada, capturas, suicidio y ko.
   */
  #simular(color, x, y) {
    if (this.#fase !== FASE_JUGANDO) {
      return { motivo: MOTIVO_PARTIDA_NO_EN_JUEGO };
    }
    if (color !== this.#turno) {
      return { motivo: MOTIVO_NO_ES_TU_TURNO };
    }
    if (!this.#dentro(x, y)) {
      return { motivo: MOTIVO_FUERA_DEL_TABLERO };
    }
    const indice = y * this.#tamano + x;
    if (this.#celdas[indice] !== VACIA) {
      return { motivo: MOTIVO_CASILLA_OCUPADA };
    }

    const propia = aNumero(color);
    const celdas = this.#celdas.slice();
    celdas[indice] = propia;

    // 1. Capturar los grupos rivales de al lado que se quedan sin libertades
    const capturadas = [];
    for (const vecino of this.#vecinos(indice)) {
      if (celdas[vecino] === aNumero(opuesto(color))) {
        const grupo = this.#grupo(celdas, vecino);
        if (!grupo.libre) {
          for (const piedra of grupo.piedras) {
            celdas[piedra] = VACIA;
            capturadas.push({ x: piedra % this.#tamano, y: Math.floor(piedra / this.#tamano) });
          }
        }
      }
    }

    // 2. Suicidio: tras capturar, el grupo propio debe conservar alguna libertad
    if (!this.#grupo(celdas, indice).libre) {
      return { motivo: MOTIVO_SUICIDIO };
    }

    // 3. Ko (superko posicional): no se puede repetir ninguna posición anterior
    if (this.#historial.has(celdas.join(''))) {
      return { motivo: MOTIVO_KO };
    }
    return { motivo: null, celdas, capturadas };
  }

  #registrarPosicion() {
    const clave = this.#celdas.join('');
    this.#claves.push(clave);
    this.#historial.add(clave);
  }

  #guardarAnterior() {
    this.#anteriores.push({
      celdas: this.#celdas.slice(),
      turno: this.#turno,
      fase: this.#fase,
      capturas: [...this.#capturas],
      pases: this.#pases,
      numeroJugada: this.#numeroJugada,
      ultima: this.#ultima,
      posiciones: this.#claves.length,
    });
  }

  // Getters
  get tamano() {
    return this.#tamano;
  }

  get komi() {
    return this.#komi;
  }

  /** @returns {number} las piedras de ventaja con las que empezaron las negras (0 si no hay) */
  get handicap() {
    return this.#handicap;
  }

  /** @returns {string} a quién le toca: NEGRA o BLANCA */
  get turno() {
    return this.#turno;
  }

  /** @returns {string} JUGANDO, RECUENTO o TERMINADA */
  get fase() {
    return this.#fase;
  }

  /** @returns {number} las piedras rivales que ha capturado ese color */
  capturas(color) {
    return this.#capturas[color === COLOR_NEGRA ? 0 : 1];
  }

  get pasesConsecutivos() {
    return this.#pases;
  }

  /** @returns {number} las jugadas y pases hechos (el hándicap no cuenta) */
  get numeroJugada() {
    return this.#numeroJugada;
  }

  /** @returns {{x: number, y: number} | null} la última piedra puesta; null si no hay o si lo último fue un pase */
  get ultimaJugada() {
    return this.#ultima;
  }

  /** @returns {string | null} null mientras no termine; VACIA si hay empate */
  get ganador() {
    return this.#ganador;
  }

  /** @returns {boolean} true si hay algo que deshacer */
  get puedeDeshacer() {
    return this.#anteriores.length > 0;
  }
}
