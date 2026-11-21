// Una partida en red vista desde el cliente web: la parte con lógica de client/gui/PartidaRedFrame.java
// (el tablero de la partida, el reloj, el recuento, deshacer, la revancha y el chat). El dibujo está en
// app.js y tablero.js. Quien decide es el servidor: aquí solo se lleva la cuenta de lo que va diciendo.
// Sin DOM: lo usa el navegador y, en los tests, Node.

import {
  COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA, MOTIVO_ABANDONO, MOTIVO_PUNTOS, MOTIVO_TIEMPO, formatearDecimal, leerFinal,
  leerMuertas, leerReloj, opuesto,
} from './protocolo.js';
import {
  FASE_JUGANDO, FASE_RECUENTO, FASE_TERMINADA, MOTIVO_CASILLA_OCUPADA, MOTIVO_FUERA_DEL_TABLERO, MOTIVO_KO,
  MOTIVO_NO_ES_TU_TURNO, MOTIVO_PARTIDA_NO_EN_JUEGO, MOTIVO_SUICIDIO, Partida,
} from './reglas.js';
import { clave, puntuacion, territorio } from './recuento.js';
import { Reloj, controlTiempo, textoReloj, tieneLimite } from './reloj.js';

// Constantes
/** Cuántos mensajes del chat de la partida se guardan (los más viejos se van). */
export const MAXIMO_MENSAJES = 200;
/** Con menos de esto en el reloj, se pinta en rojo (como en el escritorio). */
export const ALARMA_RELOJ_MS = 30000;

/** Qué hace el botón de deshacer. */
export const DESHACER = Object.freeze({ PEDIR: 'pedir', PEDIDO: 'pedido', CONCEDER: 'conceder' });
/** Qué hace el botón de la revancha. */
export const REVANCHA = Object.freeze({ PEDIR: 'pedir', PEDIDA: 'pedida', ACEPTAR: 'aceptar' });

const TEXTOS_INVALIDA = Object.freeze({
  [MOTIVO_CASILLA_OCUPADA]: 'Esa intersección ya está ocupada.',
  [MOTIVO_SUICIDIO]: 'Jugada prohibida: tu grupo se quedaría sin libertades (suicidio).',
  [MOTIVO_KO]: 'Jugada prohibida por ko: repetiría una posición anterior.',
  [MOTIVO_NO_ES_TU_TURNO]: 'No es tu turno.',
  [MOTIVO_FUERA_DEL_TABLERO]: 'Esa posición está fuera del tablero.',
  [MOTIVO_PARTIDA_NO_EN_JUEGO]: 'La partida no está en juego.',
});

// Metodos
/** @returns {string} lo que se le dice al jugador cuando una jugada no vale (INVALID) */
export function textoInvalida(motivo) {
  return TEXTOS_INVALIDA[motivo] ?? 'Esa jugada no vale.';
}

/** @returns {string} «negras» o «blancas» */
export function nombreColor(color) {
  return color === COLOR_NEGRA ? 'negras' : 'blancas';
}

/** @returns {string} un decimal como se escribe en español: «6,5», «7» */
export function textoDecimal(valor) {
  const texto = formatearDecimal(valor).replace('.', ',');
  return texto.endsWith(',0') ? texto.slice(0, -2) : texto;
}

/**
 * @param {{ganador: string, motivo: string, puntosNegras: number, puntosBlancas: number}} final el GAME_OVER leído
 * @returns {string} «Ganan las negras por 3,5 puntos», «Ganan las blancas por abandono», «Empate a 40 puntos»...
 */
export function textoResultado(final) {
  if (final.ganador === COLOR_VACIA) {
    return `Empate a ${textoDecimal(final.puntosNegras)} puntos`;
  }
  const quien = `Ganan las ${nombreColor(final.ganador)}`;
  if (final.motivo === MOTIVO_PUNTOS) {
    const diferencia = Math.abs(final.puntosNegras - final.puntosBlancas);
    return `${quien} por ${textoDecimal(diferencia)} ${diferencia === 1 ? 'punto' : 'puntos'}`;
  }
  if (final.motivo === MOTIVO_ABANDONO) {
    return `${quien} por abandono`;
  }
  return final.motivo === MOTIVO_TIEMPO ? `${quien} por tiempo` : `${quien} por desconexión`;
}

function horaPorDefecto() {
  return new Date().toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit' });
}

