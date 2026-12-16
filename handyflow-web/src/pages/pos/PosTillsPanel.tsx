// Tills (named counters) and the "several tills" switch. Needs POS_ADMIN to change anything; the server enforces that.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"

export interface Till { id: string; code: string; name: string; active: boolean }

function message(e: unknown): string {
  return (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || "That did not work."
}

export default function PosTillsPanel({ multiTill, onChanged }: { multiTill: boolean; onChanged: () => void }) {
  const [tills, setTills] = useState<Till[]>([])
  const [code, setCode] = useState("")
  const [name, setName] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = () =>
    apiClient.get("/api/v1/pos/tills").then((r) => setTills(r.data?.data ?? r.data ?? [])).catch(() => setError("Could not load tills."))

  useEffect(() => { load() }, [])

  async function run(action: () => Promise<unknown>, after?: () => void) {
    setBusy(true); setError(null)
    try { await action(); await load(); after?.() } catch (e) { setError(message(e)) } finally { setBusy(false) }
  }

  const add = () => run(() => apiClient.post("/api/v1/pos/tills", { code, name }), () => { setCode(""); setName("") })
  const toggleActive = (t: Till) => run(() => apiClient.put(`/api/v1/pos/tills/${t.id}`, { active: !t.active }))
  const setMulti = (on: boolean) => run(() => apiClient.post("/api/v1/pos/tills/multi-till", { enabled: on }), onChanged)

  return (
    <fieldset style={{ border: "none", padding: 0, margin: "16px 0 0" }}>
      <legend style={{ fontSize: 11, fontWeight: 700, marginBottom: 8 }}>Tills</legend>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 8 }}>
        <input type="checkbox" checked={multiTill} disabled={busy} onChange={(e) => setMulti(e.target.checked)} />
        Several tills trade at the same time, each with its own cash session
      </label>
      <p style={{ fontSize: 11, opacity: 0.7, margin: "0 0 8px" }}>
        Turn on only when no cash session is open. Each counter then picks which till it is.
      </p>

      {tills.length === 0 && <p style={{ fontSize: 12 }}>No tills yet.</p>}
      <ul style={{ listStyle: "none", padding: 0, margin: "0 0 8px" }}>
        {tills.map((t) => (
          <li key={t.id} style={{ display: "flex", justifyContent: "space-between", fontSize: 13, padding: "4px 0", opacity: t.active ? 1 : 0.5 }}>
            <span>{t.code} · {t.name}{t.active ? "" : " (retired)"}</span>
            <button type="button" disabled={busy} onClick={() => toggleActive(t)} style={{ fontSize: 12 }}>
              {t.active ? "Retire" : "Bring back"}
            </button>
          </li>
        ))}
      </ul>

      <div style={{ display: "flex", gap: 8 }}>
        <input placeholder="Code (T1)" value={code} onChange={(e) => setCode(e.target.value)} style={{ width: 90 }} />
        <input placeholder="Name (Front counter)" value={name} onChange={(e) => setName(e.target.value)} style={{ flex: 1 }} />
        <button type="button" disabled={busy || !code.trim() || !name.trim()} onClick={add}>Add till</button>
      </div>
      {error && <p style={{ color: "#b91c1c", fontSize: 12, marginTop: 6 }}>{error}</p>}
    </fieldset>
  )
}
