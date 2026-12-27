import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { AppState } from "react-native";
import { api, ApiError, configureApi, type RefreshOutcome } from "@/api/client";
import { accessExpiring, fuelSessionSchema, loginFuel, logoutFuel, refreshSession, refreshUsable, type FuelSession, type LoginInput } from "@/api/auth";
import { unregisterPushToken } from "@/api/push";
import type { Person, Registration } from "@/worker/phone";
import { phoneModel, thisPhone } from "@/worker/thisPhone";
import { clearSession, getDeviceId, loadSession, saveSession, saveTenantSlug } from "./deviceStore";

type Status = "loading" | "signedOut" | "signedIn";

interface AuthValue {
  status: Status;
  session: FuelSession | null;
  /** True after a sign-in ended while the phone may still hold unsent work. */
  expired: boolean;
  /** Why the person was signed out, in the words of the server or the phone. */
  notice: string | null;
  /** The company's Fuel subscription is not active (the server answered 402). */
  subscriptionInactive: boolean;
  /** Set once a supervisor's code was entered: field workers then sign in with a PIN. */
  phone: Registration | null;
  /** Who has signed in on this phone before. */
  people: Person[];
  signIn: (input: LoginInput) => Promise<void>;
  registerPhone: (code: string) => Promise<void>;
  signInWithPin: (staffNo: string, pin: string) => Promise<void>;
  changePin: (pin: string, next: string) => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthValue | null>(null);
const CHECK_EVERY_MS = 60_000;
/** A shared phone that was put down asks for the PIN again. */
const SHARED_LOCK_MS = 15 * 60_000;

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [status, setStatus] = useState<Status>("loading");
  const [session, setSession] = useState<FuelSession | null>(null);
  const [expired, setExpired] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [subscriptionInactive, setSubscriptionInactive] = useState(false);
  const [phone, setPhone] = useState<Registration | null>(null);
  const [people, setPeople] = useState<Person[]>([]);
  const sessionRef = useRef<FuelSession | null>(null);
  const refreshing = useRef<Promise<RefreshOutcome> | null>(null);

  const adopt = useCallback((s: FuelSession | null) => {
    sessionRef.current = s;
    setSession(s);
  }, []);

  const readPhone = useCallback(async () => {
    setPhone(await thisPhone.registration());
    setPeople(await thisPhone.people());
  }, []);

  const drop = useCallback(async (becauseExpired: boolean, why: string | null = null) => {
    const worker = !!sessionRef.current?.worker;
    adopt(null);
    setExpired(becauseExpired);
    if (why) setNotice(why);
    setStatus("signedOut");
    // What a field worker needs to come back without signal stays; the PIN guards it.
    if (worker) await readPhone();
    else await clearSession();
  }, [adopt, readPhone]);

  const renewWorker = useCallback(async (current: FuelSession): Promise<RefreshOutcome> => {
    try {
      const next = await thisPhone.renew(current.userId);
      if (sessionRef.current?.userId !== current.userId) return "expired";   // somebody else signed in meanwhile
      if (next.worker?.sendOnly) {
        await drop(false, "You are signed out. What you saved is still sent.");
        return "expired";
      }
      adopt(next);
      return "refreshed";
    } catch (e) {
      if (e instanceof ApiError && (e.isNetwork || e.status >= 500)) return "offline";
      if (e instanceof ApiError) await drop(true, e.message);
      return "expired";
    }
  }, [adopt, drop]);

  /**
   * One refresh at a time: two requests that both get a 401 share one call, because a second call with the same
   * refresh token would look like theft to the server and end the session.
   * The new refresh token is saved before the new access token is used.
   */
  const refresh = useCallback((): Promise<RefreshOutcome> => {
    if (refreshing.current) return refreshing.current;
    const run = (async (): Promise<RefreshOutcome> => {
      const current = sessionRef.current;
      if (!current) return "expired";
      if (current.worker) return renewWorker(current);
      if (!refreshUsable(current)) return "expired";
      try {
        const next = await refreshSession(current, await getDeviceId());
        await saveSession(JSON.stringify(next));
        adopt(next);
        return "refreshed";
      } catch (e) {
        if (e instanceof ApiError && (e.isNetwork || e.status >= 500)) return "offline";
        return "expired";
      }
    })().finally(() => { refreshing.current = null; });
    refreshing.current = run;
    return run;
  }, [adopt, renewWorker]);

