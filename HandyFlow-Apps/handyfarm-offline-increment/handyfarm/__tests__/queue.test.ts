import { ApiError } from '../src/api/client';
import { discardRefused, retryRefused, enqueueMutation, getPendingCount, getRefusedCount, QueueStore, PendingMutationRow, syncPendingMutations, Sender } from '../src/offline/queue';

jest.mock('expo-sqlite', () => ({}));
jest.mock('expo-secure-store', () => ({ getItemAsync: jest.fn() }));

function memoryStore(): QueueStore & { rows: Map<string, PendingMutationRow> } {
  const rows = new Map<string, PendingMutationRow>();
  let order = 0;
  const seq = new Map<string, number>();
  return {
    rows,
    async add(r) { rows.set(r.id, { ...r }); seq.set(r.id, order++); },
    async list(statuses) { return [...rows.values()].filter((r) => statuses.includes(r.status)).sort((a, b) => seq.get(a.id)! - seq.get(b.id)!); },
    async update(id, patch) { rows.set(id, { ...rows.get(id)!, ...patch }); },
    async remove(id) { rows.delete(id); },
  };
}

const add = (store: QueueStore, label: string, key?: string) =>
  enqueueMutation({ method: 'POST', url: `/agriculture/animals/${label}/weight-records`, body: { weightKg: 1 }, entityLabel: label, idempotencyKey: key }, store);

describe('a write waiting in the queue', () => {
  it('keeps the key its live attempt used, so the server can tell it is the same write', async () => {
    const store = memoryStore();
    const id = await add(store, 'a', 'key-from-first-try');
    expect(store.rows.get(id)!.idempotency_key).toBe('key-from-first-try');
  });

  it('gets a stable key of its own if none was given', async () => {
    const store = memoryStore();
    const id = await add(store, 'a');
    expect(store.rows.get(id)!.idempotency_key).toBe(id);
  });

  it('is sent with that same key on every replay', async () => {
    const store = memoryStore();
    await add(store, 'a', 'k1');
    const seen: (string | null)[] = [];
    const send: Sender = async (row) => { seen.push(row.idempotency_key); if (seen.length < 3) throw new ApiError('Service unavailable', 503); };
    await syncPendingMutations(store, send);
    await syncPendingMutations(store, send);
    await syncPendingMutations(store, send);
    expect(seen).toEqual(['k1', 'k1', 'k1']);
    expect(store.rows.size).toBe(0);
  });
});

