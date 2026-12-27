import { ApiError } from "@/api/client";
import { sortByCreation, type FlushResult, type OutboxItem, type OutboxKind, type OutboxStore } from "./outbox";

/** How a request gets out: `api` with the sign-in of the person whose work it is. */
export type Call = <T>(path: string, opts: { method: "POST"; body?: unknown; form?: FormData }) => Promise<T>;

interface Result { id: string | null; state: "SYNCED" | "REJECTED" | "CONFLICT" | "PENDING_SYNC"; code?: string | null; message?: string | null }

export const SYNC = "/api/v1/sync/fuel-driver", MOST = 100;
const TYPE: Partial<Record<OutboxKind, string>> = { DISPATCH: "LOAD_START", COMPLETE: "LOAD_COMPLETE", FAILED_ATTEMPT: "LOAD_FAILED", EVIDENCE: "LOAD_PHOTO" };

/** "+02:00", as it was on this phone when the work was done. */
export function offsetAt(iso: string): string {
  const m = -new Date(iso).getTimezoneOffset(), a = Math.abs(m);
  return `${m < 0 ? "-" : "+"}${String(Math.floor(a / 60)).padStart(2, "0")}:${String(a % 60).padStart(2, "0")}`;
}

const envelope = (i: OutboxItem) => ({ id: i.id, type: TYPE[i.kind], payload: i.kind === "DISPATCH" ? { loadId: i.payload.loadId } : { loadId: i.payload.loadId, body: i.payload.body }, capturedAt: i.recordedAt, offset: offsetAt(i.recordedAt) });

const running = new Map<string, Promise<FlushResult>>();

/**
 * Sends the saved work of one field worker in the order in which it was done, up to 100 items at a time, photos one by one in between.
 * Every item has its own answer, so one that is refused does not hold up the rest. Items that wait for a supervisor are asked about again, because that is how the
 * phone hears what was decided. Nothing leaves the phone before the server said SYNCED.
 */
export function flushWorker(store: OutboxStore, ownerId: string, call: Call, removeFile: (uri: string) => Promise<void>): Promise<FlushResult> {
  const now = running.get(ownerId);
  if (now) return now;
  const run = send(store, ownerId, call, removeFile).finally(() => running.delete(ownerId));
  running.set(ownerId, run);
  return run;
}

async function send(store: OutboxStore, ownerId: string, call: Call, removeFile: (uri: string) => Promise<void>): Promise<FlushResult> {
  const out: FlushResult = { sent: 0, failed: 0, stopped: false };
  const items = sortByCreation([...(await store.pending(ownerId)), ...(await store.waiting(ownerId))]).filter((i) => TYPE[i.kind]);
  let batch: OutboxItem[] = [];

  const settle = async (i: OutboxItem, r: Result | undefined) => {
    if (r?.state === "SYNCED") {
      await store.remove(i.id);
      if (i.kind === "EVIDENCE") await removeFile(String(i.payload.uri));   // only now is the phone's copy no longer needed
      out.sent += 1;
    } else if (r?.state === "REJECTED") {
      await store.update(i.id, { status: "FAILED", lastError: r.message ?? "The server refused this." });
      out.failed += 1;
    } else if (r?.state === "CONFLICT") {
      await store.update(i.id, { status: "WAITING", lastError: r.message ?? "A supervisor has to decide about this." });
    } else {
      await store.update(i.id, { attempts: i.attempts + 1, lastError: r?.message ?? "The server gave no answer about this." });
    }
  };
  const sendBatch = async () => {
    if (batch.length === 0) return;
    const now = batch;
    batch = [];
    const a = await call<{ results: Result[] }>(`${SYNC}/batches`, { method: "POST", body: { items: now.map(envelope) } });
    for (const i of now) await settle(i, a.results.find((r) => r.id === i.id));
  };

  try {
    for (const i of items) {
      if (i.kind !== "EVIDENCE") {
        batch.push(i);
        if (batch.length === MOST) await sendBatch();
        continue;
      }
      await sendBatch();
      await settle(i, await call<Result>(`${SYNC}/files`, { method: "POST", form: photo(i) }));
    }
    await sendBatch();
  } catch (e) {
    if (!(e instanceof ApiError)) throw e;
    out.stopped = true;   // no signal, signed out, a plan that is not active, or a fault: everything that has no answer stays
  }
  return out;
}

function photo(i: OutboxItem): FormData {
  const p = i.payload, form = new FormData();
  // React Native's FormData takes { uri, name, type } for a file on the phone.
  form.append("file", { uri: String(p.uri), name: String(p.name ?? "evidence.jpg"), type: String(p.mimeType ?? "image/jpeg") } as unknown as Blob);
  form.append("id", i.id);
  form.append("type", "LOAD_PHOTO");
  form.append("payload", JSON.stringify({ loadId: p.loadId, kind: p.kind ?? "PHOTO", note: p.note ?? null }));
  form.append("capturedAt", i.recordedAt);
  form.append("offset", offsetAt(i.recordedAt));
  return form;
}
