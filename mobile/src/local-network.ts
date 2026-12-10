import { PermissionsAndroid, Platform } from 'react-native';
import { isLanHost } from './protocol';

export async function allowRoomNetwork(baseUrl: string) {
  if (Platform.OS !== 'android' || Number(Platform.Version) < 37 || !isLanHost(new URL(baseUrl).hostname)) return;
  const permission = PermissionsAndroid.PERMISSIONS.ACCESS_LOCAL_NETWORK;
  if (await PermissionsAndroid.check(permission)) return;
  if (await PermissionsAndroid.request(permission) !== PermissionsAndroid.RESULTS.GRANTED) {
    throw new Error('Allow local network access in Android Settings so your wand can reach the game screen.');
  }
}
