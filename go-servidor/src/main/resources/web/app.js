// El cliente web de Go en red: las pantallas de entrada, sala y partida.
// Aquí solo está el dibujo y el cableado; la lógica está en conexion.js (la conexión), sala.js (la sala),
// partida.js (la partida) y tablero.js (el tablero en un canvas).
// Todo lo que viene de la red se escribe con textContent: nunca innerHTML.

import { Conexion, ESTADO, direccionWebSocket } from './conexion.js';
import { COLOR_BLANCA, COLOR_NEGRA, PARTIDA_ESPERANDO, esNombreValido } from './protocolo.js';
import {
  COLORES, KOMI_POR_DEFECTO, TAMANOS, TIEMPOS, VENTAJAS, Sala, esBot, komiPara, leerOpciones, textoEstadoJugador,
  textoEstadoPartida, textoReto, textoTablero,
} from './sala.js';
import { textoControl, controlTiempo } from './reloj.js';
import { DESHACER, PartidaEnRed, REVANCHA, nombreColor, textoDecimal } from './partida.js';
import { COMO, Tablero, coordenada } from './tablero.js';
import { FASE_JUGANDO } from './reglas.js';

// Constantes
const CLAVE_NOMBRE = 'go.nombre';
const TITULO = 'Go en red';
/** Cada cuánto se repintan los relojes (y la cuenta atrás de quien se ha desconectado). */
const REPINTAR_RELOJES_MS = 200;
/** Lo que llega mientras se está en una partida y es solo de ella (no se apunta en el chat de la sala). */
const SOLO_DE_LA_PARTIDA = new Set(['CHAT', 'INFO', 'ERROR', 'REMATCH']);
/**
 * Tras reconectar con una partida a medias, cuánto se espera el START con el que el servidor la devuelve
 * (llega justo detrás de LOGIN_OK) antes de volver a la sala.
 */
const ESPERA_VUELTA_MS = 3000;

// Atributos
const $ = (id) => document.getElementById(id);
let conexion = null;
let sala = null;
let partida = null;     // la PartidaEnRed abierta, o null
let tablero = null;     // el Tablero del canvas (uno solo para todas las partidas)
let senalada = null;    // {x, y}: la casilla tocada con el dedo que falta confirmar con «Jugar aquí»
let temporizador = null;
let esperaVuelta = null;   // tras reconectar: el plazo para que llegue el START de la partida que se jugaba

// Metodos
/** Crea un elemento. `hijos` pueden ser textos o nodos. */
function el(etiqueta, { clase, texto, ...atributos } = {}, ...hijos) {
  const nodo = document.createElement(etiqueta);
  if (clase) {
    nodo.className = clase;
  }
  if (texto !== undefined) {
    nodo.textContent = texto;
  }
  for (const [nombre, valor] of Object.entries(atributos)) {
    nodo.setAttribute(nombre, valor);
  }
  nodo.append(...hijos);
  return nodo;
}

function leerGuardado(clave) {
  try {
    return localStorage.getItem(clave) ?? '';
  } catch {
    return '';   // el navegador no deja guardar (modo privado)
  }
}

function guardar(clave, valor) {
  try {
    localStorage.setItem(clave, valor);
  } catch {
    // no pasa nada: la próxima vez se vuelve a escribir
  }
}

/** Enseña una pantalla y esconde las demás. */
function mostrar(nombre) {
  for (const id of ['pantalla-entrada', 'pantalla-sala', 'pantalla-partida']) {
    $(id).hidden = id !== `pantalla-${nombre}`;
  }
  window.scrollTo(0, 0);
}

function pantallaActual() {
  return ['entrada', 'sala', 'partida'].find((n) => !$(`pantalla-${n}`).hidden);
}

