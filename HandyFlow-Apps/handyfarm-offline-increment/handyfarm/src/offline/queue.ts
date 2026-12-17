import { getDb } from './db';
import { apiClient, ApiError } from '../api/client';

/**
 * PENDING: waiting to be sent (offline, server busy, or not tried yet). Replayed automatically.
 * FAILED:  the server refused it for good (a validation or permission error). Never replayed on its own; the person has to look at it.
 * SYNCING is kept in the type for old rows but is not used.
 */
export type PendingMutationRow = {
  id: string;
  method: 'POST' | 'PATCH' | 'PUT';
  url: string;
  body: string | null;
  entity_label: string;
  created_at: string;
  status: 'PENDING' | 'SYNCING' | 'FAILED';
  attempt_count: number;
  last_error: string | null;
  /** Sent as the Idempotency-Key header on every attempt, including the first live one, so a repeat is recognised by the server. */
  idempotency_key: string | null;
};

export interface QueueStore {
  add(row: PendingMutationRow): Promise<void>;
  list(statuses: PendingMutationRow['status'][]): Promise<PendingMutationRow[]>;
  update(id: string, patch: Partial<Pick<PendingMutationRow, 'status' | 'attempt_count' | 'last_error' | 'idempotency_key'>>): Promise<void>;
  remove(id: string): Promise<void>;
}

