// La sala del cliente web: lo que se sabe de los jugadores, las partidas, el chat y los retos, y las opciones
// para crear una partida. Es la parte con lógica de client/gui/SalaFrame.java; el dibujo está en app.js.
// Sin DOM: lo usa el navegador y, en los tests, Node.

import {
  COLOR_AZAR, COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA, ESTADO_JUGANDO, ESTADO_MIRANDO, ESTADO_SALA, KOMI_PARTIDA_RAPIDA,
  PARTIDA_ESPERANDO, PARTIDA_RECUENTO, formatearDecimal, leerEstadisticas, leerInicio, leerJugadores,
  leerHistorial, leerPartidas, leerRanking, leerRepeticion, leerReto,
} from './protocolo.js';
import { Repeticion, textoFecha } from './repeticion.js';
import { controlTiempo, textoControl, tieneLimite } from './reloj.js';

// Constantes
export const TAMANOS = Object.freeze([9, 13, 19]);
/** Lo que se envía en CREATE según «Mi color»: al azar, negras o blancas. */
export const COLORES = Object.freeze([
  { valor: COLOR_AZAR, texto: 'Al azar' },
  { valor: COLOR_NEGRA, texto: 'Negras' },
  { valor: COLOR_BLANCA, texto: 'Blancas' },
]);
/** Los tiempos que se pueden elegir (los mismos que en el escritorio). */
export const TIEMPOS = Object.freeze([
  { texto: 'Sin límite', control: controlTiempo(0, 0, 0) },
  { texto: 'Relámpago', control: controlTiempo(60, 10, 3) },
  { texto: 'Rápida', control: controlTiempo(300, 20, 3) },
  { texto: 'Normal', control: controlTiempo(600, 30, 3) },
  { texto: 'Larga', control: controlTiempo(1800, 30, 5) },
].map((tiempo) => Object.freeze({
  ...tiempo,
  descripcion: tieneLimite(tiempo.control) ? `${tiempo.texto} (${textoControl(tiempo.control)})` : tiempo.texto,
})));
/** Las piedras de ventaja de las negras que se pueden elegir: ninguna o de 2 a 9. */
export const VENTAJAS = Object.freeze([0, 2, 3, 4, 5, 6, 7, 8, 9]);
export const KOMI_POR_DEFECTO = KOMI_PARTIDA_RAPIDA;
/** Con hándicap el komi habitual es medio punto: solo sirve para que no haya empates. */
export const KOMI_CON_VENTAJA = 0.5;
export const KOMI_MAXIMO = 50;
/** Los bots residentes del servidor, de más fácil a más difícil (los nombres llevan un punto medio: nadie puede llamarse así). */
export const BOTS = Object.freeze([
  { nombre: 'IA·Fácil', nivel: 'Fácil', detalle: 'Juega rápido y con reglas sencillas' },
  { nombre: 'IA·Normal', nivel: 'Normal', detalle: 'Piensa 1 segundo por jugada' },
  { nombre: 'IA·Difícil', nivel: 'Difícil', detalle: 'Piensa 3 segundos por jugada' },
  { nombre: 'IA·Experta', nivel: 'Experta', detalle: 'Red neuronal propia; solo 9x9 (en otros tableros juega como Difícil)' },
]);
/** Cuántos mensajes del chat se guardan (los más viejos se van). */
export const MAXIMO_MENSAJES = 200;

const DECIMAL = /^\d+([.,]\d+)?$/;

// Metodos
/** @returns {boolean} true si el nombre es el de un bot residente */
export function esBot(nombre) {
  return nombre.includes('·');
}

/** @returns {number} el komi que se propone según la ventaja (0 = ninguna) */
export function komiPara(ventaja) {
  return ventaja === 0 ? KOMI_POR_DEFECTO : KOMI_CON_VENTAJA;
}

/**
 * Lee las opciones de «Nueva partida» tal como van en CREATE y CHALLENGE: tamaño, komi, color, los tres
 * campos del tiempo y el hándicap. Quien decide si valen es el servidor; aquí solo se evita enviar lo que
 * ya se sabe que no valdrá.
 *
 * @param {{tamano: number, color: string, tiempo: number, ventaja: number, komi: string}} formulario
 *   `tiempo` es la posición en TIEMPOS; `komi`, el texto escrito (vale «7,5» y «7.5»)
 * @returns {{campos: string[]}|{error: string}}
 */