/** Pregunta con un diálogo propio (nada de confirm(): se queda sin estilo y algunos móviles lo bloquean). */
function confirmar(titulo, texto, si, no) {
  const dialogo = $('dialogo-confirmar');
  $('confirmar-titulo').textContent = titulo;
  $('confirmar-texto').textContent = texto;
  $('confirmar-si').textContent = si;
  $('confirmar-no').textContent = no;
  return new Promise((resolver) => {
    const cerrar = (respuesta) => {
      $('confirmar-si').onclick = null;
      $('confirmar-no').onclick = null;
      dialogo.onclose = null;
      if (dialogo.open) {
        dialogo.close();
      }
      resolver(respuesta);
    };
    $('confirmar-si').onclick = () => cerrar(true);
    $('confirmar-no').onclick = () => cerrar(false);
    dialogo.onclose = () => cerrar(false);   // con Escape
    dialogo.showModal();
  });
}

// ---------------------------------------------------------------- Entrada

function mostrarErrorEntrada(texto) {
  $('error-entrada').textContent = texto;
  $('error-entrada').hidden = texto === '';
}

async function entrar(evento) {
  evento.preventDefault();
  const nombre = $('nombre').value.trim();
  const contrasena = $('contrasena').value;
  if (!esNombreValido(nombre)) {
    mostrarErrorEntrada('El nombre tiene de 1 a 20 letras, números o «_».');
    return;
  }
  mostrarErrorEntrada('');
  $('btn-entrar').disabled = true;
  $('btn-entrar').textContent = 'Entrando…';
  sala = new Sala(nombre);   // antes de entrar: los mensajes que llegan tras LOGIN_OK ya tienen dónde ir
  conexion = new Conexion({
    url: direccionWebSocket(window.location),
    alMensaje: alMensaje,
    alEstado: alEstado,
  });
  try {
    await conexion.entrar(nombre, contrasena);
  } catch (error) {
    sala = null;
    conexion = null;
    mostrarErrorEntrada(error.message);
    return;
  } finally {
    $('btn-entrar').disabled = false;
    $('btn-entrar').textContent = 'Entrar';
  }
  guardar(CLAVE_NOMBRE, nombre);
  $('contrasena').value = '';   // la contraseña solo queda en la memoria de la conexión
  abrirSala();
}

/** Vuelve a la pantalla de entrada (al salir o si se pierde la conexión del todo). */
function volverALaEntrada(error = '') {
  if (conexion !== null) {
    conexion.cerrar();
  }
  conexion = null;
  sala = null;
  cerrarPartida();
  dejarDeEsperarLaVuelta();
  $('aviso-conexion').hidden = true;
  mostrarErrorEntrada(error);
  mostrar('entrada');
  $('contrasena').focus();
}

// ---------------------------------------------------------------- Lo que llega del servidor

function alMensaje(mensaje) {
  if (sala === null) {
    return;
  }
  if (partida !== null && mensaje.comando !== 'START') {
    recibirEnPartida(mensaje);
    if (SOLO_DE_LA_PARTIDA.has(mensaje.comando)) {
      return;
    }
  }
  const cambios = sala.aplicar(mensaje);
  for (const cambio of new Set(cambios)) {
    if (cambio === 'jugadores') {
      pintarJugadores();
      pintarBots();
    } else if (cambio === 'partidas') {
      pintarPartidas();
    } else if (cambio === 'mensajes') {
      pintarChat();
    } else if (cambio === 'retos') {
      pintarRetos();
    } else if (cambio === 'estadisticas') {
      pintarDatos();
    } else if (cambio === 'busqueda') {
      pintarBusqueda();
    } else if (cambio === 'ranking') {
      abrirRanking();
    } else if (cambio === 'inicio') {
      const inicio = sala.inicio;
      sala.olvidarInicio();
      abrirPartida(inicio);
    }
  }
}

