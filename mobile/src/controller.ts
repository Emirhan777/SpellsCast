import { createController } from '../../game/net.js';
import { roomAddress, type RoomAddress, type Hud, type Point } from './protocol';

export type Controller = {
  send: (sample: Point) => void;
  command: (type: 'start' | 'center' | 'invite') => void;
  destroy: () => void;
};
type Callbacks = { onHud: (hud: Hud) => void; onStatus: (status: string) => void; onClosed: (reason: string) => void };

export async function joinRoom(input: string | RoomAddress, callbacks: Callbacks, signal: AbortSignal): Promise<Controller> {
  const { code, baseUrl } = typeof input === 'string' ? roomAddress(input) : input;
  const client = await createController(code, callbacks, baseUrl, signal);
  return { send: client.sendBlade, command: client.sendCmd, destroy: client.destroy };
}
