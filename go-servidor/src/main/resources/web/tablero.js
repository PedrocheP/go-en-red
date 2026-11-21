// El tablero del cliente web, dibujado en un <canvas> (como common/gui/BoardPanel.java del escritorio).
// Nítido en pantallas de alta densidad (devicePixelRatio) y del ancho que le dé la página.
// Con el ratón: la piedra se enseña en sombra al pasar y un clic juega. Con el dedo: un toque (o
// arrastrar) señala la casilla y la página pide confirmar con «Jugar aquí»: el dedo tapa lo que toca y en
// 19x19 las casillas son pequeñas. Con el teclado: las flechas mueven un cursor y Intro juega.
// Aquí no hay reglas: lo que significa cada toque lo decide quien lo usa (app.js con partida.js).

import { COLOR_BLANCA, COLOR_NEGRA, COLOR_VACIA } from './protocolo.js';
import { clave } from './recuento.js';

// Constantes
/** Las columnas se nombran con letras, sin la I (para que no se confunda con el 1), como en el escritorio. */
export const LETRAS = 'ABCDEFGHJKLMNOPQRST';
/** Cómo se ha tocado una casilla. */
export const COMO = Object.freeze({ RATON: 'raton', DEDO: 'dedo', TECLADO: 'teclado' });

const LINEAS = '#281e14';
const MADERA_CLARA = '#e8c078';
const MADERA_OSCURA = '#c4924e';
const VETA = 'rgba(150, 98, 45, 0.16)';
const MARCA_MUERTA = '#c81e1e';
const SENALADA = '#2f7d4f';
const OPACIDAD_SOMBRA = 0.45;
const OPACIDAD_MUERTA = 0.42;
const OPACIDAD_SENALADA = 0.65;
const TECLAS = Object.freeze({
  ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1],
});

// Metodos
/** @returns {string} el nombre de una casilla como en el escritorio: «D4» (el 1 es la fila de abajo) */
export function coordenada(tamano, x, y) {
  return `${LETRAS.charAt(x)}${tamano - y}`;
}

/**
 * Los puntos de referencia (hoshi): en las esquinas a 3 líneas del borde (2 en tableros pequeños), el
 * centro si el tablero es impar y, de 15 en adelante, también los de los lados (9 en 19x19).
 *
 * @returns {{x: number, y: number}[]}
 */
export function puntosEstrella(tamano) {
  if (tamano < 7) {
    return [];
  }
  const d = tamano >= 13 ? 3 : 2;
  const lineas = tamano % 2 !== 0 && tamano >= 15 ? [d, Math.floor(tamano / 2), tamano - 1 - d] : [d, tamano - 1 - d];
  const puntos = [];
  for (const y of lineas) {
    for (const x of lineas) {
      puntos.push({ x, y });
    }
  }
  const medio = Math.floor(tamano / 2);
  if (tamano % 2 !== 0 && !puntos.some((p) => p.x === medio && p.y === medio)) {
    puntos.push({ x: medio, y: medio });
  }
  return puntos;
}

/**
 * Dónde cae cada línea en un tablero de `lado` píxeles (CSS) de ancho y alto.
 *
 * @param {number} lado el ancho del canvas
 * @param {number} tamano las líneas del tablero (9, 13, 19)
 * @param {boolean} conCoordenadas si se deja sitio alrededor para las letras y los números
 * @returns {{lado: number, tamano: number, paso: number, origen: number, radio: number}} `paso` es la
 *   distancia entre líneas; `origen`, dónde está la primera; `radio`, el de una piedra
 */
export function geometria(lado, tamano, conCoordenadas) {
  const borde = conCoordenadas ? 1 : 0.6;   // en casillas, a cada lado
  const paso = lado / (tamano - 1 + 2 * borde);
  return { lado, tamano, paso, origen: borde * paso, radio: paso * 0.48 };
}

/** @returns {number} el píxel (CSS) donde está la línea i */
export function aPixel(geo, i) {
  return geo.origen + i * geo.paso;
}

/**
 * La intersección que hay bajo un punto del canvas.
 *
 * @returns {{x: number, y: number} | null} null si el punto cae fuera del tablero (a más de media casilla
 *   de la última línea)
 */