function alEstado(nuevo, anterior) {
  if (nuevo === ESTADO.RECONECTANDO) {
    $('aviso-conexion').hidden = false;
    sala?.avisar('Se ha perdido la conexión con el servidor. Reconectando…');
    pintarChat();
    if (partida !== null) {
      partida.avisar('Se ha perdido la conexión con el servidor. Reconectando…');
      pintarChatPartida();
    }
  } else if (nuevo === ESTADO.DENTRO && anterior === ESTADO.RECONECTANDO) {
    $('aviso-conexion').hidden = true;
    sala?.avisar('Conexión recuperada.');
    pintarChat();
    if (pantallaActual() === 'partida') {
      esperarLaVuelta();
    }
    conexion.enviar('STATS');
  } else if (nuevo === ESTADO.PERDIDA) {
    volverALaEntrada('Se ha perdido la conexión con el servidor. Vuelve a entrar.');
  }
}

/**
 * Se ha reconectado con la partida en pantalla. Lo que se ve puede estar atrasado, así que se deja de usar;
 * si se jugaba y el servidor nos ha esperado, enseguida llega START y abrirPartida la enseña de nuevo, al
 * día. Mientras tanto se queda a la vista (sin poder tocarla) en lugar de saltar un instante a la sala.
 */
function esperarLaVuelta() {
  const volvera = partida !== null && partida.esJugador && !partida.terminada;
  cerrarPartida();
  if (!volvera) {
    mostrar('sala');   // mirando o ya terminada: el servidor no la devuelve
    return;
  }
  $('partida-aviso').textContent = 'Conexión recuperada. Volviendo a la partida…';
  $('confirmar-jugada').hidden = true;
  $('pantalla-partida').inert = true;
  esperaVuelta = setTimeout(() => {
    esperaVuelta = null;
    $('pantalla-partida').inert = false;
    if (partida === null && pantallaActual() === 'partida') {
      sala?.avisar('La partida ya no sigue: ha terminado mientras estabas sin conexión.');
      mostrar('sala');
      pintarChat();
    }
  }, ESPERA_VUELTA_MS);
}

function dejarDeEsperarLaVuelta() {
  clearTimeout(esperaVuelta);
  esperaVuelta = null;
  $('pantalla-partida').inert = false;
}

// ---------------------------------------------------------------- Sala

function abrirSala() {
  $('mi-nombre').textContent = sala.nombre;
  pintarDatos();
  pintarJugadores();
  pintarBots();
  pintarPartidas();
  pintarChat();
  pintarRetos();
  pintarBusqueda();
  mostrar('sala');
  conexion.enviar('STATS');
}

function pintarDatos() {
  const e = sala.estadisticas;
  $('mis-datos').textContent = e === null ? '' : `Elo ${e.elo} · ${e.partidas} partidas`
    + (e.partidas > 0 ? ` · ${Math.round((100 * e.ganadas) / e.partidas)} % ganadas` : '');
}

function pintarJugadores() {
  const personas = sala.jugadores.filter((j) => !esBot(j.nombre));
  $('titulo-jugadores').textContent = `Conectados (${personas.length})`;
  $('lista-jugadores').replaceChildren(...personas.map((j) => {
    const fila = el('li', {}, el('span', { clase: 'nombre' }, j.nombre + (j.nombre === sala.nombre ? ' (tú)' : ''),
      el('span', { clase: 'detalle', texto: textoEstadoJugador(j.estado) })));
    if (sala.sePuedeRetar(j.nombre)) {
      const retar = el('button', { clase: 'boton', type: 'button', texto: 'Retar' });
      retar.addEventListener('click', () => retarA(j.nombre));
      fila.append(retar);
    }
    return fila;
  }));
}

function pintarBots() {
  $('lista-bots').replaceChildren(...sala.botsDisponibles().map((bot) => {
    const boton = el('button', { clase: 'boton', type: 'button', title: bot.detalle },
      bot.nivel, el('small', { texto: bot.libre ? bot.detalle : 'No disponible ahora' }));
    boton.disabled = !bot.libre;
    boton.addEventListener('click', () => retarA(bot.nombre));
    return el('li', {}, boton);
  }));
}

