import { AppState, AppStateStatus } from 'react-native';
import { syncPendingMutations } from './queue';

export const SYNC_INTERVAL_MS = 30_000;

/**
 * Sends waiting writes without anyone tapping: when the app starts, whenever it comes back to the front, and every 30 seconds
 * while it is open. A run with nothing waiting costs one local query. Returns the way to stop.
 */
export function startAutoSync(run: () => Promise<unknown> = syncPendingMutations): () => void {
  const go = () => {
    void run().catch(() => undefined);
  };
  go();
  const timer = setInterval(go, SYNC_INTERVAL_MS);
  const sub = AppState.addEventListener('change', (s: AppStateStatus) => {
    if (s === 'active') go();
  });
  return () => {
    clearInterval(timer);
    sub.remove();
  };
}
