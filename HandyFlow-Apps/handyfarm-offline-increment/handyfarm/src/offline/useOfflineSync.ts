import { useCallback, useEffect, useState } from 'react';
import { getPendingCount, getRefusedCount, onQueueChange, syncPendingMutations, SyncResult } from './queue';

export function useOfflineSync() {
  const [pendingCount, setPendingCount] = useState<number | null>(null);
  const [refusedCount, setRefusedCount] = useState<number>(0);
  const [isSyncing, setIsSyncing] = useState(false);

  const refresh = useCallback(async () => {
    setPendingCount(await getPendingCount());
    setRefusedCount(await getRefusedCount());
  }, []);

  useEffect(() => {
    void refresh();
    return onQueueChange(() => void refresh());
  }, [refresh]);

  const syncNow = useCallback(async (): Promise<SyncResult> => {
    setIsSyncing(true);
    try {
      const result = await syncPendingMutations();
      await refresh();
      return result;
    } finally {
      setIsSyncing(false);
    }
  }, [refresh]);

  return { pendingCount, refusedCount, isSyncing, refresh, syncNow };
}
