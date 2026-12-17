import * as SecureStore from "expo-secure-store";
import type { OutboxItem, OutboxStore } from "./outbox";

/**
 * A visitor's ID number is personal information. The queue lives in a plain SQLite file, so the number is kept out of it:
 * it waits in the phone's keystore (Keychain / Keystore, this device only) under the queue item's id, and only a flag stays
 * in the queue row. It goes back into the request when the item is sent, and is deleted once the server has it or the
 * item is dismissed.
 */
export interface SecretStore {
  set(key: string, value: string): Promise<void>;
  get(key: string): Promise<string | null>;
  remove(key: string): Promise<void>;
}

const PREFIX = "hf.guard.q."; // SecureStore keys may hold letters, digits, ".", "-" and "_"
const keyOf = (id: string) => `${PREFIX}${id}`;

export const keystore: SecretStore = {
  set: (k, v) => SecureStore.setItemAsync(k, v, { keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY }),
  get: (k) => SecureStore.getItemAsync(k),
  remove: (k) => SecureStore.deleteItemAsync(k),
};

/** Payload fields that are moved to the keystore, by item kind. */
const SECRET_FIELDS: Partial<Record<OutboxItem["kind"], string[]>> = { GATE_ARRIVAL: ["idNumber"] };
const FLAG = "secretsInKeystore";

/**
 * The item as it should be written to the queue: secret fields emptied, the values saved in the keystore. If the keystore
 * refuses, nothing is queued and the error reaches the caller, so an ID number is never silently written to the database.
 */
export async function protectItem(item: OutboxItem, secrets: SecretStore = keystore): Promise<OutboxItem> {
  const fields = SECRET_FIELDS[item.kind];
  if (!fields) return item;
  const payload = { ...item.payload };
  const held: Record<string, string> = {};
  for (const f of fields) {
    const v = payload[f];
    if (typeof v === "string" && v !== "") { held[f] = v; payload[f] = null; }
  }
  if (Object.keys(held).length === 0) return item;
  await secrets.set(keyOf(item.id), JSON.stringify(held));
  return { ...item, payload: { ...payload, [FLAG]: true } };
}

/**
 * The payload to send: secret fields put back. If the keystore no longer has them (the phone was restored, say) the
 * request goes without them rather than not at all, so the visitor is still logged.
 */
export async function revealPayload(item: OutboxItem, secrets: SecretStore = keystore): Promise<Record<string, unknown>> {
  if (item.payload[FLAG] !== true) return item.payload;
  const { [FLAG]: _flag, ...rest } = item.payload;
  let held: Record<string, string> = {};
  try {
    const raw = await secrets.get(keyOf(item.id));
    if (raw) held = JSON.parse(raw) as Record<string, string>;
  } catch {
    held = {};
  }
  const out: Record<string, unknown> = { ...rest, ...held };
  if (!held.idNumber && item.kind === "GATE_ARRIVAL") out.idScanConfidence = null;
  return out;
}

/** Forgets what was kept for an item: after it was sent, or when the guard dismisses it. */
export async function forgetSecrets(itemId: string, secrets: SecretStore = keystore): Promise<void> {
  try {
    await secrets.remove(keyOf(itemId));
  } catch {
    // Nothing useful to do: it is gone or was never there.
  }
}

/** What a queued item left on the phone besides its row: kept secrets and a photo file. Cleared when the item is dismissed. */
export async function releaseLocalData(
  item: OutboxItem,
  deps: { removePhoto: (uri: string) => Promise<void>; secrets?: SecretStore },
): Promise<void> {
  await forgetSecrets(item.id, deps.secrets ?? keystore);
  const uri = item.payload.localUri;
  if (typeof uri === "string" && uri) await deps.removePhoto(uri);
}

/**
 * Once, when the queue opens: a gate arrival queued by an older version of the app still has its ID number in the database row.
 * Move it into the keystore the same way a new one is. An item the keystore refuses stays as it was (and is tried again next time);
 * one bad item never stops the rest. Returns how many were moved. Nothing is sent, dropped or changed except where the number lives.
 */
export async function protectQueuedIdNumbers(store: OutboxStore, secrets: SecretStore = keystore): Promise<number> {
  if (!store.gateArrivalsWithIdInRow || !store.setPayload) return 0;
  let moved = 0;
  for (const item of await store.gateArrivalsWithIdInRow()) {
    try {
      const safe = await protectItem(item, secrets);
      if (safe === item) continue; // no number in the row
      await store.setPayload(item.id, safe.payload);
      moved++;
    } catch {
      // The keystore said no. The row is untouched; the next start tries again.
    }
  }
  return moved;
}
