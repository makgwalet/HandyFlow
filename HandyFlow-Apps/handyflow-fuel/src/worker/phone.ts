import { ed25519 } from "@noble/curves/ed25519";
import { pbkdf2 } from "@noble/hashes/pbkdf2";
import { sha256 } from "@noble/hashes/sha2";
import { bytesToHex, hexToBytes, utf8ToBytes } from "@noble/hashes/utils";
import { z } from "zod";
import { ApiError } from "@/api/client";
import type { FuelSession } from "@/api/auth";

/**
 * A phone of field workers: its registration, the people who sign in on it with a PIN, and how long it may work without signal.
 * No React and no Expo in here: everything from outside comes in through `PhoneDeps`, so that all of it is tested.
 */

const registeredSchema = z.object({ deviceId: z.string(), app: z.string(), appName: z.string(), company: z.string(), shared: z.boolean(), staffNo: z.string().nullish(), offlineHours: z.number() });
const workerSessionSchema = z.object({
  accessToken: z.string().min(1), expiresIn: z.number(), refreshToken: z.string().min(1), refreshTokenExpiresAt: z.string(), userId: z.string(), tenantId: z.string(),
  firstName: z.string().nullish(), lastName: z.string().nullish(), staffNo: z.string(), permissions: z.array(z.string()), mustChangePin: z.boolean(), sendOnly: z.boolean(), offlineHours: z.number(),
});

export interface Registration { deviceId: string; app: string; appName: string; company: string; shared: boolean; staffNo: string | null; offlineHours: number }
interface Stored extends Registration { key: string; lastSigned: number; clockOffset: number }

export interface Person { userId: string; staffNo: string; name: string }
/** Kept in the keychain / keystore. Without the access token: a renewed one is asked for when there is signal. */
interface Kept { session: FuelSession; contactAt: number; salt: string; pin: string; failures: number }

export interface PhoneDeps {
  store: { get(key: string): Promise<string | null>; set(key: string, value: string): Promise<void>; remove(key: string): Promise<void> };
  post<T>(path: string, body: unknown): Promise<T>;
  random(bytes: number): Uint8Array;
  now(): number;
  /** Server time minus the time of this phone, from the last answer that said it. */
  serverOffset(): number | null;
  /** Deletes the saved work, lists and photos. */
  wipeLocal(): Promise<void>;
}

const REGISTRATION = "hf.worker.phone", PEOPLE = "hf.worker.people", person = (id: string) => `hf.worker.p.${id}`;
const PIN_TRIES = 5, HOUR = 3_600_000;
/** The keystore is what protects it; this only makes sure that the PIN itself is written nowhere. */
const PIN_ROUNDS = 10_000;

const b64url = (b: Uint8Array): string => {
  const A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
  let out = "";
  for (let i = 0; i < b.length; i += 3) {
    const n = ((b[i] ?? 0) << 16) | ((b[i + 1] ?? 0) << 8) | (b[i + 2] ?? 0);
    out += A.charAt(n >> 18) + A.charAt((n >> 12) & 63) + (i + 1 < b.length ? A.charAt((n >> 6) & 63) : "") + (i + 2 < b.length ? A.charAt(n & 63) : "");
  }
  return out;
};
const hashPin = (pin: string, salt: string): string => bytesToHex(pbkdf2(sha256, utf8ToBytes(pin), hexToBytes(salt), { c: PIN_ROUNDS, dkLen: 32 }));
const isOffline = (e: unknown): boolean => e instanceof ApiError && (e.isNetwork || e.status >= 500);

/** The text the server expects under the signature: WorkerRules.signed. */
export const signedText = (purpose: string, deviceId: string, at: number, parts: string[]): string => ["HF1", purpose, deviceId, String(at), ...parts].join("\n");

export class Phone {
  private renewing = new Map<string, Promise<FuelSession>>();
  constructor(private readonly d: PhoneDeps) {}

  // ── Registration ──────────────────────────────────────────────────────────

  async registration(): Promise<Registration | null> { return this.stored(); }

  async people(): Promise<Person[]> {
    const raw = await this.d.store.get(PEOPLE);
    return raw ? (JSON.parse(raw) as Person[]) : [];
  }