export function casillaEn(geo, px, py) {
  const x = Math.round((px - geo.origen) / geo.paso) + 0;   // + 0: que -0 sea 0
  const y = Math.round((py - geo.origen) / geo.paso) + 0;
  if (x < 0 || y < 0 || x >= geo.tamano || y >= geo.tamano) {
    return null;
  }
  return { x, y };
}

/**
 * Mueve el cursor del teclado con una flecha, sin salirse del tablero. Sin cursor, empieza en el centro.
 *
 * @returns {{x: number, y: number} | null} la casilla nueva; null si la tecla no es una flecha
 */
export function moverCursor(cursor, tecla, tamano) {
  const paso = TECLAS[tecla];
  if (paso === undefined) {
    return null;
  }
  if (cursor === null) {
    const medio = Math.floor(tamano / 2);
    return { x: medio, y: medio };
  }
  const limitar = (v) => Math.min(tamano - 1, Math.max(0, v));
  return { x: limitar(cursor.x + paso[0]), y: limitar(cursor.y + paso[1]) };
}

function iguales(a, b) {
  return a === b || (a !== null && b !== null && a.x === b.x && a.y === b.y);
}

/** Un generador de números al azar con semilla (para que las vetas de la madera salgan siempre igual). */
function azarConSemilla(semilla) {
  let s = semilla >>> 0;
  return () => {
    s = (s * 1664525 + 1013904223) >>> 0;
    return s / 4294967296;
  };
}

// Clases
/**
 * El tablero de una página. `pintar(vista)` lo dibuja como diga la vista; los toques llegan a `alPulsar`.
 */
export class Tablero {
  // Atributos
  #canvas;
  #ctx;
  #ventana;
  #alPulsar;
  #alCancelar;
  #vista = null;
  #geo = null;
  #encima = null;      // la casilla bajo el ratón
  #arrastre = null;    // la casilla bajo el dedo mientras toca
  #cursor = null;      // la casilla del cursor del teclado
  #dedoId = null;

