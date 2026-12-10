// Shared WebSocket client for the big screen, browser wand and Expo controller.
import { createWandSender } from './wand-stream.js';
import { controllerHud } from './match.js';

function connect(url, receive, closed, signal) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(url);
    let ready = false, disposed = false;
    const send = data => { if (ws.readyState === 1) ws.send(JSON.stringify(data)); };
    const destroy = () => {
      disposed = true;
      clearTimeout(timer);
      signal?.removeEventListener('abort', destroy);
      ws.close();
      if (!ready) reject(new Error('Connection cancelled.'));
    };
    const timer = setTimeout(() => { reject(new Error('Java server did not respond.')); destroy(); }, 12000);
    signal?.addEventListener('abort', destroy, { once: true });
    if (signal?.aborted) { destroy(); return; }
    ws.onmessage = event => {
      if (disposed) return;
      const m = JSON.parse(event.data);
      if (m.type === 'welcome' && !ready) {
        ready = true; clearTimeout(timer); resolve({ ...m, send, destroy });
      } else receive(m);
    };
    ws.onerror = () => { if (!ready) reject(new Error('Could not reach the SpellsCast Java server.')); };
    ws.onclose = event => {
      clearTimeout(timer);
      signal?.removeEventListener('abort', destroy);
      const reason = event.reason || 'Connection to the Java server closed. Rejoin the room.';
      if (!ready) reject(new Error(reason)); else if (!disposed) closed?.(reason);
    };
  });
}

function socketUrl(base, code, role) {
  const url = new URL('ws/' + code + '/' + role, base);
  url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
  return url;
}

export async function createController(code, { onHud, onStatus, onClosed }, base = globalThis.location?.href, signal) {
  if (!/^\d{6}$/.test(code)) throw new Error('Enter the six-digit room code.');
  let session, status;
  session = await connect(socketUrl(base, code, 'player').href, m => {
    if (m.type !== 'hud') return;
    const hud = controllerHud(m.hud, session.pid, session.slot);
    const own = m.hud.wizards.find(w => w.pid === session.pid);
    onHud?.({ ...hud, spell: own?.spell || '', castOk: own?.castOk, lastCast: own?.lastCast });
    if (status !== m.hud.status) { status = m.hud.status; onStatus?.(status); }
  }, onClosed, signal);
  const sender = createWandSender(sample => session.send({ type: 'input', ...sample }));
  return { pid: session.pid, slot: session.slot, sendBlade: sample => sender.send(sample),
    sendCmd: type => session.send({ type }), destroy() { sender.destroy(); session.destroy(); } };
}

export async function createHost({ launch, onFrame, onClosed }) {
  // Each display tab can resume its room after a refresh.
  const key = 'spellscast.java.display';
  const saved = sessionStorage.getItem(key);
  let ticket = launch ? {code: launch.code, key: launch.token} : saved ? JSON.parse(saved) : null;
  async function open() {
    const url = socketUrl(location.href, ticket.code, 'display');
    url.searchParams.set('key',ticket.key);
    return connect(url.href, m => { if (m.type === 'frame') onFrame(m.frame); }, onClosed);
  }
  let session;
  if (ticket) {
    try { session = await open(); }
    catch (e) { if (launch) throw e; sessionStorage.removeItem(key); }
  }
  if (!session) {
    const response = await fetch(new URL('api/rooms',location.href), {method:'POST'});
    if (!response.ok) throw new Error('Open this page from the running Java server.');
    ticket = await response.json();
    session = await open();
  }
  sessionStorage.setItem(key,JSON.stringify({code:ticket.code,key:session.resumeKey}));
  return { code: ticket.code, joinUrl: new URL('play.html?room='+ticket.code,location.href).href,
    send: session.send, destroy: session.destroy };
}