  async register(code: string, model: string): Promise<Registration> {
    const key = this.d.random(32);
    const r = registeredSchema.parse(await this.d.post<unknown>("/api/v1/devices/activate", { code: code.trim(), publicKey: b64url(ed25519.getPublicKey(key)), model }));
    const s: Stored = { ...r, staffNo: r.staffNo ?? null, key: bytesToHex(key), lastSigned: 0, clockOffset: 0 };
    await this.d.store.set(REGISTRATION, JSON.stringify(s));
    return s;
  }

  /** The phone was blocked: everything on it goes, also work that was not sent. */
  async wipe(): Promise<void> {
    for (const p of await this.people()) await this.d.store.remove(person(p.userId));
    await this.d.store.remove(PEOPLE);
    await this.d.store.remove(REGISTRATION);
    await this.d.wipeLocal();
  }

  // ── Signing in ────────────────────────────────────────────────────────────

  /** With signal the server checks the PIN. Without it the phone does, for somebody who has signed in here before and while the last contact is recent enough. */
  async signIn(staffNo: string, pin: string): Promise<FuelSession> {
    const who = staffNo.trim();
    let next: FuelSession;
    try {
      next = this.session(await this.signed("SIGN_IN", "/api/v1/auth/worker-sessions", [who, pin], { staffNo: who, pin }));
    } catch (e) {
      if (isOffline(e)) return this.signInOffline(who, pin);
      throw e;
    }
    const salt = bytesToHex(this.d.random(16));
    await this.keep(next, { salt, pin: hashPin(pin, salt), failures: 0 });
    return next;
  }

  private async signInOffline(who: string, pin: string): Promise<FuelSession> {
    const p = (await this.people()).find((x) => x.staffNo.toUpperCase() === who.toUpperCase());
    const k = p ? await this.kept(p.userId) : null;
    if (!p || !k || k.session.worker?.mustChangePin || k.session.worker?.sendOnly) throw new ApiError("The first time here you need signal. Try again where there is some.", 0, "NEEDS_SIGNAL");
    if (await this.overdue(p.userId)) throw new ApiError(await this.overdueText(), 0, "OFFLINE_TOO_LONG");
    if (k.failures >= PIN_TRIES) throw new ApiError("Too many wrong PINs. You can sign in again when there is signal.", 0, "PIN_LOCKED");
    if (hashPin(pin, k.salt) !== k.pin) {
      await this.d.store.set(person(p.userId), JSON.stringify({ ...k, failures: k.failures + 1 }));
      throw new ApiError("The staff number or PIN is not right.", 0, "PIN_WRONG");
    }
    if (k.failures) await this.d.store.set(person(p.userId), JSON.stringify({ ...k, failures: 0 }));
    return k.session;
  }

  /**
   * A new access token. One at a time for each person. The new renewal token is saved before anybody uses it.
   * Refused for good: throws the ApiError with the server's words. The person stays known, because their work may still be here.
   */
  renew(userId: string): Promise<FuelSession> {
    const running = this.renewing.get(userId);
    if (running) return running;
    const run = (async () => {
      const k = await this.kept(userId);
      if (!k) throw new ApiError("Sign in with your PIN.", 401, "SESSION_ENDED");
      const next = this.session(await this.signed("RENEW", "/api/v1/auth/worker-sessions/renew", [k.session.refreshToken], { refreshToken: k.session.refreshToken }));
      // Somebody may have signed in with the PIN while this was on its way; what that gave them is newer.
      if ((await this.kept(userId))?.session.refreshToken === k.session.refreshToken) await this.keep(next, k);
      return next;
    })().finally(() => this.renewing.delete(userId));
    this.renewing.set(userId, run);
    return run;
  }

  /** After the server took the new PIN. */
  async pinChanged(userId: string, pin: string): Promise<void> {
    const k = await this.kept(userId);
    if (!k) return;
    const salt = bytesToHex(this.d.random(16));
    await this.d.store.set(person(userId), JSON.stringify({ ...k, salt, pin: hashPin(pin, salt), failures: 0 }));
  }

  // ── Without signal ────────────────────────────────────────────────────────