function pintarPartidas() {
  const mia = (p) => p.negras === sala.nombre || p.blancas === sala.nombre;
  $('lista-partidas').replaceChildren(...sala.partidas.map((p) => {
    const jugadores = `${p.negras || '—'} contra ${p.blancas || '—'}`;
    const tiempo = textoControl(controlTiempo(p.principalS, p.byoyomiS, p.periodos));
    const datos = `${textoTablero(p.tamano, p.handicap)} · ${tiempo} · ${textoEstadoPartida(p.estado)}`;
    const acciones = el('span', { clase: 'acciones' });
    if (mia(p)) {
      if (p.estado === PARTIDA_ESPERANDO) {
        acciones.append(boton('Cancelar', () => conexion.enviar('LEAVE')));
      }
    } else {
      if (p.estado === PARTIDA_ESPERANDO) {
        acciones.append(boton('Unirme', () => conexion.enviar('JOIN', p.id), 'primario'));
      }
      acciones.append(boton('Mirar', () => conexion.enviar('WATCH', p.id)));
    }
    return el('li', {}, el('span', { clase: 'nombre' }, `#${p.id} ${jugadores}`, el('span', { clase: 'detalle', texto: datos })), acciones);
  }));
}

function boton(texto, alPulsar, clase = '') {
  const b = el('button', { clase: `boton ${clase}`.trim(), type: 'button', texto });
  b.addEventListener('click', alPulsar);
  return b;
}

/** Pinta el chat y, si se estaba mirando lo último, baja hasta el mensaje nuevo. */
function pintarChat() {
  const lista = $('chat');
  const alFinal = lista.scrollHeight - lista.scrollTop - lista.clientHeight < 40;
  lista.replaceChildren(...sala.mensajes.map((m) => {
    const hora = el('span', { clase: 'hora', texto: m.hora });
    if (m.tipo === 'chat') {
      return el('li', {}, hora, el('span', { clase: 'autor', texto: `${m.autor}: ` }), m.texto);
    }
    return el('li', { clase: 'aviso' }, hora, `· ${m.texto}`);
  }));
  if (alFinal) {
    lista.scrollTop = lista.scrollHeight;
  }
}

function pintarRetos() {
  $('retos').replaceChildren(...sala.retos.map((reto) => {
    const tarjeta = el('div', { clase: 'reto' }, el('p', {}, el('strong', { texto: `${reto.retador} te reta a una partida` }),
      el('br'), textoReto(reto)));
    const botones = el('div', { clase: 'botones' },
      boton('Rechazar', () => contestarReto(reto.retador, false)),
      boton('Aceptar', () => contestarReto(reto.retador, true), 'primario'));
    tarjeta.append(botones);
    return tarjeta;
  }));
}

function contestarReto(retador, acepta) {
  conexion.enviar(acepta ? 'CHALLENGE_ACCEPT' : 'CHALLENGE_DECLINE', retador);
  sala.quitarReto(retador);
  pintarRetos();
}

function pintarBusqueda() {
  const boton = $('btn-rapida');
  boton.textContent = sala.buscando ? 'Cancelar búsqueda' : 'Partida rápida';
  boton.classList.toggle('activo', sala.buscando);
}

/** Lee las opciones del formulario; si no valen, lo avisa y devuelve null. */
function opciones() {
  const resultado = leerOpciones({
    tamano: Number($('opc-tablero').value),
    color: $('opc-color').value,
    tiempo: Number($('opc-tiempo').value),
    ventaja: Number($('opc-ventaja').value),
    komi: $('opc-komi').value,
  });
  $('error-opciones').textContent = resultado.error ?? '';
  $('error-opciones').hidden = resultado.error === undefined;
  return resultado.campos ?? null;
}

function retarA(rival) {
  const campos = opciones();
  if (campos !== null && !conexion.enviar('CHALLENGE', rival, ...campos)) {
    sala.avisar('No hay conexión con el servidor.');
    pintarChat();
  }
}

function crearPartida() {
  const campos = opciones();
  if (campos !== null) {
    conexion.enviar('CREATE', ...campos);
  }
}

