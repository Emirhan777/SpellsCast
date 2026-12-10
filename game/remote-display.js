// Render the latest server state. This screen never recognizes a competitive cast,
// advances the match clock, removes a target or awards points.
import { BLADE_COLORS, createBlade } from './blade.js';
import { sound } from './audio.js';
import { SPELLS, drawGlyph } from './spells.js';
import { TARGETS, drawTarget } from './targets.js';

export function createRemoteDisplay(canvas, { onHud, command }) {
  const ctx = canvas.getContext('2d'), blades = new Map();
  const effects = new Map();
  let frame, before = performance.now(), lastHud = '', raf;
  function accept(next) {
    const hud = next.hud;
    if (hud.status !== 'playing') effects.clear();
    for (const wizard of hud.wizards) {
      if (!wizard.spell || wizard.lastCast <= (frame?.hud.castNumber ?? hud.castNumber)) continue;
      const wand = next.wands.find(w => w.pid === wizard.pid);
      const label = hud.mode === 'duel' ? 'W' + (wizard.slot + 1) + ' · ' : '';
      effects.set(wizard.pid, { x: wand.x, y: wand.y, color: BLADE_COLORS[wizard.slot].glow,
        text: label + wizard.spell + (wizard.castOk ? ' ✓' : ' · miss'), at: performance.now() });
      if (wizard.castOk) sound.castBolt(wizard.spell.toLowerCase());
    }
    if (hud.status === 'over' && frame?.hud.status !== 'over') sound.gameOver();
    if (next.countdown && next.countdown !== frame?.countdown) sound.countdown(Math.min(3,next.countdown));
    frame=next;
    for (const w of next.wands) {
      if (!blades.has(w.pid)) blades.set(w.pid, createBlade(w.slot, {}, BLADE_COLORS[w.slot].glow));
      blades.get(w.pid).feedDirect(w.x,w.y,w.cast);
    }
    for (const pid of blades.keys()) if (!next.wands.some(w=>w.pid===pid)) blades.delete(pid);
    const signature=JSON.stringify(hud);
    if(signature!==lastHud) { lastHud=signature; onHud(hud); }
  }
  function paint(now) {
    raf=requestAnimationFrame(paint);
    const w=canvas.clientWidth, h=canvas.clientHeight, scale=Math.min(devicePixelRatio || 1,2);
    if(canvas.width!==Math.round(w*scale) || canvas.height!==Math.round(h*scale)) {
      canvas.width=Math.round(w*scale); canvas.height=Math.round(h*scale);
    }
    ctx.setTransform(scale,0,0,scale,0,0);
    ctx.fillStyle='#100d20'; ctx.fillRect(0,0,w,h);
    if(!frame) return;
    for(const t of frame.targets) {
      const kind=TARGETS.find(k=>k.spell===t.spell);
      const rune=SPELLS.find(s=>s.id===t.spell);
      const r=h*.072*kind.radius;
      drawTarget(ctx,kind,t.x*w,t.y*h,r,0);
      drawGlyph(ctx,rune,t.x*w,t.y*h-r*1.62,r*1.15);
    }
    for(const blade of blades.values()) {
      blade.step(Math.min(.05,(now-before)/1000),now);
      blade.takeStroke();
      blade.draw(ctx,w,h,now);
      if (frame.hud.mode === 'duel') {
        ctx.font = 'bold ' + Math.max(13, Math.round(h * .021)) + 'px system-ui';
        ctx.textAlign = 'left';
        ctx.fillStyle = blade.colors.glow;
        const p = blade.position;
        ctx.fillText('W' + (blade.slot + 1), Math.min(w - 36, p.x*w + 10), Math.max(18, p.y*h - 9));
      }
    }
    before=now;
    ctx.textAlign='center'; ctx.fillStyle='#fff';
    if(frame.countdown || frame.hud.status==='over') {
      ctx.font='bold '+Math.round(h*.09)+'px system-ui';
      ctx.fillText(frame.countdown ? Math.min(frame.countdown,3) : frame.hud.result,w/2,h*.38,w*.85);
    } else if(frame.hud.status==='playing') {
      ctx.font='bold '+Math.round(h*.034)+'px system-ui';
      for (const [pid, effect] of effects) {
        if (now - effect.at >= 850) { effects.delete(pid); continue; }
        ctx.fillStyle = effect.color;
        ctx.fillText(effect.text,Math.max(w*.12,Math.min(w*.88,effect.x*w)),Math.max(h*.12,effect.y*h-35));
      }
    }
  }
  raf=requestAnimationFrame(paint);
  return { accept, sound, get state(){return frame?.hud.status ?? 'lobby';},
    get playerCount(){return blades.size;}, start(){command({type:'start'});},
    configureMatch(mode,duration){command({type:'configure',mode,duration});},
    toggleMute(){sound.toggleMute();}, destroy(){cancelAnimationFrame(raf);} };
}
