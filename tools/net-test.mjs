// Integration against a running Java server: real controllers, sockets and clock.
import assert from 'node:assert/strict';
import { setTimeout as wait } from 'node:timers/promises';
import { createController } from '../game/net.js';
import { SPELLS } from '../game/spells.js';
const base = new URL(process.env.GAME_URL || 'http://localhost:3000/');
const ticket = await (await fetch(new URL('api/rooms',base),{method:'POST'})).json();
const url = new URL('ws/'+ticket.code+'/display',base);
url.protocol=base.protocol==='https:'?'wss:':'ws:';
url.searchParams.set('key',ticket.key);
const screen=new WebSocket(url);
const clients=[];
let frame;
screen.onmessage=e=>{ const msg=JSON.parse(e.data); if(msg.frame) frame=msg.frame; };
async function until(predicate) {
  for(let i=0;i<200;i++) { if(predicate()) return; await wait(40); }
  throw new Error('Timed out waiting for a server update');
}
try {
  await until(()=>frame);
  const count = 10;
  assert.equal(frame.hud.capacity, count);
  const scores = Array(count).fill(null);
  const callbacks = i => ({ onHud: hud => scores[i] = hud, onStatus() {}, onClosed() {} });
  const seats = Array.from({ length: count }, (_, i) => i);
  clients.push(...await Promise.all(seats.map(i => createController(ticket.code, callbacks(i), base.href))));
  assert.deepEqual(clients.map(c => c.slot).sort((a, b) => a - b), seats);
  await assert.rejects(createController(ticket.code, callbacks(count), base.href), /Room full/);
  clients[0].sendCmd('start');
  await until(()=>frame.hud.status==='playing' && frame.targets.length);
  const glyph=SPELLS.find(s=>s.id===frame.targets[0].spell).glyph;
  // Submit the same rune from all ten independent sockets, ending together.
  for(let n=1;n<glyph.length;n++) {
    const [x,y]=glyph[n-1], [toX,toY]=glyph[n];
    const steps=Math.max(1,Math.ceil(Math.hypot(toX-x,toY-y)*10));
    for(let j=0;j<steps;j++) {
      for(const c of clients) c.sendBlade({x:x+(toX-x)*j/steps,y:y+(toY-y)*j/steps,cast:true});
      await wait(20);
    }
  }
  const [x,y]=glyph.at(-1);
  for(const c of clients) { c.sendBlade({x,y,cast:true}); c.sendBlade({x,y,cast:false}); }
  await until(() => frame.hud.castNumber === count && scores.every(h => h?.castNumber === count));
  assert.equal(frame.hud.score, 1);
  assert.equal(scores.filter(h => h.score === 1 && h.castOk && h.rank === 1).length, 1);
  assert.equal(scores.filter(h => h.score === 0 && h.castOk === false && h.rank === 2).length, 9);
  const departed = clients.pop();
  departed.destroy();
  await until(() => frame.hud.status === 'playing' && frame.hud.playerCount === 9);
  const replacement = await createController(ticket.code, callbacks(9), base.href);
  clients.push(replacement);
  assert.equal(replacement.slot, departed.slot);
  await until(() => frame.hud.playerCount === 10 && scores[9]?.wizardNumber === replacement.slot + 1 && scores[9]?.lastCast === 0);
  assert.equal(scores[9].score, 0);
  while (clients.length > 1) clients.pop().destroy();
  await until(() => frame.hud.status === 'lobby' && frame.hud.playerCount === 1);
  console.log('PASS ten Java WebSocket controllers: admission, overflow rejection, contested casts, standings, live replacement and disconnect.');
} finally { for(const c of clients)c.destroy(); screen.close(); }
