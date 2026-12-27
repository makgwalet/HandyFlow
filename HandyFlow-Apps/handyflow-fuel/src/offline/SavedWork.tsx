import { useEffect } from "react";
import { AppState } from "react-native";
import { api, ApiError } from "@/api/client";
import { useAuth } from "@/auth/AuthContext";
import { removeFile } from "@/files";
import type { Phone } from "@/worker/phone";
import { thisPhone } from "@/worker/thisPhone";
import type { OutboxStore } from "./outbox";
import { openLocalDb } from "./sqliteStore";
import { flushWorker, type Call } from "./workerFlush";

const EVERY_MS = 60_000;

/** Sends what people saved who are not signed in now: the one before on a shared phone, or everybody while the app asks for a PIN. Each under their own name. */
export async function sendForOthers(phone: Pick<Phone, "people" | "renew">, store: OutboxStore, signedIn: string | null, remove: (uri: string) => Promise<void>, call: (token: string) => Call): Promise<void> {
  for (const p of await phone.people()) {
    if (p.userId === signedIn) continue;
    if ((await store.pending(p.userId)).length === 0 && (await store.waiting(p.userId)).length === 0) continue;
    try {
      const s = await phone.renew(p.userId);
      await flushWorker(store, p.userId, call(s.accessToken), remove);
    } catch (e) {
      if (!(e instanceof ApiError)) throw e;
      if (e.isNetwork || e.code === "DEVICE_REVOKED") return;
      // Their access is paused or over: what they saved stays, and the others go on.
    }
  }
}

/** Renders nothing. Next to the screens, so that it also runs while nobody is signed in. */
export function SavedWork() {
  const { session, phone } = useAuth();
  const signedIn = session?.userId ?? null, registered = !!phone;
  useEffect(() => {
    if (!registered) return;
    const run = async () => {
      try { await sendForOthers(thisPhone, (await openLocalDb()).outbox, signedIn, removeFile, (token) => (path, opts) => api(path, { ...opts, token })); }
      catch { /* tried again in a minute */ }
    };
    void run();
    const timer = setInterval(() => void run(), EVERY_MS);
    const sub = AppState.addEventListener("change", (s) => { if (s === "active") void run(); });
    return () => { clearInterval(timer); sub.remove(); };
  }, [registered, signedIn]);
  return null;
}