function partidaRapida() {
  if (sala.buscando) {
    conexion.enviar('QUICK_CANCEL');
    sala.setBuscando(false);
  } else {
    const campos = opciones();
    if (campos === null) {
      return;
    }
    // QUICK|tamaño|principal|byoyomi|periodos: sin el komi, el color ni la ventaja
    if (conexion.enviar('QUICK', campos[0], ...campos.slice(3, 6))) {
      sala.setBuscando(true);
    }
  }
  pintarBusqueda();
}

function enviarChat(evento) {
  evento.preventDefault();
  const texto = $('texto-chat').value.trim();
  if (texto !== '' && conexion.enviar('CHAT', texto)) {
    $('texto-chat').value = '';
  }
}

function abrirRanking() {
  const filas = sala.ranking;
  $('ranking-vacio').hidden = filas.length > 0;
  $('ranking-filas').replaceChildren(...filas.map((f, i) => el('tr', {},
    el('td', { texto: String(i + 1) }), el('td', { texto: f.nombre }), el('td', { texto: String(f.partidas) }),
    el('td', { texto: String(f.ganadas) }), el('td', { texto: String(f.elo) }))));
  if (!$('dialogo-ranking').open) {
    $('dialogo-ranking').showModal();
  }
}

async function salir() {
  if (await confirmar('Salir', '¿Quieres salir de la sala?', 'Salir', 'Quedarme')) {
    volverALaEntrada();
  }
}

// ---------------------------------------------------------------- Partida

function abrirPartida(inicio) {
  cerrarPartida();
  dejarDeEsperarLaVuelta();
  partida = new PartidaEnRed(inicio);
  $('partida-titulo').textContent = `Partida ${inicio.id} · ${inicio.negras} contra ${inicio.blancas}`;
  const tiempo = textoControl(controlTiempo(inicio.principalS, inicio.byoyomiS, inicio.periodos));
  const papel = partida.esJugador ? `juegas con ${nombreColor(partida.miColor)}` : 'estás mirando';
  $('partida-detalle').textContent = `${textoTablero(inicio.tamano, inicio.handicap)} · komi `
    + `${textoDecimal(inicio.komi)} · ${tiempo.toLowerCase()} · ${papel}`;
  $('texto-chat-partida').value = '';
  for (const color of [COLOR_NEGRA, COLOR_BLANCA]) {
    $(`jugador-${color}`).querySelector('.reloj').hidden = !partida.tieneReloj;
  }
  tablero.olvidarPuntero();
  mostrar('partida');
  pintarPartida();
  pintarChatPartida();
  temporizador = setInterval(() => {
    pintarRelojes();
    if (partida?.hayAusentes) {
      pintarJugadoresPartida();
    }
  }, REPINTAR_RELOJES_MS);
}

/** Deja de enseñar la partida (sin enviar nada al servidor). */
function cerrarPartida() {
  partida = null;
  senalada = null;
  clearInterval(temporizador);
  temporizador = null;
  document.title = TITULO;
}

function recibirEnPartida(mensaje) {
  const cambios = partida.aplicar(mensaje);
  if (cambios.includes('partida')) {
    if (senalada !== null && !partida.sePuedeJugarEn(senalada.x, senalada.y)) {
      senalada = null;   // ha cambiado la posición o ya no me toca
    }
    pintarPartida();
  } else if (cambios.includes('reloj')) {
    pintarRelojes();
  }
  if (cambios.includes('mensajes')) {
    pintarChatPartida();
  }
}