// Clases
/**
 * Lo que sabe el cliente de una partida: se crea con el START y `aplicar(mensaje)` le va metiendo lo que
 * llega después (las jugadas que ya se habían hecho, si se llega a mirar o tras reconectar, llegan también así).
 */
export class PartidaEnRed {
  // Atributos
  #inicio;
  #hora;
  #ahoraMs;
  #partida;
  #reloj;
  #muertas = [];
  #acepta = { [COLOR_NEGRA]: false, [COLOR_BLANCA]: false };
  #deshacerPedido = false;      // hemos pedido deshacer y esperamos la respuesta
  #rivalPideDeshacer = false;
  #revanchaPedida = false;
  #rivalPideRevancha = false;
  #final = null;
  #mensajes = [];
  #aviso = '';                  // lo último que ha pasado (una jugada que no vale, una captura...)
  #ausentes = new Map();        // color → hora (ahoraMs) a la que pierde si no vuelve

  // Constructores
  /**
   * @param {object} inicio el START leído (leerInicio de protocolo.js)
   * @param {function(): string} [hora] la hora a la que se apunta cada mensaje del chat («hh:mm»)
   * @param {function(): number} [ahoraMs] la hora en ms para los relojes (solo importa cuánto avanza)
   */
  constructor(inicio, hora = horaPorDefecto, ahoraMs = () => performance.now()) {
    this.#inicio = inicio;
    this.#hora = hora;
    this.#ahoraMs = ahoraMs;
    this.#partida = new Partida(inicio.tamano, inicio.komi, inicio.handicap);
    this.#reloj = new Reloj(controlTiempo(inicio.principalS, inicio.byoyomiS, inicio.periodos), ahoraMs);
  }