export function leerOpciones({ tamano, color, tiempo, ventaja, komi }) {
  const texto = String(komi).trim();
  if (!DECIMAL.test(texto)) {
    return { error: 'El komi debe ser un número.' };
  }
  const valor = Number.parseFloat(texto.replace(',', '.'));
  if (valor > KOMI_MAXIMO) {
    return { error: `El komi debe estar entre 0 y ${KOMI_MAXIMO}.` };
  }
  if (valor * 2 !== Math.round(valor * 2)) {
    return { error: 'El komi va de 0,5 en 0,5.' };
  }
  const control = TIEMPOS[tiempo]?.control;
  if (!TAMANOS.includes(tamano) || control === undefined || !VENTAJAS.includes(ventaja)
      || !COLORES.some((c) => c.valor === color)) {
    return { error: 'Las opciones de la partida no son válidas.' };
  }
  return {
    campos: [String(tamano), formatearDecimal(valor), color, String(control.principalS),
      String(control.byoyomiS), String(control.periodos), String(ventaja)],
  };
}

/** @returns {string} "19x19" o "19x19 +4" (con 4 piedras de ventaja) */
export function textoTablero(tamano, handicap) {
  return `${tamano}x${tamano}${handicap > 0 ? ` +${handicap}` : ''}`;
}

/** @returns {string} «en sala», «jugando» o «mirando» */
export function textoEstadoJugador(estado) {
  if (estado === ESTADO_JUGANDO) {
    return 'jugando';
  }
  return estado === ESTADO_MIRANDO ? 'mirando' : 'en sala';
}

/** @returns {string} «Esperando rival», «En juego» o «Recuento» */
export function textoEstadoPartida(estado) {
  if (estado === PARTIDA_ESPERANDO) {
    return 'Esperando rival';
  }
  return estado === PARTIDA_RECUENTO ? 'Recuento' : 'En juego';
}

/** @returns {string} lo que dice un reto recibido, con sus opciones */
export function textoReto(reto) {
  const miColor = { NEGRA: 'Tú llevas blancas.', BLANCA: 'Tú llevas negras.' }[reto.color] ?? 'Los colores se sortean.';
  const ventaja = reto.handicap > 0 ? `, ${reto.handicap} piedras de ventaja para las negras` : '';
  return `${textoTablero(reto.tamano, 0)}, komi ${String(reto.komi).replace('.', ',')}, `
    + `${textoControl(controlTiempo(reto.principalS, reto.byoyomiS, reto.periodos)).toLowerCase()}${ventaja}. ${miColor}`;
}

/** @returns {string} «ganan negras», «ganan blancas» o «empate» */
export function textoGanador(ganador) {
  if (ganador === COLOR_NEGRA) {
    return 'ganan negras';
  }
  return ganador === COLOR_BLANCA ? 'ganan blancas' : 'empate';
}

/** @returns {string} «por puntos», «por abandono», «por tiempo» o «por desconexión» */
export function textoMotivo(motivo) {
  return { PUNTOS: 'por puntos', ABANDONO: 'por abandono', TIEMPO: 'por tiempo' }[motivo] ?? 'por desconexión';
}

/**
 * Una fila del historial vista desde quien la lee.
 *
 * @param {ReturnType<import('./protocolo.js').leerHistorial>[number]} fila
 * @returns {{titulo: string, resultado: string, clase: string, detalle: string}} el rival, «Ganada por puntos»
 *   (con su clase: `ganada`, `perdida` o `empatada`) y lo demás en una línea: fecha, tablero, color, movimientos y Elo
 */
export function textoFilaHistorial(fila) {
  const clase = fila.ganador === COLOR_VACIA ? 'empatada' : fila.ganador === fila.miColor ? 'ganada' : 'perdida';
  const resultado = clase === 'empatada' ? 'Empate' : `${clase === 'ganada' ? 'Ganada' : 'Perdida'} ${textoMotivo(fila.motivo)}`;
  const detalle = [textoFecha(fila.fecha), `${fila.tamano} x ${fila.tamano}`,
    `con ${fila.miColor === COLOR_NEGRA ? 'negras' : 'blancas'}`, `${fila.movimientos} movimientos`];
  if (fila.elo !== null) {
    detalle.push(`Elo ${fila.elo}` + (fila.cambioElo === null ? '' : ` (${fila.cambioElo > 0 ? '+' : ''}${fila.cambioElo})`));
  }
  return { titulo: fila.rival === '' ? 'Un jugador que ya no está' : `Contra ${fila.rival}`, resultado, clase,
    detalle: detalle.join(' · ') };
}