/** Repinta todo lo de la partida menos el chat. */
function pintarPartida() {
  pintarJugadoresPartida();
  pintarRelojes();
  $('partida-estado').textContent = partida.textoEstado();
  $('partida-aviso').textContent = partida.aviso || textoUltimaJugada();
  const recuento = partida.recuento();
  $('partida-puntos').hidden = recuento === null;
  if (recuento !== null) {
    const titulo = partida.terminada ? 'Resultado' : 'Puntuación provisional';
    $('partida-puntos').textContent = `${titulo}: negras ${textoDecimal(recuento.puntos.negras)}, `
      + `blancas ${textoDecimal(recuento.puntos.blancas)} (con ${textoDecimal(partida.partida.komi)} de komi).`;
  }
  pintarAcciones();
  pintarConfirmacion();
  pintarTablero();
  document.title = partida.miTurno ? `● Te toca · ${TITULO}` : TITULO;
}

function textoUltimaJugada() {
  const u = partida.partida.ultimaJugada;
  if (u === null || partida.terminada) {
    return '';
  }
  return `Última jugada: ${coordenada(partida.partida.tamano, u.x, u.y)} (${nombreColor(partida.partida.get(u.x, u.y))}).`;
}

function pintarJugadoresPartida() {
  for (const color of [COLOR_NEGRA, COLOR_BLANCA]) {
    const j = partida.jugador(color);
    const caja = $(`jugador-${color}`);
    caja.classList.toggle('turno', j.tieneElTurno);
    caja.classList.toggle('ausente', j.ausenteS !== null);
    caja.querySelector('.nombre').textContent = j.nombre + (j.esYo ? ' (tú)' : '');
    const detalle = [`${j.capturas} ${j.capturas === 1 ? 'captura' : 'capturas'}`];
    if (j.acepta) {
      detalle.push('✓ acepta');
    }
    if (j.ausenteS !== null) {
      detalle.push(`sin conexión: ${j.ausenteS} s`);
    }
    caja.querySelector('.detalle').textContent = detalle.join(' · ');
  }
}

function pintarRelojes() {
  if (partida === null || !partida.tieneReloj) {
    return;
  }
  for (const color of [COLOR_NEGRA, COLOR_BLANCA]) {
    const r = partida.relojDe(color);
    const caja = $(`jugador-${color}`).querySelector('.reloj');
    caja.querySelector('.tiempo').textContent = r.texto;
    caja.querySelector('.periodos').textContent = r.detalle;
    caja.classList.toggle('alarma', r.alarma);
    caja.classList.toggle('parado', !r.corre);
  }
}

function pintarAcciones() {
  const a = partida.acciones();
  $('btn-pasar').hidden = !partida.esJugador || partida.partida.fase !== FASE_JUGANDO;
  $('btn-pasar').disabled = !a.pasar;
  $('btn-deshacer').hidden = a.deshacer === null;
  $('btn-deshacer').disabled = a.deshacer === DESHACER.PEDIDO;
  $('btn-deshacer').textContent = { [DESHACER.PEDIR]: 'Deshacer', [DESHACER.PEDIDO]: 'Deshacer pedido…',
    [DESHACER.CONCEDER]: 'Permitir deshacer' }[a.deshacer] ?? 'Deshacer';
  $('btn-deshacer').classList.toggle('primario', a.deshacer === DESHACER.CONCEDER);
  $('btn-no-deshacer').hidden = a.deshacer !== DESHACER.CONCEDER;
  $('btn-aceptar').hidden = !a.reanudar;   // los dos se ven en el recuento; «Aceptar» se apaga al aceptar
  $('btn-aceptar').disabled = !a.aceptar;
  $('btn-reanudar').hidden = !a.reanudar;
  $('btn-revancha').hidden = a.revancha === null;
  $('btn-revancha').disabled = a.revancha === REVANCHA.PEDIDA;
  $('btn-revancha').textContent = { [REVANCHA.PEDIR]: 'Revancha', [REVANCHA.PEDIDA]: 'Revancha pedida…',
    [REVANCHA.ACEPTAR]: 'Aceptar la revancha' }[a.revancha] ?? 'Revancha';
  $('btn-rendirse').hidden = !a.rendirse;
  $('btn-volver').textContent = partida.esJugador && !partida.terminada ? '← Abandonar' : '← Sala';
}