  useEffect(() => {
    configureApi({
      token: () => sessionRef.current?.accessToken ?? null,
      onUnauthorized: () => { if (sessionRef.current) void drop(true); },
      onPaymentRequired: () => setSubscriptionInactive(true),
      refresh,
    });
  }, [drop, refresh]);

  useEffect(() => {
    (async () => {
      try {
        await readPhone();
        // Only somebody with an email sign-in is taken back in. A field worker enters the PIN each time the app starts.
        const stored = await loadSession();
        if (stored) {
          const parsed = fuelSessionSchema.safeParse(JSON.parse(stored));
          // An out-of-date access token is fine while the refresh token lives: the first request renews it,
          // so a phone started without signal still opens with its saved lists and queue.
          if (parsed.success && refreshUsable(parsed.data)) {
            adopt(parsed.data);
            setStatus("signedIn");
            if (accessExpiring(parsed.data)) void refresh();
            return;
          }
          await clearSession();
        }
      } catch {
        await clearSession();
      }
      setStatus("signedOut");
    })();
  }, [adopt, readPhone, refresh]);

  // The limit without signal also holds while the app stays open; and while there is signal the last contact is kept fresh.
  useEffect(() => {
    if (!session?.worker) return;
    const userId = session.userId;
    let left: number | null = null;
    const look = async () => {
      if (sessionRef.current?.userId !== userId) return;
      const s = sessionRef.current;
      if (accessExpiring(s)) await refresh();
      if (sessionRef.current?.userId === userId && (await thisPhone.overdue(userId))) await drop(true, await thisPhone.overdueText());
    };
    const timer = setInterval(() => void look(), CHECK_EVERY_MS);
    const sub = AppState.addEventListener("change", (state) => {
      if (state !== "active") { left ??= Date.now(); return; }
      const away = left === null ? 0 : Date.now() - left;
      left = null;
      if (phone?.shared && away > SHARED_LOCK_MS) void drop(false, "Enter your PIN again. This phone is shared.");
      else void look();
    });
    return () => { clearInterval(timer); sub.remove(); };
  }, [session?.userId, session?.worker, phone?.shared, drop, refresh]);

  const signIn = useCallback(async (input: LoginInput) => {
    const next = await loginFuel(input, await getDeviceId());
    await saveSession(JSON.stringify(next));
    await saveTenantSlug(input.tenantSlug.trim().toLowerCase());
    setExpired(false);
    setNotice(null);
    setSubscriptionInactive(false);
    adopt(next);
    setStatus("signedIn");
  }, [adopt]);

  const registerPhone = useCallback(async (code: string) => {
    await thisPhone.register(code, phoneModel());
    setNotice(null);
    await readPhone();
  }, [readPhone]);

  const signInWithPin = useCallback(async (staffNo: string, pin: string) => {
    try {
      const next = await thisPhone.signIn(staffNo, pin);
      setExpired(false);
      setNotice(null);
      setSubscriptionInactive(false);
      adopt(next);
      setStatus("signedIn");
    } finally {
      await readPhone();   // a blocked phone has just forgotten everything
    }
  }, [adopt, readPhone]);

  const changePin = useCallback(async (pin: string, next: string) => {
    const s = sessionRef.current;
    if (!s?.worker) return;
    await api("/api/v1/worker/pin", { method: "POST", body: { pin, newPin: next } });
    await thisPhone.pinChanged(s.userId, next);
    await refresh();   // the rights come with the new token
  }, [refresh]);

  // Local sign-out must always work. Queued writes stay on the phone under their owner's id and are sent on that person's next sign-in.
  const signOut = useCallback(async () => {
    const current = sessionRef.current;
    // Stop this person's alerts on this phone while the sign-in still works. Offline, the next person to sign in here takes the token over.
    if (current) { try { await unregisterPushToken(await getDeviceId()); } catch { /* best effort */ } }
    // The session of a field worker stays on the server, so that what they saved can still be sent; to act as them somebody needs the PIN.
    if (current && !current.worker) { try { await logoutFuel(current.refreshToken); } catch { /* offline: the server-side token expires on its own */ } }
    setNotice(null);
    await drop(false);
  }, [drop]);

  const value = useMemo(() => ({ status, session, expired, notice, subscriptionInactive, phone, people, signIn, registerPhone, signInWithPin, changePin, signOut }),
    [status, session, expired, notice, subscriptionInactive, phone, people, signIn, registerPhone, signInWithPin, changePin, signOut]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}
