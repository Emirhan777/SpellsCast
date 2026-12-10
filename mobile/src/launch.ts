import { GAME_URL } from './protocol';
import { LAUNCH_TTL_MS } from '../../game/launch';

export type Launch = { code: string; url: string; expiresAt: number; watch: (ready: () => void, failed: (message: string) => void) => () => void; cancel: () => Promise<void> };

export async function reserveScreen(signal: AbortSignal, server = GAME_URL): Promise<Launch> {
  const response = await fetch(new URL('api/rooms', server).href, { method: 'POST', signal });
  if (!response.ok) throw new Error('Could not reserve a room on the Java server.');
  const {code, key} = await response.json();
  const statusUrl = new URL('api/rooms/' + code + '/screen', server).href;
  const headers = { Authorization: key };
  return {
    code, expiresAt: Date.now() + LAUNCH_TTL_MS, url: server + '#launch=' + code + '.' + key,
    async cancel() { await fetch(statusUrl, { method: 'DELETE', headers }); },
    watch(ready, failed) {
      const stop = new AbortController();
      let timer: ReturnType<typeof setTimeout>;
      async function poll() {
        try {
          const r = await fetch(statusUrl, { headers, signal: stop.signal });
          if (!r.ok) throw new Error('The game link has closed.');
          const state = await r.json();
          if (stop.signal.aborted) return;
          if (state.opened) ready();
          else timer = setTimeout(poll, 1000);
        } catch (e) { if (!stop.signal.aborted) failed((e as Error).message); }
      }
      void poll();
      return () => { stop.abort(); clearTimeout(timer); };
    },
  };
}