// Clases
/**
 * Lo que sabe la sala. `aplicar(mensaje)` mete en ella lo que llega del servidor y dice qué ha cambiado, para
 * que la pantalla solo repinte eso. Los mensajes de una partida (MOVED, PASSED...) no son de la sala: se ignoran.
 */
export class Sala {
  // Atributos
  #nombre;
  #hora;
  #jugadores = [];
  #partidas = [];
  #mensajes = [];
  #retos = [];
  #estadisticas = null;
  #ranking = null;
  #historial = null;
  #repeticion = null;
  #errorRepeticion = '';
  #buscando = false;
  #inicio = null;

  // Constructores
  /**
   * @param {string} nombre el nombre de quien juega
   * @param {function(): string} [hora] devuelve la hora a la que se apunta cada mensaje (por defecto, «hh:mm»)
   */
  constructor(nombre, hora = () => new Date().toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit' })) {
    this.#nombre = nombre;
    this.#hora = hora;
  }

  // Metodos
  /**
   * Aplica un mensaje del servidor.
   *
   * @param {import('./protocolo.js').Mensaje} m
   * @returns {string[]} lo que ha cambiado: 'jugadores', 'partidas', 'mensajes', 'retos', 'estadisticas',
   *   'ranking', 'historial', 'repeticion' (ha llegado una partida para ver: ver `repeticion`), 'busqueda' o
   *   'inicio' (ha empezado una partida: ver `inicio`); vacío si no era de la sala
   */
  aplicar(m) {
    switch (m.comando) {
      case 'PLAYERS':
        this.#jugadores = leerJugadores(m);
        return ['jugadores', ...this.#olvidarRetosQueYaNoValen()];
      case 'GAMES':
        this.#partidas = leerPartidas(m);
        return ['partidas'];
      case 'CHAT':
        this.#apuntar('chat', m.getCampo(0), m.getResto(1));
        return ['mensajes'];
      case 'INFO':
        this.#apuntar('aviso', '', m.getResto(0));
        return ['mensajes'];
      case 'ERROR': {
        const cambios = this.#buscando ? ['busqueda'] : [];
        this.#buscando = false;   // si era la partida rápida la que ha fallado, se puede volver a pedir
        this.#apuntar('aviso', '', `No se ha podido: ${m.getResto(0)}`);
        return [...cambios, 'mensajes'];
      }
      case 'CHALLENGE':
        this.#retos = this.#retos.filter((r) => r.retador !== m.getCampo(0));
        this.#retos.push(leerReto(m));
        this.#apuntar('aviso', '', `${m.getCampo(0)} te ha retado.`);
        return ['retos', 'mensajes'];
      case 'CHALLENGE_DECLINE':
        this.#apuntar('aviso', '', `${m.getCampo(0)} no ha aceptado tu reto.`);
        return ['mensajes'];
      case 'STATS':
        this.#estadisticas = leerEstadisticas(m);
        return ['estadisticas'];
      case 'RANKING':
        this.#ranking = leerRanking(m);
        return ['ranking'];
      case 'HISTORY':
        this.#historial = leerHistorial(m);
        return ['historial'];
      case 'REPLAY':
        return this.#recibirRepeticion(m);
      case 'REMATCH':
        this.#apuntar('aviso', '', `${m.getCampo(0)} quiere la revancha.`);
        return ['mensajes'];
      case 'START': {
        const cambios = this.#buscando ? ['busqueda'] : [];
        this.#buscando = false;
        this.#retos = [];   // el servidor ya los ha anulado al empezar a jugar
        this.#inicio = leerInicio(m);
        return [...cambios, 'retos', 'inicio'];
      }
      default:
        return [];
    }
  }

  /**
   * Quita los retos de quien ya no está libre en la sala (se ha ido, juega o mira una partida): el servidor
   * los anula sin avisar al retado, y aceptarlos solo daría un error.
   *
   * @returns {string[]} 'retos' y 'mensajes' si se ha quitado alguno; si no, nada
   */
  #olvidarRetosQueYaNoValen() {
    const libre = (nombre) => this.#jugadores.some((j) => j.nombre === nombre && j.estado === ESTADO_SALA);
    const caducados = this.#retos.filter((r) => !libre(r.retador));
    if (caducados.length === 0) {
      return [];
    }
    this.#retos = this.#retos.filter((r) => libre(r.retador));
    for (const r of caducados) {
      this.#apuntar('aviso', '', `El reto de ${r.retador} ya no vale: no está libre en la sala.`);
    }
    return ['retos', 'mensajes'];
  }

