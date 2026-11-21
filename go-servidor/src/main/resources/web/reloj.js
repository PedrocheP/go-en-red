// El reloj de una partida: copia en JavaScript de common/model/Reloj.java y ControlTiempo.java.
// Solo corre el tiempo de uno (el del turno) o de nadie. No tiene temporizadores: cada vez que se
// le pregunta mira la hora y calcula; la hora sale de una función que se le pasa (en el navegador,
// performance.now; en los tests, una falsa que se adelanta a mano). El navegador lo repinta varias
// veces por segundo y lo pone en hora con cada CLOCK del servidor (sincronizar), que es quien decide.

import { COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA, opuesto } from './protocolo.js';

// Metodos
/**
 * El tiempo con el que se juega: tiempo principal y byo-yomi (periodos de unos segundos cuando
 * el principal se acaba). Todo a 0 = sin límite.
 *
 * @param {number} principalS segundos de tiempo principal de cada jugador
 * @param {number} byoyomiS segundos de cada periodo de byo-yomi
 * @param {number} periodos número de periodos de byo-yomi
 * @returns {{principalS: number, byoyomiS: number, periodos: number}} (congelado)
 * @throws {Error} si algo es negativo o hay segundos de byo-yomi sin periodos (o al revés)
 */
export function controlTiempo(principalS, byoyomiS, periodos) {
  if (![principalS, byoyomiS, periodos].every((valor) => Number.isInteger(valor) && valor >= 0)) {
    throw new Error('Los tiempos tienen que ser enteros no negativos.');
  }
  if ((byoyomiS === 0) !== (periodos === 0)) {
    throw new Error('El byo-yomi necesita segundos y número de periodos.');
  }
  return Object.freeze({ principalS, byoyomiS, periodos });
}

export const SIN_LIMITE = controlTiempo(0, 0, 0);

/** @returns {boolean} true si la partida tiene límite de tiempo */
export function tieneLimite(control) {
  return control.principalS > 0 || control.periodos > 0;
}

/** @returns {string} "10 min + 3x30 s", "5 min", "5x20 s" o "Sin límite" */
export function textoControl(control) {
  if (!tieneLimite(control)) {
    return 'Sin límite';
  }
  const principal = control.principalS % 60 === 0 ? `${control.principalS / 60} min` : `${control.principalS} s`;
  const byoyomi = `${control.periodos}x${control.byoyomiS} s`;
  if (control.periodos === 0) {
    return principal;
  }
  return control.principalS === 0 ? byoyomi : `${principal} + ${byoyomi}`;
}

/**
 * Lo que marca un reloj. Los segundos se redondean hacia arriba, para que no marque 0:00
 * mientras quede algo de tiempo.
 *
 * @param {number} ms lo que queda, en milisegundos
 * @returns {string} "9:05", o "1:02:30" si queda una hora o más
 */
export function textoReloj(ms) {
  const segundos = Math.floor((Math.max(0, ms) + 999) / 1000);
  const dos = (n) => String(n).padStart(2, '0');
  if (segundos >= 3600) {
    return `${Math.floor(segundos / 3600)}:${dos(Math.floor(segundos / 60) % 60)}:${dos(segundos % 60)}`;
  }
  return `${Math.floor(segundos / 60)}:${dos(segundos % 60)}`;
}

function indice(color) {
  if (color === COLOR_NEGRA) {
    return 0;
  }
  if (color === COLOR_BLANCA) {
    return 1;
  }
  throw new Error('El reloj es de negras o de blancas.');
}

// Clases
export class Reloj {
  #control;
  #ahoraMs;
  #principalMs;               // tiempo principal que le quedaba a cada uno al empezar su turno: [negras, blancas]
  #periodos;                  // periodos de byo-yomi que le quedaban a cada uno al empezar su turno
  #caido = [false, false];
  #enMarcha = COLOR_VACIA;    // de quién corre el tiempo; VACIA = parado
  #inicioTurnoMs = 0;

  /**
   * Crea un reloj parado, con todo el tiempo para los dos.
   *
   * @param {{principalS: number, byoyomiS: number, periodos: number}} control ver controlTiempo
   * @param {() => number} [ahoraMs] de dónde sale la hora en milisegundos; solo importa cuánto avanza
   */
  constructor(control, ahoraMs = () => performance.now()) {
    this.#control = control;
    this.#ahoraMs = ahoraMs;
    this.#principalMs = [control.principalS * 1000, control.principalS * 1000];
    this.#periodos = [control.periodos, control.periodos];
  }

  // Metodos
  /** Pone en marcha el tiempo de un jugador; si corría el del otro, se le para antes. */
  arrancar(color) {
    indice(color);   // comprueba el color
    this.parar();
    this.#enMarcha = color;
    this.#inicioTurnoMs = this.#ahoraMs();
  }

  /**
   * El del turno ha jugado: se le descuenta lo gastado y corre el tiempo del rival. Si estaba en
   * byo-yomi y ha jugado dentro del periodo, lo conserva entero.
   *
   * @returns {boolean} true si ha jugado a tiempo; false si ya se le había acabado (el reloj se para)
   * @throws {Error} si el reloj está parado
   */
  pulsar() {
    if (this.#enMarcha === COLOR_VACIA) {
      throw new Error('El reloj está parado.');
    }
    const quien = this.#enMarcha;
    this.parar();
    if (this.#caido[indice(quien)]) {
      return false;
    }
    this.arrancar(opuesto(quien));
    return true;
  }