  // Constructores
  /**
   * @param {HTMLCanvasElement} canvas
   * @param {{alPulsar: function(number, number, string): void, alCancelar?: function(): void,
   *   ventana?: Window}} opciones `alPulsar(x, y, como)` con `como` uno de COMO; `alCancelar`, con Escape
   */
  constructor(canvas, { alPulsar, alCancelar = () => {}, ventana = globalThis }) {
    this.#canvas = canvas;
    this.#ctx = canvas.getContext('2d');
    this.#alPulsar = alPulsar;
    this.#alCancelar = alCancelar;
    canvas.addEventListener('pointermove', (e) => this.#alMover(e));
    canvas.addEventListener('pointerdown', (e) => this.#alBajar(e));
    canvas.addEventListener('pointerup', (e) => this.#alSubir(e));
    canvas.addEventListener('pointercancel', () => this.#soltarDedo());
    canvas.addEventListener('pointerleave', (e) => this.#alSalir(e));
    canvas.addEventListener('keydown', (e) => this.#alTeclear(e));
    canvas.addEventListener('blur', () => this.#ponerCursor(null));
    this.#ventana = ventana;
    if (typeof ventana.ResizeObserver === 'function') {
      new ventana.ResizeObserver(() => this.pintar()).observe(canvas);
    }
  }

  // Metodos
  /**
   * Dibuja el tablero.
   *
   * @param {object} [vista] lo que hay que enseñar (si no se da, la última):
   *   `partida` (una Partida de reglas.js: tamano, get, ultimaJugada); `recuento` (null o
   *   {muertas: Set de claves "x,y", territorio: [{x, y, dueno}]}); `sombra(x, y)` → el color de la piedra que
   *   se enseña bajo el ratón o el cursor (null: ninguna); `senalada` ({x, y, color} o null: la piedra que se
   *   ha tocado con el dedo y falta confirmar); `coordenadas` (boolean)
   */
  pintar(vista = this.#vista) {
    if (vista === null) {
      return;
    }
    this.#vista = vista;
    const lado = this.#canvas.clientWidth;
    if (!(lado > 0)) {
      return;   // escondido: se pintará cuando se vea (ResizeObserver)
    }
    const escala = this.#ventana.devicePixelRatio || 1;
    const pixeles = Math.round(lado * escala);
    if (this.#canvas.width !== pixeles || this.#canvas.height !== pixeles) {
      this.#canvas.width = pixeles;
      this.#canvas.height = pixeles;
    }
    const ctx = this.#ctx;
    ctx.setTransform(escala, 0, 0, escala, 0, 0);
    const n = vista.partida.tamano;
    const geo = geometria(lado, n, vista.coordenadas !== false && lado >= 200);
    this.#geo = geo;

    this.#madera(lado);
    this.#lineas(geo, vista.senalada);
    if (vista.coordenadas !== false && lado >= 200) {
      this.#coordenadas(geo);
    }
    const recuento = vista.recuento ?? null;
    if (recuento !== null) {
      this.#territorio(geo, recuento.territorio);
    }
    this.#piedras(geo, vista.partida, recuento);
    this.#marcarUltima(geo, vista.partida, recuento);

    // La sombra: bajo el ratón o en el cursor del teclado, si quien usa el tablero dice que ahí se puede jugar
    const sombra = vista.sombra ?? (() => null);
    for (const casilla of [this.#encima, this.#cursor]) {
      const color = casilla === null ? null : sombra(casilla.x, casilla.y);
      if (color !== null && vista.partida.get(casilla.x, casilla.y) === COLOR_VACIA) {
        this.#piedra(geo, casilla.x, casilla.y, color, OPACIDAD_SOMBRA);
      }
    }
    const senalada = vista.senalada ?? null;
    if (senalada !== null) {
      this.#piedra(geo, senalada.x, senalada.y, senalada.color, OPACIDAD_SENALADA);
    }
    if (this.#arrastre !== null) {
      this.#aro(geo, this.#arrastre, SENALADA, geo.radio * 1.15);
    }
    if (this.#cursor !== null) {
      this.#cuadro(geo, this.#cursor);
    }
  }

  /** Quita la sombra y el cursor (por ejemplo, cuando cambia de quién es el turno). */
  olvidarPuntero() {
    this.#encima = null;
    this.#arrastre = null;
  }

  // ------------------------------------------------------------ Lo que hace el usuario

  #casilla(evento) {
    if (this.#geo === null) {
      return null;
    }
    const caja = this.#canvas.getBoundingClientRect();
    return casillaEn(this.#geo, evento.clientX - caja.left, evento.clientY - caja.top);
  }

  #alMover(e) {
    if (e.pointerType === 'mouse') {
      this.#cambiarEncima(this.#casilla(e));
    } else if (this.#dedoId === e.pointerId) {
      const casilla = this.#casilla(e);
      if (casilla !== null && !iguales(casilla, this.#arrastre)) {
        this.#arrastre = casilla;
        this.pintar();
      }
    }
  }

  #alBajar(e) {
    if (e.pointerType === 'mouse') {
      return;   // el ratón juega al soltar (como un clic), no al apretar
    }
    this.#dedoId = e.pointerId;
    this.#arrastre = this.#casilla(e);
    this.#canvas.setPointerCapture?.(e.pointerId);
    this.pintar();
  }

  #alSubir(e) {
    if (e.pointerType === 'mouse') {
      const casilla = this.#casilla(e);
      if (e.button === 0 && casilla !== null) {
        this.#alPulsar(casilla.x, casilla.y, COMO.RATON);
      }
      return;
    }
    if (this.#dedoId !== e.pointerId) {
      return;
    }
    const casilla = this.#casilla(e) ?? this.#arrastre;
    this.#soltarDedo();
    if (casilla !== null) {
      this.#alPulsar(casilla.x, casilla.y, COMO.DEDO);
    }
  }

  #soltarDedo() {
    this.#dedoId = null;
    if (this.#arrastre !== null) {
      this.#arrastre = null;
      this.pintar();
    }
  }

  #alSalir(e) {
    if (e.pointerType === 'mouse') {
      this.#cambiarEncima(null);
    }
  }

  #cambiarEncima(casilla) {
    if (!iguales(casilla, this.#encima)) {
      this.#encima = casilla;
      this.pintar();
    }
  }

  #alTeclear(e) {
    if (this.#vista === null) {
      return;
    }
    const n = this.#vista.partida.tamano;
    const movido = moverCursor(this.#cursor, e.key, n);
    if (movido !== null) {
      e.preventDefault();   // que las flechas no muevan la página
      this.#ponerCursor(movido);
    } else if ((e.key === 'Enter' || e.key === ' ') && this.#cursor !== null) {
      e.preventDefault();
      this.#alPulsar(this.#cursor.x, this.#cursor.y, COMO.TECLADO);
    } else if (e.key === 'Escape') {
      this.#ponerCursor(null);
      this.#alCancelar();
    }
  }

  #ponerCursor(casilla) {
    if (!iguales(casilla, this.#cursor)) {
      this.#cursor = casilla;
      this.pintar();
    }
  }

  // ------------------------------------------------------------ Dibujo

  /** La madera, con unas vetas suaves que salen siempre iguales. */
  #madera(lado) {
    const ctx = this.#ctx;
    const fondo = ctx.createLinearGradient(0, 0, lado, lado);
    fondo.addColorStop(0, MADERA_CLARA);
    fondo.addColorStop(1, MADERA_OSCURA);
    ctx.globalAlpha = 1;
    ctx.fillStyle = fondo;
    ctx.fillRect(0, 0, lado, lado);
    const azar = azarConSemilla(19);
    ctx.strokeStyle = VETA;
    for (let i = 0; i < 26; i++) {
      const y = azar() * lado;
      const onda = (azar() - 0.5) * lado * 0.08;
      ctx.lineWidth = 0.5 + azar() * 2;
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.bezierCurveTo(lado * 0.33, y + onda, lado * 0.66, y - onda, lado, y + onda * 0.5);
      ctx.stroke();
    }
  }

  #lineas(geo, senalada) {
    const ctx = this.#ctx;
    const n = geo.tamano;
    const inicio = aPixel(geo, 0);
    const fin = aPixel(geo, n - 1);
    ctx.strokeStyle = LINEAS;
    ctx.lineWidth = Math.max(1, geo.paso / 30);
    ctx.beginPath();
    for (let i = 0; i < n; i++) {
      const p = aPixel(geo, i);
      ctx.moveTo(p, inicio);
      ctx.lineTo(p, fin);
      ctx.moveTo(inicio, p);
      ctx.lineTo(fin, p);
    }
    ctx.stroke();
    if (senalada !== null && senalada !== undefined) {
      // La fila y la columna de la casilla señalada, resaltadas: se ven aunque el dedo tape la piedra
      ctx.strokeStyle = SENALADA;
      ctx.lineWidth = Math.max(2, geo.paso / 12);
      ctx.beginPath();
      ctx.moveTo(aPixel(geo, senalada.x), inicio);
      ctx.lineTo(aPixel(geo, senalada.x), fin);
      ctx.moveTo(inicio, aPixel(geo, senalada.y));
      ctx.lineTo(fin, aPixel(geo, senalada.y));
      ctx.stroke();
    }
    ctx.fillStyle = LINEAS;
    for (const { x, y } of puntosEstrella(n)) {
      ctx.beginPath();
      ctx.arc(aPixel(geo, x), aPixel(geo, y), Math.max(2, geo.paso / 10), 0, Math.PI * 2);
      ctx.fill();
    }
  }

  /** Letras arriba y abajo, números a izquierda y derecha (el 1 abajo). */
  #coordenadas(geo) {
    const ctx = this.#ctx;
    const n = geo.tamano;
    const distancia = geo.paso * 0.62;
    ctx.fillStyle = LINEAS;
    ctx.font = `600 ${Math.max(9, Math.round(geo.paso * 0.34))}px system-ui, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    const primera = aPixel(geo, 0);
    const ultima = aPixel(geo, n - 1);
    for (let i = 0; i < n; i++) {
      const p = aPixel(geo, i);
      ctx.fillText(LETRAS.charAt(i), p, primera - distancia);
      ctx.fillText(LETRAS.charAt(i), p, ultima + distancia);
      ctx.fillText(String(n - i), primera - distancia, p);
      ctx.fillText(String(n - i), ultima + distancia, p);
    }
  }

  /** Un cuadradito del color del dueño en cada casilla de territorio. */
  #territorio(geo, casillas) {
    const ctx = this.#ctx;
    const lado = geo.paso * 0.36;
    for (const { x, y, dueno } of casillas) {
      ctx.globalAlpha = 0.9;
      ctx.fillStyle = dueno === COLOR_NEGRA ? '#141414' : '#fafafa';
      ctx.strokeStyle = dueno === COLOR_NEGRA ? '#141414' : '#7a7468';
      ctx.lineWidth = 1;
      ctx.fillRect(aPixel(geo, x) - lado / 2, aPixel(geo, y) - lado / 2, lado, lado);
      ctx.strokeRect(aPixel(geo, x) - lado / 2, aPixel(geo, y) - lado / 2, lado, lado);
    }
    ctx.globalAlpha = 1;
  }

  /** Las piedras. Las marcadas como muertas salen medio transparentes y con una X roja. */
  #piedras(geo, partida, recuento) {
    const n = geo.tamano;
    for (let y = 0; y < n; y++) {
      for (let x = 0; x < n; x++) {
        const color = partida.get(x, y);
        if (color === COLOR_VACIA) {
          continue;
        }
        const muerta = recuento !== null && recuento.muertas.has(clave(x, y));
        this.#piedra(geo, x, y, color, muerta ? OPACIDAD_MUERTA : 1);
        if (muerta) {
          this.#cruz(geo, x, y);
        }
      }
    }
  }

  /** Una piedra con su sombra y su brillo, como las del escritorio. */
  #piedra(geo, x, y, color, opacidad) {
    const ctx = this.#ctx;
    const cx = aPixel(geo, x);
    const cy = aPixel(geo, y);
    const r = geo.radio;
    ctx.globalAlpha = opacidad;
    if (opacidad === 1) {
      ctx.fillStyle = 'rgba(0, 0, 0, 0.28)';
      ctx.beginPath();
      ctx.arc(cx + r * 0.08, cy + r * 0.14, r, 0, Math.PI * 2);
      ctx.fill();
    }
    const brillo = ctx.createRadialGradient(cx - r * 0.35, cy - r * 0.4, r * 0.05, cx, cy, r);
    if (color === COLOR_NEGRA) {
      brillo.addColorStop(0, '#5c5c60');
      brillo.addColorStop(0.55, '#1c1c1e');
      brillo.addColorStop(1, '#08080a');
    } else {
      brillo.addColorStop(0, '#ffffff');
      brillo.addColorStop(0.7, '#ece9e2');
      brillo.addColorStop(1, '#bebab2');
    }
    ctx.fillStyle = brillo;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.fill();
    if (color === COLOR_BLANCA) {
      ctx.strokeStyle = 'rgba(120, 110, 95, 0.6)';   // borde suave para que no se pierda en la madera
      ctx.lineWidth = Math.max(0.75, geo.paso / 40);
      ctx.stroke();
    }
    ctx.globalAlpha = 1;
  }

  #cruz(geo, x, y) {
    const ctx = this.#ctx;
    const cx = aPixel(geo, x);
    const cy = aPixel(geo, y);
    const d = geo.radio * 0.5;
    ctx.strokeStyle = MARCA_MUERTA;
    ctx.lineWidth = Math.max(2, geo.paso / 10);
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(cx - d, cy - d);
    ctx.lineTo(cx + d, cy + d);
    ctx.moveTo(cx + d, cy - d);
    ctx.lineTo(cx - d, cy + d);
    ctx.stroke();
    ctx.lineCap = 'butt';
  }

  /** Un círculo del color contrario sobre la última piedra jugada (no si está muerta). */
  #marcarUltima(geo, partida, recuento) {
    const u = partida.ultimaJugada;
    if (u === null || partida.get(u.x, u.y) === COLOR_VACIA
        || (recuento !== null && recuento.muertas.has(clave(u.x, u.y)))) {
      return;
    }
    this.#aro(geo, u, partida.get(u.x, u.y) === COLOR_NEGRA ? '#ffffff' : '#000000', geo.radio * 0.45);
  }

  #aro(geo, casilla, color, radio) {
    const ctx = this.#ctx;
    ctx.strokeStyle = color;
    ctx.lineWidth = Math.max(1.5, geo.paso / 14);
    ctx.beginPath();
    ctx.arc(aPixel(geo, casilla.x), aPixel(geo, casilla.y), radio, 0, Math.PI * 2);
    ctx.stroke();
  }

  /** El cursor del teclado: un cuadrado alrededor de la intersección. */
  #cuadro(geo, casilla) {
    const ctx = this.#ctx;
    const lado = geo.paso * 0.9;
    ctx.strokeStyle = SENALADA;
    ctx.lineWidth = Math.max(2, geo.paso / 14);
    ctx.strokeRect(aPixel(geo, casilla.x) - lado / 2, aPixel(geo, casilla.y) - lado / 2, lado, lado);
  }

  // Getters
  /** @returns {{x: number, y: number} | null} la casilla del cursor del teclado */
  get cursor() {
    return this.#cursor;
  }
}
