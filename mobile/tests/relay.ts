import assert from 'node:assert/strict';
import { setTimeout as wait } from 'node:timers/promises';
import { joinRoom, type Controller } from '../src/controller';
import { reserveScreen } from '../src/launch';
import type { Hud } from '../src/protocol';

async function main() {
  const ticket = await reserveScreen(new AbortController().signal);
  const url = new URL(ticket.url);
  const key = url.hash.split('.')[1];
  const socketUrl = new URL('ws/'+ticket.code+'/display?key='+key,url);
  socketUrl.protocol=url.protocol === 'https:'?'wss:':'ws:';
  const screen = new WebSocket(socketUrl.href);
  const players: Controller[] = [];
  let ready=false, hud: Hud={};
  const off=ticket.watch(()=>{ready=true;},err=>{throw new Error(err);});
  try {
    for(let i=0;i<50 && !ready;i++) await wait(100);
    assert.ok(ready);
    const callbacks={onHud:(h:Hud)=>{hud=h;},onStatus(){},onClosed(){}};
    for (let i=0;i<10;i++) players.push(await joinRoom(ticket.code,callbacks,new AbortController().signal));
    await assert.rejects(joinRoom(ticket.code,callbacks,new AbortController().signal),/Room full/);
    players[0].command('start');
    for(let i=0;i<50 && hud.status!=='countdown';i++) await wait(50);
    assert.equal(hud.status,'countdown');
    assert.equal(hud.playerCount,10);
    assert.equal(hud.capacity,10);
    console.log('PASS native controller pairing, capacity and match command against Java.');
  } finally {off();for(const p of players)p.destroy();screen.close();await ticket.cancel();}
}
main().catch(error=>{console.error(error);process.exitCode=1;});