  /** Para el reloj, descontando lo gastado a quien tenía el turno. Si ya estaba parado, no hace nada. */
  parar() {
    if (this.#enMarcha === COLOR_VACIA) {
      return;
    }
    const i = indice(this.#enMarcha);
    const estado = this.#estadoAhora(this.#enMarcha);
    this.#principalMs[i] = estado.principal;
    this.#periodos[i] = estado.periodos;
    this.#caido[i] = estado.caido;
    this.#enMarcha = COLOR_VACIA;
  }

  /**
   * Pone el reloj como dice el del servidor (CLOCK); a partir de ahí cuenta solo hasta el siguiente aviso.
   *
   * @param {string} enMarcha de quién corre el tiempo (VACIA = parado)
   * @param {number[]} negras [tiempo principal, periodos, lo que marca el reloj], en ms, de las negras
   * @param {number[]} blancas lo mismo de las blancas
   */
  sincronizar(enMarcha, negras, blancas) {
    const ahora = this.#ahoraMs();
    const byoyomiMs = this.#control.byoyomiS * 1000;
    const datos = [negras, blancas];
    this.#enMarcha = enMarcha;
    this.#inicioTurnoMs = ahora;
    for (let i = 0; i < 2; i++) {
      this.#principalMs[i] = Math.max(0, datos[i][0]);
      this.#periodos[i] = Math.max(0, datos[i][1]);
      this.#caido[i] = tieneLimite(this.#control) && this.#principalMs[i] === 0
        && (this.#periodos[i] === 0 || datos[i][2] <= 0);
      const esSuTurno = enMarcha !== COLOR_VACIA && indice(enMarcha) === i;
      if (esSuTurno && this.#principalMs[i] === 0 && this.#periodos[i] > 0 && !this.#caido[i]) {
        // Lleva gastada parte del periodo: es como si su turno hubiera empezado un poco antes
        this.#inicioTurnoMs = ahora - Math.max(0, byoyomiMs - datos[i][2]);
      }
    }
  }

  /** Cómo está ahora mismo el tiempo de un jugador, contando lo que lleva gastado si es su turno. */
  #estadoAhora(color) {
    const i = indice(color);
    const byoyomiMs = this.#control.byoyomiS * 1000;
    if (this.#caido[i]) {
      return { principal: 0, periodos: 0, periodoMs: 0, caido: true };
    }
    if (!tieneLimite(this.#control)) {
      return { principal: 0, periodos: 0, periodoMs: 0, caido: false };
    }
    let gastado = color === this.#enMarcha ? Math.max(0, this.#ahoraMs() - this.#inicioTurnoMs) : 0;
    if (gastado < this.#principalMs[i]) {
      return { principal: this.#principalMs[i] - gastado, periodos: this.#periodos[i], periodoMs: byoyomiMs,
        caido: false };
    }
    gastado -= this.#principalMs[i];   // lo gastado ya dentro del byo-yomi
    if (this.#periodos[i] === 0) {
      return { principal: 0, periodos: 0, periodoMs: 0, caido: true };
    }
    const perdidos = Math.floor(gastado / byoyomiMs);
    if (perdidos >= this.#periodos[i]) {
      return { principal: 0, periodos: 0, periodoMs: 0, caido: true };
    }
    return { principal: 0, periodos: this.#periodos[i] - perdidos, periodoMs: byoyomiMs - gastado % byoyomiMs,
      caido: false };
  }

  /**
   * @returns {number} los ms que faltan para que pierda por tiempo quien tiene el turno si no
   *   juega (0 si ya ha perdido); -1 si el reloj está parado o la partida no tiene límite
   */
  msHastaCaer() {
    if (this.#enMarcha === COLOR_VACIA || !tieneLimite(this.#control)) {
      return -1;
    }
    const estado = this.#estadoAhora(this.#enMarcha);
    if (estado.caido) {
      return 0;
    }
    if (estado.principal > 0) {
      return estado.principal + estado.periodos * this.#control.byoyomiS * 1000;
    }
    return estado.periodoMs + (estado.periodos - 1) * this.#control.byoyomiS * 1000;
  }

  /** @returns {boolean} true si se le ha acabado el tiempo (contando lo que lleva gastado en este turno) */
  haCaido(color) {
    return this.#estadoAhora(color).caido;
  }

  /** @returns {boolean} true si ya ha gastado el tiempo principal y juega con los periodos de byo-yomi */
  estaEnByoyomi(color) {
    const estado = this.#estadoAhora(color);
    return tieneLimite(this.#control) && estado.principal === 0 && !estado.caido;
  }

  // Getters
  /**
   * @returns {number} los ms que marca su reloj: lo que queda del tiempo principal o, en
   *   byo-yomi, lo que queda del periodo actual (0 si ha caído o no hay límite)
   */
  restanteMs(color) {
    const estado = this.#estadoAhora(color);
    return estado.principal > 0 ? estado.principal : estado.periodoMs;
  }

  /** @returns {number} los ms de tiempo principal que le quedan */
  principalMs(color) {
    return this.#estadoAhora(color).principal;
  }

  /** @returns {number} los periodos de byo-yomi que le quedan (contando el que esté gastando) */
  periodos(color) {
    return this.#estadoAhora(color).periodos;
  }

  /** @returns {string} de quién corre el tiempo ahora, o VACIA si el reloj está parado */
  get enMarcha() {
    return this.#enMarcha;
  }

  get control() {
    return this.#control;
  }
}
