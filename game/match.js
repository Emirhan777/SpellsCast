export const DUEL_DURATIONS = [60, 90, 120, 180];
export const DEFAULT_DUEL_SECONDS = 90;

export function duelResult(players) {
  if (players[0].score === players[1].score) return { winnerSlot: -1, result: 'Draw!' };
  const winner = players[0].score > players[1].score ? players[0] : players[1];
  return { winnerSlot: winner.slot, result: `Wizard ${winner.slot + 1} wins!` };
}

export function controllerHud(hud, pid, slot) {
  if (hud.mode !== 'duel') return hud;
  const players = Object.values(hud.wizards || {});
  const own = players.find(p => p.pid === pid);
  const score = own?.score ?? 0;
  const standings = hud.status === 'over' && hud.finalStandings?.length ? hud.finalStandings : players;
  const rank = standings.some(p => p.pid === pid) ? 1 + standings.filter(p => p.score > score).length : null;
  return { ...hud, score, rank, rankCount: standings.length,
    wizardNumber: slot + 1,
    spell: hud.castPid === pid ? hud.spell : '',
    castOk: hud.castPid === pid ? hud.castOk : null };
}
