// POS setup checklist and settings history (POS-2). A new business confirms the checklist before its first sale;
// a business that already trades can switch the recommended controls on in one step. Uses the app's API client.

import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"

export interface SetupItem { key: string; label: string; ok: boolean; blocking: boolean; detail: string }
export interface SetupChecklist { confirmed: boolean; canConfirm: boolean; items: SetupItem[] }
export interface SettingChange { changedAt: string | null; changedByName: string | null; setting: string; oldValue: string | null; newValue: string | null; source: string }

async function call<T>(path: string, method: "GET" | "POST"): Promise<T> {
  try {
    const res = await apiClient.request({ url: `/api/v1/pos/settings/${path}`, method })
    return (res.data?.data ?? res.data) as T
  } catch (e) {
    const msg = (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message
    throw new Error(msg || "That did not work.")
  }
}

export default function PosSetupPanel({ onChanged }: { onChanged: () => void }) {
  const [list, setList] = useState<SetupChecklist | null>(null)
  const [history, setHistory] = useState<SettingChange[] | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try { setList(await call<SetupChecklist>("checklist", "GET")) } catch (e) { setError((e as Error).message) }
  }, [])
  useEffect(() => { void load() }, [load])

  const act = async (path: "confirm-setup" | "safe-profile") => {
    if (path === "safe-profile" && !window.confirm("Switch on the recommended controls? Limits you already set are kept. Cash-up figures and ledger posting change from the next sale.")) return
    setBusy(true); setError(null)
    try { await call(path, "POST"); await load(); setHistory(null); onChanged() } catch (e) { setError((e as Error).message) } finally { setBusy(false) }
  }
  const showHistory = async () => {
    setError(null)
    try { setHistory(await call<SettingChange[]>("history?limit=50", "GET")) } catch (e) { setError((e as Error).message) }
  }

  if (!list) return error ? <div role="alert" style={{ color: "#b00020", fontSize: 12 }}>{error}</div> : null
  const bad = list.items.filter((i) => !i.ok)
  return (
    <div style={{ marginTop: 16, padding: 10, border: "1px solid var(--hf-border, #ccc)", borderRadius: 6 }}>
      <div style={{ fontSize: 11, fontWeight: 700, marginBottom: 4 }}>Setup checklist</div>
      {!list.confirmed && (
        <div style={{ fontSize: 12, marginBottom: 6 }}>
          Selling is switched off until an administrator confirms this checklist.
        </div>
      )}
      <ul style={{ listStyle: "none", padding: 0, margin: 0, fontSize: 12 }}>
        {list.items.map((i) => (
          <li key={i.key} style={{ margin: "3px 0" }}>
            <span aria-hidden>{i.ok ? "✔" : i.blocking ? "✖" : "•"}</span> {i.label}
            <span style={{ display: "block", marginLeft: 18, fontSize: 11, opacity: 0.65 }}>{i.detail}</span>
          </li>
        ))}
      </ul>
      <div style={{ marginTop: 8, display: "flex", gap: 8, flexWrap: "wrap" }}>
        {!list.confirmed && (
          <button type="button" disabled={busy || !list.canConfirm} onClick={() => act("confirm-setup")}>Confirm setup</button>
        )}
        {bad.length > 0 && (
          <button type="button" disabled={busy} onClick={() => act("safe-profile")}>Switch on recommended controls</button>
        )}
        <button type="button" onClick={showHistory}>Settings history</button>
      </div>
      {error && <div role="alert" style={{ color: "#b00020", fontSize: 12, marginTop: 6 }}>{error}</div>}
      {history && (
        <div style={{ marginTop: 8, fontSize: 11 }}>
          {history.length === 0 ? "No changes recorded yet." : (
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <tbody>
                {history.map((h, n) => (
                  <tr key={n}>
                    <td>{h.changedAt ? new Date(h.changedAt).toLocaleString("en-ZA") : ""}</td>
                    <td>{h.changedByName ?? "—"}</td>
                    <td>{h.setting}</td>
                    <td>{h.oldValue ?? "—"} → {h.newValue ?? "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}
    </div>
  )
}