  /** Lee un REPLAY; si viene dañado, lo avisa en el chat en lugar de dejar la repetición a medias. */
  #recibirRepeticion(m) {
    try {
      this.#repeticion = new Repeticion(leerRepeticion(m));
      return ['repeticion'];
    } catch (error) {
      this.#errorRepeticion = `No se ha podido abrir la repetición: ${error.message}`;
      this.#apuntar('aviso', '', this.#errorRepeticion);
      return ['mensajes', 'errorRepeticion'];   // el diálogo del historial tapa el chat: también se le avisa a él
    }
  }

  /** Se ha contestado a un reto (o ya no vale): se quita de la lista. */
  quitarReto(retador) {
    this.#retos = this.#retos.filter((r) => r.retador !== retador);
  }

  /** Se ha pedido (o cancelado) la partida rápida. */
  setBuscando(buscando) {
    this.#buscando = buscando;
  }

  /** Apunta un aviso en el chat (para lo que ocurre en el propio cliente: reconexión, etc.). */
  avisar(texto) {
    this.#apuntar('aviso', '', texto);
  }

  /** Se ha recogido la repetición que había llegado (para que no se repita). */
  olvidarRepeticion() {
    this.#repeticion = null;
  }

  /** Se ha recogido la partida que había empezado (para que no se repita). */
  olvidarInicio() {
    this.#inicio = null;
  }

  #apuntar(tipo, autor, texto) {
    this.#mensajes.push({ tipo, autor, texto, hora: this.#hora() });
    if (this.#mensajes.length > MAXIMO_MENSAJES) {
      this.#mensajes.shift();
    }
  }

  /**
   * @returns {{nombre: string, nivel: string, detalle: string, libre: boolean}[]} los bots, y si se les puede
   *   retar ahora: están en la sala y no jugando
   */
  botsDisponibles() {
    return BOTS.map((bot) => ({
      ...bot,
      libre: this.#jugadores.some((j) => j.nombre === bot.nombre && j.estado === ESTADO_SALA),
    }));
  }

  /** @returns {boolean} true si ese jugador está conectado, no es uno mismo y no está jugando ni mirando */
  sePuedeRetar(nombre) {
    return nombre !== this.#nombre
      && this.#jugadores.some((j) => j.nombre === nombre && j.estado === ESTADO_SALA);
  }

  // Getters
  get nombre() {
    return this.#nombre;
  }

  /** @returns {{nombre: string, estado: string}[]} los conectados, con los bots al final */
  get jugadores() {
    return [...this.#jugadores.filter((j) => !esBot(j.nombre)), ...this.#jugadores.filter((j) => esBot(j.nombre))];
  }

  get partidas() {
    return this.#partidas;
  }

  get mensajes() {
    return this.#mensajes;
  }

  get retos() {
    return this.#retos;
  }

  /** @returns {object|null} las estadísticas propias, o null si aún no han llegado */
  get estadisticas() {
    return this.#estadisticas;
  }

  /** @returns {object[]|null} el último ranking recibido, o null */
  get ranking() {
    return this.#ranking;
  }

  /** @returns {object[]|null} el último historial recibido (ver leerHistorial), o null */
  get historial() {
    return this.#historial;
  }

  /** @returns {Repeticion|null} la repetición que acaba de llegar, o null si no hay ninguna sin recoger */
  /** Por qué no se ha podido abrir la última repetición pedida (para enseñarlo en el diálogo del historial). */
  get errorRepeticion() {
    return this.#errorRepeticion;
  }

  get repeticion() {
    return this.#repeticion;
  }

  get buscando() {
    return this.#buscando;
  }

  /** @returns {object|null} el START de la partida que acaba de empezar, o null si no hay ninguna sin recoger */
  get inicio() {
    return this.#inicio;
  }
}