describe('syncing', () => {
  it('sends oldest first and removes what was accepted', async () => {
    const store = memoryStore();
    await add(store, 'a'); await add(store, 'b'); await add(store, 'c');
    const order: string[] = [];
    const r = await syncPendingMutations(store, async (row) => { order.push(row.entity_label); });
    expect(order).toEqual(['a', 'b', 'c']);
    expect(r).toMatchObject({ synced: 3, refused: 0, waiting: 0 });
    expect(await getPendingCount(store)).toBe(0);
  });

  it('being offline leaves everything waiting, counts nothing as failed, and stops at the first try', async () => {
    const store = memoryStore();
    await add(store, 'a'); await add(store, 'b');
    const send = jest.fn(async () => { throw new ApiError('Network Error'); });
    const r = await syncPendingMutations(store, send);
    expect(send).toHaveBeenCalledTimes(1);
    expect(r).toMatchObject({ synced: 0, refused: 0, waiting: 2 });
    expect(await getPendingCount(store)).toBe(2);
    expect(await getRefusedCount(store)).toBe(0);
  });

  it('a signed-out app (401) leaves everything waiting too', async () => {
    const store = memoryStore();
    await add(store, 'a');
    const r = await syncPendingMutations(store, async () => { throw new ApiError('Unauthorized', 401); });
    expect(r.waiting).toBe(1);
    expect(await getPendingCount(store)).toBe(1);
  });

  it('a busy server (503) keeps that write waiting and carries on with the next', async () => {
    const store = memoryStore();
    await add(store, 'a'); await add(store, 'b');
    const r = await syncPendingMutations(store, async (row) => { if (row.entity_label === 'a') throw new ApiError('Service unavailable', 503); });
    expect(r).toMatchObject({ synced: 1, refused: 0, waiting: 1 });
    expect([...store.rows.values()][0]).toMatchObject({ entity_label: 'a', status: 'PENDING', attempt_count: 1 });
  });

  it('a 409 (the same write is still being processed) keeps it waiting rather than refusing it', async () => {
    const store = memoryStore();
    const id = await add(store, 'a');
    const r = await syncPendingMutations(store, async () => { throw new ApiError('already being processed', 409); });
    expect(r.waiting).toBe(1);
    expect(store.rows.get(id)!.status).toBe('PENDING');
  });

  it('a refusal (400) parks that write as failed, carries on, and never replays it by itself', async () => {
    const store = memoryStore();
    const bad = await add(store, 'bad'); await add(store, 'good');
    const send = jest.fn(async (row: PendingMutationRow) => { if (row.entity_label === 'bad') throw new ApiError('weight must be positive', 400); });
    const r = await syncPendingMutations(store, send);
    expect(r).toMatchObject({ synced: 1, refused: 1, waiting: 0 });
    expect(store.rows.get(bad.valueOf())).toMatchObject({ status: 'FAILED', last_error: 'weight must be positive' });
    send.mockClear();
    await syncPendingMutations(store, send);
    expect(send).not.toHaveBeenCalled();
    expect(await getRefusedCount(store)).toBe(1);
  });

  it('runs one at a time: a second call while one is running does nothing', async () => {
    const store = memoryStore();
    await add(store, 'a');
    let release: () => void = () => undefined;
    const send = jest.fn(() => new Promise<void>((res) => { release = res; }));
    const first = syncPendingMutations(store, send);
    const second = await syncPendingMutations(store, send);
    expect(second.skipped).toBe(true);
    await new Promise((r) => setTimeout(r, 0));
    release();
    await first;
    expect(send).toHaveBeenCalledTimes(1);
  });
});

describe('a refused write', () => {
  async function refusedOne() {
    const store = memoryStore();
    const refusedId = await add(store, 'refused', 'old-key');
    const waitingId = await add(store, 'waiting', 'k2');
    await syncPendingMutations(store, async (row) => { if (row.entity_label === 'refused') throw new ApiError('Not allowed', 403); throw new ApiError('Service unavailable', 503); });
    return { store, refusedId, waitingId };
  }

  it('can be discarded, and only a refused one can: a write still waiting is never dropped this way', async () => {
    const { store, refusedId, waitingId } = await refusedOne();
    expect(store.rows.get(refusedId)!.status).toBe('FAILED');
    expect(store.rows.get(waitingId)!.status).toBe('PENDING');
    expect(await discardRefused(waitingId, store)).toBe(false);
    expect(store.rows.has(waitingId)).toBe(true);
    expect(await discardRefused(refusedId, store)).toBe(true);
    expect(store.rows.has(refusedId)).toBe(false);
    expect(await getRefusedCount(store)).toBe(0);
  });

  it('can be sent again, with a NEW key, because the server remembers a refusal against the old one', async () => {
    const { store, refusedId } = await refusedOne();
    expect(await retryRefused(refusedId, store, 'new-key')).toBe(true);
    const row = store.rows.get(refusedId)!;
    expect(row.status).toBe('PENDING');
    expect(row.idempotency_key).toBe('new-key');
    expect(row.attempt_count).toBe(0);
    expect(row.last_error).toBeNull();
    const seen: (string | null)[] = [];
    await syncPendingMutations(store, async (r) => { if (r.id === refusedId) seen.push(r.idempotency_key); });
    expect(seen).toEqual(['new-key']);
    expect(store.rows.has(refusedId)).toBe(false);
  });

  it('cannot be sent again if it is not refused', async () => {
    const { store, waitingId } = await refusedOne();
    expect(await retryRefused(waitingId, store, 'x')).toBe(false);
    expect(store.rows.get(waitingId)!.idempotency_key).toBe('k2');
  });
});
