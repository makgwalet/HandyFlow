import { API_BASE_URL } from "@/config/env";

/** Envelope every HandyFlow endpoint returns. */
export interface ApiEnvelope<T> {
  success: boolean;
  message?: string;
  data?: T;
  errorCode?: string;
}

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    /** The server's own name for the problem, such as MFA_REQUIRED. */
    readonly code?: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
  /** Sign-in expired or was revoked. */
  get isUnauthorized(): boolean { return this.status === 401; }
  /** The company's Fuel subscription is not active. Nothing the driver does can fix it. */
  get isPaymentRequired(): boolean { return this.status === 402; }
  /** This user may not do this. */
  get isForbidden(): boolean { return this.status === 403; }
  /** No signal, DNS failure or timeout. */
  get isNetwork(): boolean { return this.status === 0; }
}

type TokenProvider = () => string | null;

/** What a try at renewing the sign-in came to. "offline" is not a refusal: the phone keeps the session and its queue. */
export type RefreshOutcome = "refreshed" | "expired" | "offline";

let tokenProvider: TokenProvider = () => null;
let onUnauthorized: () => void = () => undefined;
let onPaymentRequired: () => void = () => undefined;
let offset: number | null = null;
/** Server time minus the time of this phone, to the second, from the last answer. */
export const serverOffset = (): number | null => offset;

let refresher: () => Promise<RefreshOutcome> = async () => "expired";

export function configureApi(opts: {
  token: TokenProvider;
  /** Called when the sign-in is over for good (refresh refused). */
  onUnauthorized: () => void;
  /** Called when the company's Fuel subscription is not active (402). */
  onPaymentRequired?: () => void;
  /** Renews the access token. Called once for a 401, and the request is sent again if it says "refreshed". */
  refresh?: () => Promise<RefreshOutcome>;
}): void {
  tokenProvider = opts.token;
  onUnauthorized = opts.onUnauthorized;
  onPaymentRequired = opts.onPaymentRequired ?? (() => undefined);
  refresher = opts.refresh ?? (async () => "expired");
}

interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  body?: unknown;
  /** A multipart upload (photos). Sent as is; the platform sets the content type and boundary. */
  form?: FormData;
  /** Skip the bearer header and the sign-out-on-401 behaviour (login). */
  anonymous?: boolean;
  signal?: AbortSignal;
  /** Send as somebody else than the person who is signed in: saved work of the one before on a shared phone. */
  token?: string;
  /** Set on the one automatic second try after a refresh. Callers never set it. */
  retried?: boolean;
}

const REQUEST_TIMEOUT_MS = 20_000;
const UPLOAD_TIMEOUT_MS = 60_000;

/** Calls the backend and returns the envelope's `data`. Network failure is status 0 so callers can queue instead of failing. */
export async function api<T>(path: string, opts: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (opts.body !== undefined) headers["Content-Type"] = "application/json";
  if (!opts.anonymous) {
    const token = opts.token ?? tokenProvider();
    if (token) headers.Authorization = `Bearer ${token}`;
  }

  const timeout = new AbortController();
  const timer = setTimeout(() => timeout.abort(), opts.form ? UPLOAD_TIMEOUT_MS : REQUEST_TIMEOUT_MS);
  opts.signal?.addEventListener("abort", () => timeout.abort());

  let response: Response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      method: opts.method ?? "GET",
      headers,
      body: opts.form ?? (opts.body === undefined ? undefined : JSON.stringify(opts.body)),
      signal: timeout.signal,
    });
  } catch {
    throw new ApiError("Cannot reach the server. Check your signal and try again.", 0);
  } finally {
    clearTimeout(timer);
  }

  const said = Date.parse(response.headers?.get("date") ?? "");
  if (!Number.isNaN(said)) offset = said - Date.now();

  let envelope: ApiEnvelope<T> | undefined;
  try {
    envelope = (await response.json()) as ApiEnvelope<T>;
  } catch {
    envelope = undefined;
  }

  if (response.status === 401 && !opts.anonymous && !opts.token && !opts.retried) {
    const outcome = await refresher();
    if (outcome === "refreshed") return api<T>(path, { ...opts, retried: true });
    if (outcome === "offline") throw new ApiError("Cannot reach the server. Check your signal and try again.", 0);
    onUnauthorized();
    throw new ApiError(envelope?.message ?? "Your sign-in has expired.", 401);
  }
  if (response.status === 402 && !opts.token) onPaymentRequired();
  if (!response.ok || envelope?.success === false) {
    if (response.status === 401 && !opts.anonymous && !opts.token) onUnauthorized();
    throw new ApiError(envelope?.message ?? `Request failed (${response.status})`, response.status, envelope?.errorCode);
  }
  return envelope?.data as T;
}
