import { ed25519 } from "@noble/curves/ed25519";
import { utf8ToBytes } from "@noble/hashes/utils";
import { ApiError } from "@/api/client";
import { Phone, signedText, type PhoneDeps } from "@/worker/phone";

const HOUR = 3_600_000;
const fromB64 = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));

/** A server that checks what the real one checks: the key, the time, and that no time is used twice. */
function world() {
  const w = {
    now: Date.parse("2026-12-27T06:00:00Z"), serverAhead: 0, offline: false, revoked: false, pin: "804716", shared: false, hours: 72, sendOnly: false, mustChange: false,
    kept: new Map<string, string>(), key: "", last: 0, tokens: new Set<string>(), n: 0, wiped: 0, calls: [] as string[], fail: null as ApiError | null,
  };
  const people: Record<string, string> = { "D-1": "Sipho", "D-2": "Anele" };
  const session = (staffNo: string) => {
    const refreshToken = `r${++w.n}-${staffNo}`;
    w.tokens.add(refreshToken);
    return { accessToken: `a${w.n}`, expiresIn: 900, refreshToken, refreshTokenExpiresAt: "2027-01-26T00:00:00Z", userId: `u-${staffNo}`, tenantId: "t", firstName: people[staffNo], lastName: "D", staffNo, permissions: ["FUEL_DRIVER"], mustChangePin: w.mustChange, sendOnly: w.sendOnly, offlineHours: w.hours };
  };
  const deps: PhoneDeps = {
    store: { get: async (k) => w.kept.get(k) ?? null, set: async (k, v) => { w.kept.set(k, v); }, remove: async (k) => { w.kept.delete(k); } },
    random: (n) => Uint8Array.from({ length: n }, () => Math.floor(Math.random() * 256)),
    now: () => w.now,
    serverOffset: () => w.serverAhead,
    wipeLocal: async () => { w.wiped += 1; },
    async post<T>(path: string, raw: unknown): Promise<T> {
      const b = raw as Record<string, string> & { signedAt: number };
      w.calls.push(path);
      if (w.offline) throw new ApiError("Cannot reach the server.", 0);
      if (w.fail) throw w.fail;
      if (path.endsWith("/activate")) {
        if (b.code !== "ABCD-2345") throw new ApiError("This code is not right.", 401, "CODE_WRONG");
        w.key = b.publicKey!;
        return { deviceId: "dev", app: "fuel-driver", appName: "Fuel driver", company: "Zeta Fuels", shared: w.shared, staffNo: w.shared ? null : "D-1", offlineHours: w.hours } as T;
      }
      const renew = path.endsWith("/renew"), text = signedText(renew ? "RENEW" : "SIGN_IN", "dev", b.signedAt, renew ? [b.refreshToken!] : [b.staffNo!, b.pin!]);
      if (!ed25519.verify(fromB64(b.signature!), utf8ToBytes(text), fromB64(w.key))) throw new ApiError("This phone is not registered.", 401, "DEVICE_UNKNOWN");
      if (w.revoked) throw new ApiError("This phone was blocked.", 401, "DEVICE_REVOKED");
      if (Math.abs(w.now + w.serverAhead - b.signedAt) > 600_000) throw new ApiError("The clock of this phone is wrong.", 400, "DEVICE_CLOCK");
      if (b.signedAt <= w.last) throw new ApiError("Used already.", 409, "DEVICE_REPEATED");
      w.last = b.signedAt;
      if (renew) { if (!w.tokens.has(b.refreshToken!)) throw new ApiError("Sign in again.", 401, "SESSION_ENDED"); return session(b.refreshToken!.split("-").slice(1).join("-")) as T; }
      if (b.pin !== w.pin || !people[b.staffNo!]) throw new ApiError("The staff number or PIN is not right.", 401, "PIN_WRONG");
      return session(b.staffNo!) as T;
    },
  };
  return { w, phone: new Phone(deps) };
}
const code = async (p: Promise<unknown>): Promise<string | undefined> => { try { await p; return "no error"; } catch (e) { return (e as ApiError).code; } };