export const sqliteQueueStore: QueueStore = {
  async add(r) {
    const db = await getDb();
    await db.runAsync(
      `INSERT INTO pending_mutations (id, method, url, body, entity_label, created_at, status, attempt_count, idempotency_key)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [r.id, r.method, r.url, r.body, r.entity_label, r.created_at, r.status, r.attempt_count, r.idempotency_key]
    );
  },
  async list(statuses) {
    const db = await getDb();
    const marks = statuses.map(() => '?').join(',');
    return db.getAllAsync<PendingMutationRow>(
      `SELECT * FROM pending_mutations WHERE status IN (${marks}) ORDER BY created_at ASC, rowid ASC`,
      statuses
    );
  },
  async update(id, patch) {
    const db = await getDb();
    const cols = Object.keys(patch) as (keyof typeof patch)[];
    if (cols.length === 0) return;
    await db.runAsync(`UPDATE pending_mutations SET ${cols.map((c) => `${c} = ?`).join(', ')} WHERE id = ?`, [
      ...cols.map((c) => patch[c] as string | number | null),
      id,
    ]);
  },
  async remove(id) {
    const db = await getDb();
    await db.runAsync(`DELETE FROM pending_mutations WHERE id = ?`, [id]);
  },
};

function generateId(): string {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

type Listener = () => void;
const listeners = new Set<Listener>();
/** Called whenever the queue changes, so counts on screen stay right. Returns the way to stop listening. */
export function onQueueChange(fn: Listener): () => void {
  listeners.add(fn);
  return () => listeners.delete(fn);
}
function changed() {
  listeners.forEach((fn) => fn());
}

/** Queues a write for later replay. Called only when a request fails with no reply at all (see client.ts). */
export async function enqueueMutation(
  params: { method: 'POST' | 'PATCH' | 'PUT'; url: string; body: unknown; entityLabel: string; idempotencyKey?: string },
  store: QueueStore = sqliteQueueStore
): Promise<string> {
  const id = generateId();
  await store.add({
    id,
    method: params.method,
    url: params.url,
    body: JSON.stringify(params.body ?? null),
    entity_label: params.entityLabel,
    created_at: new Date().toISOString(),
    status: 'PENDING',
    attempt_count: 0,
    last_error: null,
    // A write queued without the key its live attempt used (never the case from writeOrQueue) still gets a stable one.
    idempotency_key: params.idempotencyKey ?? id,
  });
  changed();
  return id;
}

export async function listPendingMutations(store: QueueStore = sqliteQueueStore): Promise<PendingMutationRow[]> {
  return store.list(['PENDING']);
}

/** Writes the server refused for good. They stay until someone deals with them. */
export async function listRefusedMutations(store: QueueStore = sqliteQueueStore): Promise<PendingMutationRow[]> {
  return store.list(['FAILED']);
}

/** Drops a refused write the person has looked at and does not want to send. Only a refused write can be discarded here, never one still waiting. */
export async function discardRefused(id: string, store: QueueStore = sqliteQueueStore): Promise<boolean> {
  const row = (await store.list(['FAILED'])).find((r) => r.id === id);
  if (!row) return false;
  await store.remove(id);
  changed();
  return true;
}

/**
 * Puts a refused write back in the queue to be sent again, for when the cause has gone (a permission given back, a farm reopened).
 * It gets a NEW key: the server remembers a refusal against the old key and would simply give the same refusal again.
 */
export async function retryRefused(id: string, store: QueueStore = sqliteQueueStore, newKey: string = generateId()): Promise<boolean> {
  const row = (await store.list(['FAILED'])).find((r) => r.id === id);
  if (!row) return false;
  await store.update(id, { status: 'PENDING', attempt_count: 0, last_error: null, idempotency_key: newKey });
  changed();
  return true;
}

export async function getPendingCount(store: QueueStore = sqliteQueueStore): Promise<number> {
  return (await store.list(['PENDING'])).length;
}

export async function getRefusedCount(store: QueueStore = sqliteQueueStore): Promise<number> {
  return (await store.list(['FAILED'])).length;
}

export interface SyncResult {
  synced: number;
  /** Refused for good this time. */
  refused: number;
  /** Still waiting (offline, server busy, or signed out). */
  waiting: number;
  errors: { entityLabel: string; error: string }[];
  /** True when this call found a sync already running and did nothing. */
  skipped?: boolean;
}

export type Sender = (row: PendingMutationRow) => Promise<unknown>;

const defaultSender: Sender = (row) =>
  apiClient.request({
    method: row.method,
    url: row.url,
    data: row.body ? JSON.parse(row.body) : undefined,
    headers: { 'Idempotency-Key': row.idempotency_key ?? row.id },
  });

/** Server answers that mean "try again later", not "this is wrong". */
function isTemporary(status: number | undefined): boolean {
  return status === undefined || status === 408 || status === 409 || status === 429 || status >= 500;
}

let running: Promise<SyncResult> | null = null;

/**
 * Replays every waiting write, oldest first. Only one run at a time: a second call while one is running returns at once
 * with `skipped`. No reply at all (offline) or a 401 stops the run and leaves everything waiting; a busy server (5xx, 408, 429, or
 * 409 meaning the same write is still being processed) leaves that write waiting and carries on; any other refusal marks that
 * write FAILED and carries on.
 */
export function syncPendingMutations(store: QueueStore = sqliteQueueStore, send: Sender = defaultSender): Promise<SyncResult> {
  if (running) return Promise.resolve({ synced: 0, refused: 0, waiting: 0, errors: [], skipped: true });
  running = run(store, send).finally(() => {
    running = null;
    changed();
  });
  return running;
}

async function run(store: QueueStore, send: Sender): Promise<SyncResult> {
  const pending = await store.list(['PENDING']);
  const result: SyncResult = { synced: 0, refused: 0, waiting: 0, errors: [] };

  for (let i = 0; i < pending.length; i++) {
    const row = pending[i];
    try {
      await send(row);
      await store.remove(row.id);
      result.synced += 1;
    } catch (err) {
      const status = err instanceof ApiError ? err.status : undefined;
      const message = err instanceof Error ? err.message : 'Unknown error';
      if (status === undefined || status === 401) {
        result.waiting += pending.length - i; // this row and every one behind it
        result.errors.push({ entityLabel: row.entity_label, error: message });
        break; // offline or signed out: nothing behind this one can succeed either
      }
      if (isTemporary(status)) {
        await store.update(row.id, { attempt_count: row.attempt_count + 1, last_error: message });
        result.waiting += 1;
      } else {
        await store.update(row.id, { status: 'FAILED', attempt_count: row.attempt_count + 1, last_error: message });
        result.refused += 1;
      }
      result.errors.push({ entityLabel: row.entity_label, error: message });
    }
  }
  return result;
}