  // Metodos
  /**
   * Aplica un mensaje del servidor.
   *
   * @param {import('./protocolo.js').Mensaje} m
   * @returns {string[]} lo que ha cambiado: 'partida' (tablero, turno, botones...), 'reloj' o 'mensajes';
   *   vacío si el mensaje no era de la partida
   */
  aplicar(m) {
    switch (m.comando) {
      case 'MOVED':
        this.#jugada(m.getCampo(0), m.getEntero(1), m.getEntero(2));
        return ['partida'];
      case 'PASSED':
        this.#pase(m.getCampo(0));
        return ['partida', 'mensajes'];
      case 'SCORING':
        this.#ponerMuertas([]);
        this.#apuntar('aviso', '', 'Dos pases seguidos: empieza el recuento.');
        return ['partida', 'mensajes'];
      case 'DEAD':
        this.#ponerMuertas(leerMuertas(m));
        return ['partida'];
      case 'ACCEPTED':
        this.#acepta[m.getCampo(0)] = true;
        this.#apuntar('aviso', '', `${this.#quien(m.getCampo(0))} acepta el recuento.`);
        return ['partida', 'mensajes'];
      case 'RESUMED':
        this.#partida.reanudar();
        this.#ponerMuertas([]);
        this.#aviso = 'Se reanuda la partida.';
        this.#apuntar('aviso', '', 'No hay acuerdo en el recuento: se reanuda la partida.');
        return ['partida', 'mensajes'];
      case 'INVALID':
        this.#aviso = textoInvalida(m.getCampo(0));
        return ['partida'];
      case 'CLOCK': {
        const r = leerReloj(m);
        this.#reloj.sincronizar(r.enMarcha, r.negras, r.blancas);
        return ['reloj'];
      }
      case 'UNDO':
        if (this.esJugador && m.getCampo(0) !== this.miColor) {
          this.#rivalPideDeshacer = true;
          this.#apuntar('aviso', '', `${this.#quien(m.getCampo(0))} pide deshacer su última jugada.`);
        }
        return ['partida', 'mensajes'];
      case 'UNDO_DECLINE':
        this.#deshacerPedido = false;
        this.#apuntar('aviso', '', 'Tu rival no ha permitido deshacer.');
        return ['partida', 'mensajes'];
      case 'UNDONE':
        this.#deshacer(m.getCampo(0));
        return ['partida', 'mensajes'];
      case 'REMATCH':
        this.#rivalPideRevancha = true;
        this.#apuntar('aviso', '', `${m.getCampo(0)} quiere la revancha.`);
        return ['partida', 'mensajes'];
      case 'AWAY':
        this.#ausentes.set(m.getCampo(0), this.#ahoraMs() + m.getEntero(1) * 1000);
        this.#apuntar('aviso', '', `${this.#quien(m.getCampo(0))} ha perdido la conexión. Tiene `
          + `${m.getEntero(1)} s para volver; si no, pierde la partida.`);
        return ['partida', 'mensajes'];
      case 'BACK':
        this.#ausentes.delete(m.getCampo(0));
        this.#apuntar('aviso', '', `${this.#quien(m.getCampo(0))} ha vuelto a la partida.`);
        return ['partida', 'mensajes'];
      case 'GAME_OVER':
        this.#terminar(leerFinal(m));
        return ['partida', 'reloj', 'mensajes'];
      case 'CHAT':
        this.#apuntar('chat', m.getCampo(0), m.getResto(1));
        return ['mensajes'];
      case 'INFO':
        this.#apuntar('aviso', '', m.getResto(0));
        return ['mensajes'];
      case 'ERROR':
        // Si era la petición de deshacer o de revancha la que no se ha podido, se puede volver a pedir
        this.#deshacerPedido = false;
        this.#revanchaPedida = false;
        this.#aviso = `No se ha podido: ${m.getResto(0)}`;
        this.#apuntar('aviso', '', this.#aviso);
        return ['partida', 'mensajes'];
      default:
        return [];
    }
  }

  #jugada(color, x, y) {
    const resultado = this.#partida.jugar(color, x, y);
    this.#sinPeticionesDeDeshacer();   // jugar también responde a una petición pendiente
    if (!resultado.valida) {
      // No debería pasar (el servidor ya la ha validado); si pasa, al reconectar se pone al día
      this.#aviso = `Jugada recibida que no vale aquí (${textoInvalida(resultado.motivo)})`;
    } else if (resultado.capturadas.length > 0) {
      const n = resultado.capturadas.length;
      this.#aviso = `${this.#quien(color)} captura ${n} ${n === 1 ? 'piedra' : 'piedras'}.`;
    } else {
      this.#aviso = '';
    }
  }

  #pase(color) {
    this.#partida.pasar(color);
    this.#sinPeticionesDeDeshacer();
    this.#aviso = `${this.#quien(color)} pasa.`;
    this.#apuntar('aviso', '', this.#aviso);
  }

  #deshacer(color) {
    this.#partida.deshacer();
    this.#sinPeticionesDeDeshacer();
    if (this.#partida.fase === FASE_JUGANDO) {
      this.#ponerMuertas([]);   // si se deshace el segundo pase, se sale del recuento
    }
    this.#aviso = 'Jugada deshecha.';
    this.#apuntar('aviso', '', `Se ha deshecho la última jugada de ${this.#quien(color)}.`);
  }

  #terminar(final) {
    this.#final = final;
    this.#partida.terminar(final.ganador);
    this.#reloj.parar();
    this.#ausentes.clear();
    this.#sinPeticionesDeDeshacer();
    if (final.motivo !== MOTIVO_PUNTOS) {
      this.#muertas = [];   // si se abandona en el recuento, no se deja a medias
    }
    this.#aviso = '';
    this.#apuntar('aviso', '', `Partida terminada: ${textoResultado(final).toLowerCase()}.`);
  }

  #ponerMuertas(muertas) {
    this.#muertas = muertas;
    this.#acepta = { [COLOR_NEGRA]: false, [COLOR_BLANCA]: false };   // cualquier cambio anula las aceptaciones
  }

  #sinPeticionesDeDeshacer() {
    this.#deshacerPedido = false;
    this.#rivalPideDeshacer = false;
  }

  #apuntar(tipo, autor, texto) {
    this.#mensajes.push({ tipo, autor, texto, hora: this.#hora() });
    if (this.#mensajes.length > MAXIMO_MENSAJES) {
      this.#mensajes.shift();
    }
  }

  /** El nombre del jugador de ese color con su color: «ana (negras)». */
  #quien(color) {
    return `${this.nombreDe(color)} (${nombreColor(color)})`;
  }

  /**
   * Qué significa tocar esa casilla ahora.
   *
   * @returns {{comando: string, campos: number[]} | {motivo: string} | null} el mensaje que hay que enviar
   *   (MOVE o MARK); o por qué no se puede jugar ahí (sin enviar nada); o null si tocar no hace nada
   *   (espectador, partida terminada, casilla vacía en el recuento)
   */
  queHacerEn(x, y) {
    if (!this.esJugador) {
      return null;
    }
    const fase = this.#partida.fase;
    if (fase === FASE_JUGANDO) {
      const motivo = this.#partida.porQueNoVale(this.miColor, x, y);
      return motivo === null ? { comando: 'MOVE', campos: [x, y] } : { motivo: textoInvalida(motivo) };
    }
    if (fase === FASE_RECUENTO && this.#partida.get(x, y) !== COLOR_VACIA) {
      return { comando: 'MARK', campos: [x, y] };
    }
    return null;
  }

  /** @returns {boolean} true si se puede enseñar ahí la piedra que se pondría (es mi turno y la jugada vale) */
  sePuedeJugarEn(x, y) {
    return this.miTurno && this.#partida.esLegal(this.miColor, x, y);
  }

  /** Se ha enviado UNDO: si el rival lo había pedido, se le ha concedido; si no, lo hemos pedido nosotros. */
  anotarDeshacer() {
    if (this.#rivalPideDeshacer) {
      this.#rivalPideDeshacer = false;
    } else {
      this.#deshacerPedido = true;
    }
  }

  /** Se ha enviado UNDO_DECLINE: no se le deja deshacer al rival. */
  anotarRechazoDeshacer() {
    this.#rivalPideDeshacer = false;
  }

  /** Se ha enviado REMATCH. */
  anotarRevancha() {
    this.#revanchaPedida = true;
  }

  /** Apunta un aviso en el chat de la partida (lo que pasa en el propio cliente: reconexión, etc.). */
  avisar(texto) {
    this.#apuntar('aviso', '', texto);
  }

  /** Cambia la línea de aviso (por ejemplo, por qué no vale una jugada antes de enviarla). */
  setAviso(texto) {
    this.#aviso = texto;
  }

  /**
   * @returns {{deshacer: string|null, pasar: boolean, rendirse: boolean, aceptar: boolean, reanudar: boolean,
   *   revancha: string|null}} qué botones se enseñan: `deshacer` es DESHACER.* o null (no se puede) y
   *   `revancha`, REVANCHA.* o null (la partida no ha terminado o se está mirando)
   */
  acciones() {
    const fase = this.#partida.fase;
    const jugador = this.esJugador;
    let deshacer = null;
    if (jugador && fase === FASE_JUGANDO) {
      if (this.#rivalPideDeshacer) {
        deshacer = DESHACER.CONCEDER;
      } else if (this.#partida.puedeDeshacer && this.#partida.turno !== this.miColor) {
        // Se puede pedir justo después de jugar (mientras le toca al rival)
        deshacer = this.#deshacerPedido ? DESHACER.PEDIDO : DESHACER.PEDIR;
      }
    }
    let revancha = null;
    if (jugador && fase === FASE_TERMINADA) {
      if (this.#revanchaPedida) {
        revancha = REVANCHA.PEDIDA;
      } else {
        revancha = this.#rivalPideRevancha ? REVANCHA.ACEPTAR : REVANCHA.PEDIR;
      }
    }
    return {
      deshacer,
      pasar: this.miTurno,
      rendirse: jugador && fase !== FASE_TERMINADA,
      aceptar: jugador && fase === FASE_RECUENTO && !this.#acepta[this.miColor],
      reanudar: jugador && fase === FASE_RECUENTO,
      revancha,
    };
  }

  /** @returns {string} la frase principal: de quién es el turno, qué hay que hacer o cómo ha acabado */
  textoEstado() {
    const fase = this.#partida.fase;
    if (fase === FASE_TERMINADA) {
      const resultado = this.#final === null ? 'Partida terminada' : textoResultado(this.#final);
      if (!this.esJugador || this.#final === null) {
        return `${resultado}.`;
      }
      if (this.#final.ganador === COLOR_VACIA) {
        return `${resultado}.`;
      }
      return `${this.#final.ganador === this.miColor ? '¡Has ganado!' : 'Has perdido.'} ${resultado}.`;
    }
    if (fase === FASE_RECUENTO) {
      if (!this.esJugador) {
        return 'Recuento: los jugadores marcan los grupos muertos.';
      }
      return this.#acepta[this.miColor]
        ? 'Recuento: has aceptado; falta tu rival.'
        : 'Recuento: toca los grupos muertos y pulsa «Aceptar».';
    }
    const turno = this.#partida.turno;
    if (this.miTurno) {
      return `Te toca (${nombreColor(turno)}).`;
    }
    return `Le toca a ${this.nombreDe(turno)} (${nombreColor(turno)}).`;
  }

  /**
   * @returns {{nombre: string, esYo: boolean, capturas: number, tieneElTurno: boolean, acepta: boolean,
   *   ausenteS: number|null}} lo que se enseña de un jugador; `ausenteS` son los segundos que le quedan
   *   para volver si se le ha cortado la conexión
   */
  jugador(color) {
    const fase = this.#partida.fase;
    const hasta = this.#ausentes.get(color);
    return {
      nombre: this.nombreDe(color),
      esYo: color === this.miColor,
      capturas: this.#partida.capturas(color),
      tieneElTurno: fase === FASE_JUGANDO && this.#partida.turno === color,
      acepta: fase === FASE_RECUENTO && this.#acepta[color],
      ausenteS: hasta === undefined ? null : Math.max(0, Math.ceil((hasta - this.#ahoraMs()) / 1000)),
    };
  }

  /**
   * @returns {{texto: string, detalle: string, corre: boolean, alarma: boolean} | null} lo que marca el reloj
   *   de un jugador (null si la partida no tiene límite de tiempo)
   */
  relojDe(color) {
    const reloj = this.#reloj;
    if (!tieneLimite(reloj.control)) {
      return null;
    }
    const restante = reloj.restanteMs(color);
    const byoyomi = reloj.estaEnByoyomi(color);
    const caido = reloj.haCaido(color);
    const periodos = reloj.periodos(color);
    let detalle = '';
    if (caido) {
      detalle = 'Sin tiempo';
    } else if (byoyomi) {
      detalle = periodos === 1 ? 'Último periodo' : `Byo-yomi · quedan ${periodos}`;
    } else if (periodos > 0) {
      detalle = `+ ${periodos} × ${reloj.control.byoyomiS} s`;
    }
    return {
      texto: textoReloj(restante),
      detalle,
      corre: reloj.enMarcha === color,
      alarma: caido || byoyomi || restante <= ALARMA_RELOJ_MS,
    };
  }

  /**
   * @returns {{muertas: Set<string>, territorio: {x: number, y: number, dueno: string}[],
   *   puntos: {negras: number, blancas: number}} | null} lo que se enseña del recuento: en el recuento, con
   *   la puntuación provisional; al terminar por puntos, con la del servidor; si no, null
   */
  recuento() {
    const fase = this.#partida.fase;
    const porPuntos = fase === FASE_TERMINADA && this.#final?.motivo === MOTIVO_PUNTOS;
    if (fase !== FASE_RECUENTO && !porPuntos) {
      return null;
    }
    return {
      muertas: new Set(this.#muertas.map(({ x, y }) => clave(x, y))),
      territorio: territorio(this.#partida, this.#muertas),
      puntos: porPuntos
        ? { negras: this.#final.puntosNegras, blancas: this.#final.puntosBlancas }
        : puntuacion(this.#partida, this.#muertas, this.#partida.komi),
    };
  }

  /** @returns {string} el nombre del jugador de ese color */
  nombreDe(color) {
    return color === COLOR_NEGRA ? this.#inicio.negras : this.#inicio.blancas;
  }

  // Getters
  /** @returns {object} el START con el que empezó (id, tamano, komi, negras, blancas, papel...) */
  get inicio() {
    return this.#inicio;
  }

  /** @returns {Partida} el tablero y las reglas (solo para leer: los cambios llegan por `aplicar`) */
  get partida() {
    return this.#partida;
  }

  /** @returns {string|null} el color con el que juego, o null si estoy mirando */
  get miColor() {
    const papel = this.#inicio.papel;
    return papel === COLOR_NEGRA || papel === COLOR_BLANCA ? papel : null;
  }

  get esJugador() {
    return this.miColor !== null;
  }

  /** @returns {boolean} true si juego yo y me toca poner piedra */
  get miTurno() {
    return this.esJugador && this.#partida.fase === FASE_JUGANDO && this.#partida.turno === this.miColor;
  }

  /** @returns {string|null} el color del rival, o null si estoy mirando */
  get colorRival() {
    return this.esJugador ? opuesto(this.miColor) : null;
  }

  get terminada() {
    return this.#partida.fase === FASE_TERMINADA;
  }

  get tieneReloj() {
    return tieneLimite(this.#reloj.control);
  }

  /** @returns {object|null} el GAME_OVER leído, o null si no ha terminado */
  get final() {
    return this.#final;
  }

  /** @returns {string} lo último que ha pasado, para enseñarlo debajo del estado ('' si nada) */
  get aviso() {
    return this.#aviso;
  }

  get mensajes() {
    return this.#mensajes;
  }

  /** @returns {boolean} true si hay alguien con la conexión cortada (para repintar su cuenta atrás) */
  get hayAusentes() {
    return this.#ausentes.size > 0;
  }
}