function pintarConfirmacion() {
  $('confirmar-jugada').hidden = senalada === null;
  if (senalada !== null) {
    $('btn-jugar-aqui').textContent = `Jugar en ${coordenada(partida.partida.tamano, senalada.x, senalada.y)}`;
  }
}

function pintarTablero() {
  tablero.pintar({
    partida: partida.partida,
    recuento: partida.recuento(),
    sombra: (x, y) => (partida.sePuedeJugarEn(x, y) ? partida.miColor : null),
    senalada: senalada === null ? null : { ...senalada, color: partida.miColor },
    coordenadas: true,
  });
}

function pintarChatPartida() {
  const lista = $('chat-partida');
  const alFinal = lista.scrollHeight - lista.scrollTop - lista.clientHeight < 40;
  lista.replaceChildren(...partida.mensajes.map((m) => {
    const hora = el('span', { clase: 'hora', texto: m.hora });
    if (m.tipo === 'chat') {
      return el('li', {}, hora, el('span', { clase: 'autor', texto: `${m.autor}: ` }), m.texto);
    }
    return el('li', { clase: 'aviso' }, hora, `· ${m.texto}`);
  }));
  if (alFinal) {
    lista.scrollTop = lista.scrollHeight;
  }
}

/** Envía algo de la partida; si no hay conexión, lo dice. @returns {boolean} true si se ha enviado */
function enviarEnPartida(comando, ...campos) {
  if (conexion !== null && conexion.enviar(comando, ...campos)) {
    return true;
  }
  partida.setAviso('No hay conexión con el servidor: espera a que vuelva y repítelo.');
  pintarPartida();
  return false;
}

/** Se ha tocado una casilla del tablero (con el ratón, el dedo o el teclado). */
function alPulsarTablero(x, y, como) {
  if (partida === null) {
    return;
  }
  const accion = partida.queHacerEn(x, y);
  if (accion === null) {
    return;
  }
  if (accion.motivo !== undefined) {
    senalada = null;
    partida.setAviso(accion.motivo);
  } else if (accion.comando === 'MOVE' && como === COMO.DEDO) {
    // Con el dedo, primero se señala y luego se confirma: un toque de más no pone una piedra
    senalada = { x, y };
  } else {
    senalada = null;
    enviarEnPartida(accion.comando, ...accion.campos);
  }
  pintarPartida();
}

function jugarSenalada() {
  if (partida !== null && senalada !== null && partida.sePuedeJugarEn(senalada.x, senalada.y)) {
    enviarEnPartida('MOVE', senalada.x, senalada.y);
  }
  senalada = null;
  pintarPartida();
}

function cancelarSenalada() {
  if (senalada !== null) {
    senalada = null;
    pintarPartida();
  }
}

function pasar() {
  if (partida?.miTurno) {
    senalada = null;
    enviarEnPartida('PASS');
  }
}

function pulsarDeshacer() {
  const deshacer = partida?.acciones().deshacer;
  if ((deshacer === DESHACER.PEDIR || deshacer === DESHACER.CONCEDER) && enviarEnPartida('UNDO')) {
    partida.anotarDeshacer();
    pintarPartida();
  }
}

function noPermitirDeshacer() {
  if (partida?.acciones().deshacer === DESHACER.CONCEDER && enviarEnPartida('UNDO_DECLINE')) {
    partida.anotarRechazoDeshacer();
    pintarPartida();
  }
}

function pedirRevancha() {
  const revancha = partida?.acciones().revancha;
  if ((revancha === REVANCHA.PEDIR || revancha === REVANCHA.ACEPTAR) && enviarEnPartida('REMATCH')) {
    partida.anotarRevancha();
    pintarPartida();
  }
}

async function rendirse() {
  if (partida !== null && partida.acciones().rendirse
      && await confirmar('Rendirme', '¿Seguro que quieres abandonar la partida? La pierdes.', 'Rendirme', 'Seguir')
      && partida !== null) {
    enviarEnPartida('RESIGN');
  }
}

