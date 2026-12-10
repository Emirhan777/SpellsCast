import assert from 'node:assert/strict';
import { test } from 'node:test';
import { manualServerAddress, parseRoom, roomAddress, GAME_URL } from '../src/protocol';
import { controllerHud } from '../../game/match.js';
import { createTracker } from '../../game/tilt.js';
import { SPELLS, recognize } from '../../game/spells.js';
import { createBlade } from '../../game/blade.js';
import { playerInvite } from '../../game/invite.js';

test('desktop QR, manual code and native deep links identify the same room', () => {
 for (const input of ['123456',' 123456 ', GAME_URL + "play.html?room=123456", 'spellscast://join?room=123456']) assert.equal(parseRoom(input),'123456');
});
test('unrelated QR codes and ambiguous or invalid room IDs are rejected', () => {
 for (const input of ['', '12345','1234567','abcdef','https://example.com/?room=123456','https://emirhan777.github.io.evil.example/SpellsCast/play.html?room=123456','https://emirhan777.github.io/SpellsCast/play.html?room=123456&room=654321','spellscast://other?room=123456']) assert.throws(()=>parseRoom(input));
});
test('manual joins use the typed server and keep the selected port', () => {
  for (const address of ['172.20.10.2', '172.20.10.2:3000', 'http://172.20.10.2:3000/index.html']) {
    assert.deepEqual(roomAddress('012345', manualServerAddress(address)), {code: '012345', baseUrl: 'http://172.20.10.2:3000/'});
  }
  assert.equal(manualServerAddress('10.0.0.2:80'), 'http://10.0.0.2/');
  assert.equal(manualServerAddress('https://game.example:8443/'), 'https://game.example:8443/');
  for (const input of ['', 'http://game.example/', 'http://u@172.20.10.2', 'file:///tmp', 'ws://192.168.10.1']) {
    assert.throws(() => manualServerAddress(input));
  }
});
test('a scanned Java room uses the server printed in that QR, including a different classroom network', () => {
 for (const baseUrl of ['http://10.20.0.8:3000/', 'http://172.19.3.9:8000/', 'http://192.168.44.3:3000/', 'https://game.example.org/']) {
   assert.deepEqual(roomAddress(baseUrl + 'play.html?room=000123'), { code: '000123', baseUrl });
   assert.deepEqual(roomAddress('000123', baseUrl), { code: '000123', baseUrl });
 }
 for (const base of ['http://public.example/', 'http://192.168.1.5.example/', 'http://172.32.0.1/', 'http://user@10.0.0.2/']) {
   assert.throws(() => roomAddress(base + 'play.html?room=000123'));
 }
});
test('player invites preserve the room across browser and app without forwarding screen launch tokens', () => {
 const invite = playerInvite('012345', GAME_URL);
 assert.equal(invite.url, GAME_URL + "play.html?room=012345");
 assert.equal(parseRoom(invite.url), '012345');
 const local = playerInvite('012345', 'http://localhost:3000/index.html?mouse=1#launch=secret');
 assert.equal(local.url, 'http://localhost:3000/play.html?room=012345');
 assert.equal(parseRoom(local.url), '012345');
 for (const invalid of ['', '12345', '1234567', '123456&room=654321']) assert.throws(() => playerInvite(invalid));
});
test('ten controllers see their own wizard number, score and shared rank for ties', () => {
 const wizards = Array.from({length:10}, (_,slot) => ({pid:String(slot), slot, score:slot >= 8 ? 5 : 0}));
 for (const wizard of wizards) {
   const hud = controllerHud({mode:'duel',wizards},wizard.pid,wizard.slot);
   assert.equal(hud.wizardNumber, wizard.slot + 1);
   assert.equal(hud.score, wizard.score);
   assert.equal(hud.rank, wizard.score ? 1 : 3);
   assert.equal(hud.rankCount, 10);
 }
});
test('native radians map to centered motion, correct directions and seamless yaw wrap', () => {
 const native = (yaw:number,pitch:number) => tracker.push(yaw*180/Math.PI,pitch*180/Math.PI)!;
 const tracker=createTracker();
 assert.deepEqual(native(3.13,.6),{x:.5,y:.5,vx:0,vy:0});
 const wrapped=native(-3.13,.6); assert.ok(Math.abs(wrapped.x-.5)<.02);
 tracker.center(); native(0,.6);
 assert.ok(native(.1,.6).x<.5); assert.ok(native(0,.7).y<.5);
 tracker.center(); assert.equal(native(.9,.8).x,.5);
});
test('practice uses the real recognizer and accepts all four spell shapes', () => {
 for (const spell of SPELLS) {
  const stroke: number[][] = [];
  for (let i=1;i<spell.glyph.length;i++) {
   const a=spell.glyph[i-1], b=spell.glyph[i];
   for(let j=0;j<10;j++) stroke.push([a[0]+(b[0]-a[0])*j/10,a[1]+(b[1]-a[1])*j/10]);
  }
  stroke.push(spell.glyph[spell.glyph.length-1]);
  assert.equal(recognize(stroke).spell?.id,spell.id);
 }
 assert.equal(recognize([[.5,.5],[.5001,.5001]]).spell,null);
});

test('touch casts start at the finger, regardless of the previous wand position', () => {
 for (const direct of [false, true]) {
  const blade = createBlade();
  const feed = (x: number, y: number, cast: boolean) => direct ? blade.feedDirect(x, y, cast) : blade.feed({x, y, cast});
  feed(.9, .9, false);
  blade.step(.016);
  const path = [[.22, .12], [.5, .88], [.78, .12]];
  feed(path[0][0], path[0][1], true);
  assert.deepEqual(blade.castPath![0], {x: .22, y: .12});
  for (let i = 1; i < path.length; i++) {
   const [ax, ay] = path[i - 1], [bx, by] = path[i];
   for (let j = 1; j <= 25; j++) {
    feed(ax + (bx - ax) * j / 25, ay + (by - ay) * j / 25, true);
    blade.step(.032);
   }
  }
  feed(.78, .12, false);
  assert.equal(recognize(blade.takeStroke()!.map((p: {x: number; y: number}) => [p.x, p.y])).spell?.id, 'expel');
 }
});
