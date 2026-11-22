// La repetición de una partida terminada, para verla de nuevo jugada a jugada en el cliente web. Es la parte con
// lógica de common/model/ReproductorPartida.java y de common/gui/RepeticionDialog.java; el dibujo está en app.js.
// Sin DOM: lo usa el navegador y, en los tests, Node.

import { COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA, MOTIVO_DESCONEXION, MOTIVO_PUNTOS } from './protocolo.js';
import { textoResultado } from './partida.js';
import { FASE_RECUENTO, Partida } from './reglas.js';
import { coordenada } from './tablero.js';

// Constantes
/** Las pausas entre jugada y jugada al reproducir, de la más lenta a la más rápida. */
export const VELOCIDADES = Object.freeze([
  { texto: 'Lenta', pausaMs: 1500 },
  { texto: 'Normal', pausaMs: 800 },
  { texto: 'Rápida', pausaMs: 300 },
]);
export const VELOCIDAD_INICIAL = 1;

// Metodos
/** @returns {string} «Negras» o «Blancas» */
function quien(color) {
  return color === COLOR_NEGRA ? 'Negras' : 'Blancas';
}

/** @returns {string} cuánto se ha tardado: «3,2 s» o «1 min 05 s» */
export function textoTiempo(ms) {
  if (ms < 60000) {
    return `${(ms / 1000).toFixed(1).replace('.', ',')} s`;
  }
  const segundos = Math.floor(ms / 1000);
  return `${Math.floor(segundos / 60)} min ${String(segundos % 60).padStart(2, '0')} s`;
}

/** @returns {string} la fecha del servidor («2026-11-02T15:48:49») como «02/11/2026 15:48» */
export function textoFecha(fecha) {
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(fecha);
  return m === null ? fecha : `${m[3]}/${m[2]}/${m[1]} ${m[4]}:${m[5]}`;
}

// Clases
/**
 * Una partida guardada con todos sus movimientos. `partidaEn(n)` da la posición tras los n primeros
 * (como `ReproductorPartida.estadoEn`): aplica las reglas de reglas.js, así que se ve exactamente lo que pasó.
 * Los movimientos guardados no incluyen el «reanudar» del recuento: si tras dos pases llega otra jugada o pase,
 * es que se reanudó, y aquí también.
 */
export class Repeticion {
  // Atributos
  #datos;
  #cursor = null;   // {n, partida}: la última posición calculada, para avanzar sin empezar de cero

  // Constructores
  /**
   * @param {ReturnType<import('./protocolo.js').leerRepeticion>} datos el REPLAY ya leído
   * @throws {Error} si algún movimiento no se puede aplicar en ese orden (datos dañados)
   */
  constructor(datos) {
    this.#datos = datos;
    this.partidaEn(datos.movimientos.length);
  }

  // Metodos
  /**
   * La partida tal como estaba tras aplicar los n primeros movimientos. Es la misma partida (no una copia)
   * mientras se pida una posición igual o posterior: quien la use no debe modificarla.
   *
   * @param {number} n de 0 (tablero sin jugadas) a `total`
   * @returns {Partida}
   * @throws {Error} si n está fuera de rango o un movimiento no es legal
   */
  partidaEn(n) {
    if (!Number.isInteger(n) || n < 0 || n > this.total) {
      throw new Error(`Movimiento fuera de rango: ${n}`);
    }
    if (this.#cursor === null || this.#cursor.n > n) {
      this.#cursor = { n: 0, partida: new Partida(this.#datos.tamano, this.#datos.komi, this.#datos.handicap) };
    }
    const cursor = this.#cursor;
    while (cursor.n < n) {
      Repeticion.#aplicar(cursor.partida, this.#datos.movimientos[cursor.n]);
      cursor.n++;
    }
    return cursor.partida;
  }

  static #aplicar(partida, m) {
    if (m.tipo !== 'ABANDONO' && partida.fase === FASE_RECUENTO) {
      partida.reanudar();   // tras dos pases se siguió jugando: hubo un «reanudar»
    }
    const resultado = m.tipo === 'JUGADA' ? partida.jugar(m.color, m.x, m.y)
      : m.tipo === 'PASE' ? partida.pasar(m.color) : partida.abandonar(m.color);
    if (!resultado.valida) {
      throw new Error(`El movimiento ${m.tipo} de ${m.color} no se puede aplicar: ${resultado.motivo}`);
    }
  }

  /**
   * @param {number} n de 1 a `total`
   * @returns {{color: string, tipo: string, x: number|null, y: number|null, capturas: number, tiempoMs: number}}
   */
  movimiento(n) {
    if (!Number.isInteger(n) || n < 1 || n > this.total) {
      throw new Error(`Movimiento fuera de rango: ${n}`);
    }
    return this.#datos.movimientos[n - 1];
  }

  /**
   * Qué pasó en el movimiento n y cuánto tardó (para la tarjeta «Movimiento»); con n = 0, cómo empieza.
   *
   * @returns {{texto: string, tiempo: string}} `tiempo` vacío si no hay movimiento
   */
  describir(n) {
    if (n === 0) {
      const h = this.#datos.handicap;
      return { texto: h === 0 ? 'Tablero vacío. Empiezan las negras.' : `${h} piedras de ventaja. Empiezan las blancas.`,
        tiempo: '' };
    }
    const m = this.movimiento(n);
    let texto;
    if (m.tipo === 'JUGADA') {
      texto = `${quien(m.color)} en ${coordenada(this.#datos.tamano, m.x, m.y)}`
        + (m.capturas > 0 ? ` · captura ${m.capturas}` : '');
    } else if (m.tipo === 'PASE') {
      texto = `${quien(m.color)} pasan`;
    } else {
      texto = `${quien(m.color)} ${this.#datos.motivo === MOTIVO_DESCONEXION ? 'se desconectan' : 'abandonan'}`;
    }
    return { texto, tiempo: `Pensó ${textoTiempo(m.tiempoMs)}` };
  }

  /** @returns {string} cómo acabó: «Ganan las negras por 3,5 puntos», «Empate a 40 puntos»... */
  textoFinal() {
    const f = this.#datos;
    if (f.puntosNegras === null && (f.motivo === MOTIVO_PUNTOS || f.ganador === COLOR_VACIA)) {
      return f.ganador === COLOR_VACIA ? 'Empate' : `Ganan las ${f.ganador === COLOR_NEGRA ? 'negras' : 'blancas'}`;
    }
    return textoResultado(f);
  }

  // Getters
  get id() {
    return this.#datos.id;
  }

  get fecha() {
    return this.#datos.fecha;
  }

  get tamano() {
    return this.#datos.tamano;
  }

  get komi() {
    return this.#datos.komi;
  }

  get handicap() {
    return this.#datos.handicap;
  }

  get negras() {
    return this.#datos.negras;
  }

  get blancas() {
    return this.#datos.blancas;
  }

  /** @returns {string} cómo se llama quien jugó con ese color («—» si ya no está registrado) */
  nombreDe(color) {
    return (color === COLOR_BLANCA ? this.#datos.blancas : this.#datos.negras) || '—';
  }

  /** @returns {{ganador: string, motivo: string, puntosNegras: number|null, puntosBlancas: number|null}} */
  get final() {
    const { ganador, motivo, puntosNegras, puntosBlancas } = this.#datos;
    return { ganador, motivo, puntosNegras, puntosBlancas };
  }

  /** @returns {number} cuántos movimientos tiene la partida */
  get total() {
    return this.#datos.movimientos.length;
  }
}