  /** The last contact is longer ago than the company allows. A clock that was set back counts as too long, or setting it back would switch the limit off. */
  async overdue(userId: string): Promise<boolean> {
    const k = await this.kept(userId), s = await this.stored();
    if (!k || !s) return true;
    const gone = this.d.now() - k.contactAt;
    return gone > s.offlineHours * HOUR || gone < -10 * 60_000;
  }

  async overdueText(): Promise<string> { return `This phone has had no contact for more than ${(await this.stored())?.offlineHours ?? 72} hours. Go where there is signal and sign in. What you saved is still here.`; }

  // ── Parts ─────────────────────────────────────────────────────────────────

  private async stored(): Promise<Stored | null> { const raw = await this.d.store.get(REGISTRATION); return raw ? (JSON.parse(raw) as Stored) : null; }
  private async kept(userId: string): Promise<Kept | null> { const raw = await this.d.store.get(person(userId)); return raw ? (JSON.parse(raw) as Kept) : null; }

  private session(raw: unknown): FuelSession {
    const s = workerSessionSchema.parse(raw);
    return {
      accessToken: s.accessToken, expiresIn: s.expiresIn, userId: s.userId, tenantId: s.tenantId, email: "", firstName: s.firstName, lastName: s.lastName, permissions: s.permissions,
      refreshToken: s.refreshToken, refreshTokenExpiresAt: s.refreshTokenExpiresAt, expiresAt: new Date(this.d.now() + s.expiresIn * 1000).toISOString(),
      worker: { staffNo: s.staffNo, mustChangePin: s.mustChangePin, sendOnly: s.sendOnly, offlineHours: s.offlineHours },
    };
  }

  private async keep(s: FuelSession, pin: Pick<Kept, "salt" | "pin" | "failures">): Promise<void> {
    const k: Kept = { session: { ...s, accessToken: "-", expiresAt: new Date(0).toISOString() }, contactAt: this.d.now(), salt: pin.salt, pin: pin.pin, failures: pin.failures };
    await this.d.store.set(person(s.userId), JSON.stringify(k));
    const all = await this.people(), me: Person = { userId: s.userId, staffNo: s.worker?.staffNo ?? "", name: [s.firstName, s.lastName].filter(Boolean).join(" ") };
    await this.d.store.set(PEOPLE, JSON.stringify([me, ...all.filter((p) => p.userId !== s.userId)]));
    const r = await this.stored();
    if (r && s.worker && r.offlineHours !== s.worker.offlineHours) await this.d.store.set(REGISTRATION, JSON.stringify({ ...r, offlineHours: s.worker.offlineHours }));
  }

  /** Signs with the key of the phone. A wrong clock is put right with the time of the server and tried once more. */
  private async signed(purpose: string, path: string, parts: string[], body: Record<string, unknown>, again = true): Promise<unknown> {
    const s = await this.stored();
    if (!s) throw new ApiError("This phone is not registered.", 401, "DEVICE_UNKNOWN");
    const at = Math.max(Math.round(this.d.now() + s.clockOffset), s.lastSigned + 1);
    await this.d.store.set(REGISTRATION, JSON.stringify({ ...s, lastSigned: at }));   // before it goes out: the server takes no time twice
    const signature = b64url(ed25519.sign(utf8ToBytes(signedText(purpose, s.deviceId, at, parts)), hexToBytes(s.key)));
    try {
      return await this.d.post<unknown>(path, { deviceId: s.deviceId, ...body, signedAt: at, signature });
    } catch (e) {
      if (!(e instanceof ApiError)) throw e;
      if (e.code === "DEVICE_REVOKED") { await this.wipe(); throw e; }
      const offset = this.d.serverOffset();
      if (again && ((e.code === "DEVICE_CLOCK" && offset !== null) || e.code === "DEVICE_REPEATED")) {
        const r = await this.stored();
        // With a clock that ran ahead, the last time was in the future; the server never took it.
        if (r && e.code === "DEVICE_CLOCK") await this.d.store.set(REGISTRATION, JSON.stringify({ ...r, clockOffset: offset, lastSigned: 0 }));
        return this.signed(purpose, path, parts, body, false);
      }
      throw e;
    }
  }
}
