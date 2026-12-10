export const GAME_URL = (process.env.EXPO_PUBLIC_GAME_URL || 'http://localhost:3000').replace(/\/+$/, '') + '/';
export const GAME_ID = 'spellscast';

export type RoomAddress = { code: string; baseUrl: string };

export function isLanHost(host: string): boolean {
  const bytes = host.split('.');
  if (bytes.length !== 4 || bytes.some(n => !/^\d{1,3}$/.test(n) || Number(n) > 255)) return false;
  const [a, b] = bytes.map(Number);
  return a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168);
}

export function manualServerAddress(input: string): string {
  const value = input.trim();
  if (!value) throw new Error('Enter the server address shown on the game screen.');
  try {
    const bare = !value.includes('://');
    const url = new URL(bare ? 'http://' + value : value);
    const local = isLanHost(url.hostname) || ['localhost', '127.0.0.1'].includes(url.hostname);
    if ((!local || url.protocol !== 'http:') && url.protocol !== 'https:') throw new Error();
    if (url.username || url.password || url.search || url.hash) throw new Error();
    if (bare && local && !value.split('/')[0].includes(':')) url.port = '3000';
    if (url.pathname.endsWith('/index.html')) return new URL('./', url).href;
    return url.href.replace(/\/+$/, '') + '/';
  } catch {
    throw new Error('Use the Wi-Fi address on the game screen, including its port, or the HTTPS game address.');
  }
}

export function roomAddress(input: string, defaultBase = GAME_URL): RoomAddress {
  const value = input.trim();
  if (/^\d{6}$/.test(value)) return { code: value, baseUrl: defaultBase };
  try {
    const url = new URL(value);
    const controller = new URL('play.html', GAME_URL);
    const official = url.origin === controller.origin && url.pathname === controller.pathname;
    const native = url.protocol === 'spellscast:' && url.hostname === 'join' && ['','/'].includes(url.pathname);
    const gamePage = url.pathname === '/play.html' && (url.protocol === 'https:' ||
      (url.protocol === 'http:' && (isLanHost(url.hostname) || ['localhost', '127.0.0.1'].includes(url.hostname))));
    if ((!official && !native && !gamePage) || url.username || url.password || url.hash || url.searchParams.getAll('room').length !== 1) throw new Error();
    const room = url.searchParams.get('room') || '';
    if (/^\d{6}$/.test(room)) return { code: room, baseUrl: native ? defaultBase : new URL('./', url).href };
  } catch {}
  throw new Error('Scan the QR on the SpellsCast big screen, or enter its six-digit room code.');
}

export function parseRoom(input: string): string {
  return roomAddress(input).code;
}

export type Point = { x: number; y: number; vx?: number; vy?: number; cast?: boolean };
export type Hud = { lastCast?: number; score?: number; best?: number; lives?: number; combo?: number; spell?: string; castOk?: boolean | null; status?: string;
  mode?: string; timeLeft?: number; rank?: number | null; rankCount?: number; wizardNumber?: number; result?: string; matchReady?: boolean; playerCount?: number; capacity?: number };