describe("a phone of a field worker", () => {
  it("registers with a code and signs in with a PIN that the server checks", async () => {
    const { w, phone } = world();
    expect(await phone.registration()).toBeNull();
    expect(await code(phone.register("XXXX-0000", "m"))).toBe("CODE_WRONG");
    expect(await phone.register(" ABCD-2345 ", "Samsung")).toMatchObject({ company: "Zeta Fuels", staffNo: "D-1", shared: false });
    expect(await code(phone.signIn("D-1", "000001"))).toBe("PIN_WRONG");
    const s = await phone.signIn("D-1", "804716");
    expect(s).toMatchObject({ userId: "u-D-1", permissions: ["FUEL_DRIVER"], worker: { staffNo: "D-1", mustChangePin: false } });
    expect(await phone.people()).toEqual([{ userId: "u-D-1", staffNo: "D-1", name: "Sipho D" }]);
    // Neither the PIN nor an access token is written anywhere.
    for (const v of w.kept.values()) { expect(v).not.toContain("804716"); expect(v).not.toContain(s.accessToken + '"'); }
  });

  it("three days offline: opens with the PIN until the limit of the company, then needs signal", async () => {
    const { w, phone } = world();
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716");
    w.offline = true;
    w.now += 71 * HOUR;
    expect((await phone.signIn("d-1", "804716")).userId).toBe("u-D-1");
    expect(await phone.overdue("u-D-1")).toBe(false);
    w.now += 2 * HOUR;
    expect(await phone.overdue("u-D-1")).toBe(true);
    expect(await code(phone.signIn("D-1", "804716"))).toBe("OFFLINE_TOO_LONG");
    // Setting the clock back does not help.
    w.now -= 100 * HOUR;
    expect(await code(phone.signIn("D-1", "804716"))).toBe("OFFLINE_TOO_LONG");
    w.now += 100 * HOUR;
    w.offline = false; w.hours = 24;
    await phone.signIn("D-1", "804716");
    w.offline = true; w.now += 25 * HOUR;   // the company made it shorter
    expect(await code(phone.signIn("D-1", "804716"))).toBe("OFFLINE_TOO_LONG");
  });

  it("wrong PIN offline: five tries, then only with signal", async () => {
    const { w, phone } = world();
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716");
    w.offline = true;
    for (let i = 0; i < 5; i++) expect(await code(phone.signIn("D-1", "111112"))).toBe("PIN_WRONG");
    expect(await code(phone.signIn("D-1", "804716"))).toBe("PIN_LOCKED");
    expect(await code(phone.signIn("D-2", "804716"))).toBe("NEEDS_SIGNAL");   // never signed in here
    w.offline = false;
    await phone.signIn("D-1", "804716");
    w.offline = true;
    expect((await phone.signIn("D-1", "804716")).userId).toBe("u-D-1");
  });

  it("lost phone: everything on it goes when the server says that it was blocked", async () => {
    const { w, phone } = world();
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716");
    w.revoked = true;
    expect(await code(phone.renew("u-D-1"))).toBe("DEVICE_REVOKED");
    expect(w.wiped).toBe(1); expect(w.kept.size).toBe(0); expect(await phone.registration()).toBeNull();
  });

  it("shared phone: keeps a sign-in for each person, and the newest first", async () => {
    const { w, phone } = world();
    w.shared = true;
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716"); await phone.signIn("D-2", "804716");
    expect((await phone.people()).map((p) => p.staffNo)).toEqual(["D-2", "D-1"]);
    w.sendOnly = true;
    expect((await phone.renew("u-D-1")).worker?.sendOnly).toBe(true);
    w.offline = true;
    expect(await code(phone.signIn("D-1", "804716"))).toBe("NEEDS_SIGNAL");   // what is kept for them can only send
  });

  it("puts a wrong clock right with the time of the server, once", async () => {
    const { w, phone } = world();
    w.serverAhead = -5 * HOUR;   // the phone is five hours ahead
    await phone.register("ABCD-2345", "m");
    expect((await phone.signIn("D-1", "804716")).userId).toBe("u-D-1");
    const before = w.calls.length;
    await phone.renew("u-D-1");
    expect(w.calls.length).toBe(before + 1);   // it remembers
  });

  it("renews once for two requests, never signs one time twice, and keeps the sign-in when there is no signal", async () => {
    const { w, phone } = world();
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716");
    const n = w.calls.length, [a, b] = await Promise.all([phone.renew("u-D-1"), phone.renew("u-D-1")]);
    expect(a).toBe(b); expect(w.calls.length).toBe(n + 1);
    await phone.renew("u-D-1");   // the clock has not moved
    w.offline = true;
    await expect(phone.renew("u-D-1")).rejects.toMatchObject({ status: 0 });
    w.offline = false;
    expect((await phone.renew("u-D-1")).userId).toBe("u-D-1");
  });

  it("knows a new PIN offline, but not before it was chosen", async () => {
    const { w, phone } = world();
    w.mustChange = true;
    await phone.register("ABCD-2345", "m");
    await phone.signIn("D-1", "804716");
    w.offline = true;
    expect(await code(phone.signIn("D-1", "804716"))).toBe("NEEDS_SIGNAL");
    w.offline = false; w.mustChange = false;
    await phone.pinChanged("u-D-1", "615093"); await phone.renew("u-D-1");
    w.offline = true;
    expect(await code(phone.signIn("D-1", "804716"))).toBe("PIN_WRONG");
    expect((await phone.signIn("D-1", "615093")).userId).toBe("u-D-1");
  });
});
