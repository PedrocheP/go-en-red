// Prueba provisional del WebSocket (Fase 12): abre /ws en este mismo servidor, saluda, hace un
// PING y enseña lo que contesta. Sirve para comprobar la conexión a través de Tailscale Funnel.
// La sustituirá el cliente web de verdad (conexion.js).

const VERSION_PROTOCOLO = 2;   // Protocol.VERSION del servidor

const estado = document.getElementById('estado');
const lista = document.getElementById('mensajes');
const boton = document.getElementById('reconectar');

/** Añade una línea a la lista. Con textContent, nunca innerHTML: lo que llega de la red es texto. */
function apuntar(texto) {
  const li = document.createElement('li');
  li.textContent = texto;
  lista.append(li);
}

function conectar() {
  lista.replaceChildren();
  boton.hidden = true;
  const url = (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws';
  estado.textContent = `Conectando con ${url}…`;
  const inicio = performance.now();
  let pingEnviado = 0;
  const ws = new WebSocket(url);

  ws.addEventListener('open', () => {
    estado.textContent = `Conectado con ${url} en ${Math.round(performance.now() - inicio)} ms.`;
    apuntar(`→ HELLO|${VERSION_PROTOCOLO}`);
    ws.send(`HELLO|${VERSION_PROTOCOLO}`);
  });
  ws.addEventListener('message', (e) => {
    apuntar(`← ${e.data}`);
    if (e.data.startsWith('HELLO|')) {
      pingEnviado = performance.now();
      apuntar('→ PING');
      ws.send('PING');
    } else if (e.data === 'PONG' && pingEnviado) {
      apuntar(`Ida y vuelta: ${Math.round(performance.now() - pingEnviado)} ms. Todo bien.`);
      apuntar('→ BYE');
      ws.send('BYE');
    }
  });
  ws.addEventListener('error', () => apuntar('Error en la conexión.'));
  ws.addEventListener('close', (e) => {
    const motivo = e.reason ? `: ${e.reason}` : '';
    estado.textContent += ` Conexión cerrada (código ${e.code}${motivo}).`;
    boton.hidden = false;
  });
}

boton.addEventListener('click', conectar);
conectar();