async function volverDeLaPartida() {
  if (partida === null) {
    return;
  }
  if (!partida.terminada) {
    if (partida.esJugador && !await confirmar('Volver a la sala',
      'La partida no ha terminado: si sales, la pierdes por abandono.', 'Salir y abandonar', 'Seguir jugando')) {
      return;
    }
    conexion?.enviar('LEAVE');
  }
  cerrarPartida();
  mostrar('sala');
  pintarChat();
  conexion?.enviar('STATS');   // por si la partida ha cambiado las estadísticas
}

function enviarChatPartida(evento) {
  evento.preventDefault();
  const texto = $('texto-chat-partida').value.trim();
  if (texto !== '' && partida !== null && enviarEnPartida('CHAT', texto)) {
    $('texto-chat-partida').value = '';
  }
}

// ---------------------------------------------------------------- Arranque

function rellenarOpciones() {
  const opcion = (valor, texto) => el('option', { value: String(valor), texto });
  $('opc-tablero').replaceChildren(...TAMANOS.map((t) => opcion(t, `${t} x ${t}`)));
  $('opc-color').replaceChildren(...COLORES.map((c) => opcion(c.valor, c.texto)));
  $('opc-tiempo').replaceChildren(...TIEMPOS.map((t, i) => opcion(i, t.descripcion)));
  $('opc-ventaja').replaceChildren(...VENTAJAS.map((v) => opcion(v, v === 0 ? 'Sin ventaja' : `${v} piedras`)));
  $('opc-komi').value = String(KOMI_POR_DEFECTO).replace('.', ',');
}

function arrancar() {
  rellenarOpciones();
  $('nombre').value = leerGuardado(CLAVE_NOMBRE);
  $('form-entrada').addEventListener('submit', entrar);
  $('form-chat').addEventListener('submit', enviarChat);
  $('form-opciones').addEventListener('submit', (e) => e.preventDefault());
  $('opc-ventaja').addEventListener('change', () => {
    $('opc-komi').value = String(komiPara(Number($('opc-ventaja').value))).replace('.', ',');
  });
  $('btn-crear').addEventListener('click', crearPartida);
  $('btn-rapida').addEventListener('click', partidaRapida);
  $('btn-ranking').addEventListener('click', () => conexion.enviar('RANKING'));
  $('btn-salir').addEventListener('click', salir);
  $('btn-rendirse').addEventListener('click', rendirse);
  $('btn-volver').addEventListener('click', volverDeLaPartida);
  $('btn-pasar').addEventListener('click', pasar);
  $('btn-deshacer').addEventListener('click', pulsarDeshacer);
  $('btn-no-deshacer').addEventListener('click', noPermitirDeshacer);
  $('btn-aceptar').addEventListener('click', () => enviarEnPartida('ACCEPT'));
  $('btn-reanudar').addEventListener('click', () => enviarEnPartida('RESUME'));
  $('btn-revancha').addEventListener('click', pedirRevancha);
  $('btn-jugar-aqui').addEventListener('click', jugarSenalada);
  $('btn-cancelar-jugada').addEventListener('click', cancelarSenalada);
  $('form-chat-partida').addEventListener('submit', enviarChatPartida);
  tablero = new Tablero($('tablero'), { alPulsar: alPulsarTablero, alCancelar: cancelarSenalada });
  // Un móvil con la pantalla apagada deja la conexión muerta sin avisar: al volver, se comprueba
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      conexion?.comprobar();
    }
  });
  window.addEventListener('online', () => conexion?.comprobar());
  window.addEventListener('pageshow', (e) => {
    if (e.persisted) {
      conexion?.comprobar();
    }
  });
  if ($('nombre').value !== '') {
    $('contrasena').focus();
  } else {
    $('nombre').focus();
  }
}

arrancar();

// PWA: el service worker deja que la página arranque sin conexión (solo se registra con HTTPS o en localhost).
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(() => {
    // Sin service worker la web funciona igual, solo que no se puede instalar.
  });
}
