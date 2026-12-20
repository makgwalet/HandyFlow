// POS-9c: promotions v1. A percentage off, from a start day, optionally to an end day, optionally from a smallest quantity,
// for chosen items or all items. The server applies them in every sale; the till shows them when it prices the cart.

import { useCallback, useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"

interface Item { catalogueItemId: string; name: string }
interface Promo { id: string; name: string; discountPct: number; minQty: number; allItems: boolean; items: Item[]; startsOn: string; endsOn?: string | null; active: boolean; runningToday: boolean }
interface CatItem { id: string; name: string }

const msg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || fallback
const unwrap = <T,>(r: { data?: { data?: T } | T }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const th = { textAlign: "left" as const, padding: "6px 8px", fontSize: 12, borderBottom: "1px solid var(--hf-border)" }
const td = { padding: "6px 8px", fontSize: 13 }
const today = () => new Date().toLocaleDateString("en-CA", { timeZone: "Africa/Johannesburg" })

export default function PosPromotions() {
  const canManage = usePermissions(["POS_MANAGE", "POS_ADMIN"])
  const [rows, setRows] = useState<Promo[]>([])
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [name, setName] = useState("")
  const [pct, setPct] = useState("")
  const [minQty, setMinQty] = useState("1")
  const [all, setAll] = useState(true)
  const [from, setFrom] = useState(today())
  const [to, setTo] = useState("")
  const [chosen, setChosen] = useState<Item[]>([])
  const [q, setQ] = useState("")
  const [catalogue, setCatalogue] = useState<CatItem[]>([])

  const load = useCallback(async () => {
    try { setRows(unwrap<Promo[]>(await apiClient.get("/api/v1/pos/promotions")) ?? []) } catch (e) { setError(msg(e, "Promotions could not be loaded.")) }
  }, [])
  useEffect(() => { void load() }, [load])
  useEffect(() => {
    if (all || catalogue.length > 0) return
    apiClient.get("/api/v1/catalogue/items").then((r) => {
      const p = unwrap<unknown>(r)
      const arr = Array.isArray(p) ? p : Array.isArray((p as { content?: unknown })?.content) ? (p as { content: CatItem[] }).content : []
      setCatalogue(arr as CatItem[])
    }).catch(() => setError("The catalogue could not be loaded."))
  }, [all, catalogue.length])

  const matches = q.trim().length >= 2 ? catalogue.filter((i) => i.name?.toLowerCase().includes(q.trim().toLowerCase()) && !chosen.some((c) => c.catalogueItemId === i.id)).slice(0, 6) : []

  const save = async () => {
    setError(null); setNotice(null)
    try {
      await apiClient.post("/api/v1/pos/promotions", {
        name: name.trim(), discountPct: Number(pct), minQty: Number(minQty), allItems: all, items: all ? [] : chosen,
        startsOn: from, endsOn: to || null, active: true,
      })
      setNotice("Promotion saved."); setName(""); setPct(""); setMinQty("1"); setChosen([]); setTo(""); void load()
    } catch (e) { setError(msg(e, "The promotion could not be saved.")) }
  }
  const stop = async (id: string) => {
    setError(null); setNotice(null)
    try { await apiClient.post(`/api/v1/pos/promotions/${id}/stop`, {}); setNotice("Promotion stopped."); void load() } catch (e) { setError(msg(e, "Could not stop it.")) }
  }

  return (
    <div style={{ maxWidth: 900 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 16 }}>Promotions</h3>
      <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 12px" }}>
        A percentage off while the promotion runs. The best one applies to each line; promotions are never added to a cashier's own discount or to each other. Sales already made keep their discount.
      </p>
      {error && <div role="alert" style={{ color: "var(--hf-danger, #b00020)", marginBottom: 8 }}>{error}</div>}
      {notice && <div role="status" style={{ marginBottom: 8 }}>{notice}</div>}

      <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: 16 }}>
        <thead><tr><th style={th}>Promotion</th><th style={th}>Off</th><th style={th}>From qty</th><th style={th}>Applies to</th><th style={th}>Runs</th><th style={th} /></tr></thead>
        <tbody>
          {rows.length === 0 && <tr><td style={td} colSpan={6}>No promotions yet.</td></tr>}
          {rows.map((p) => (
            <tr key={p.id}>
              <td style={td}>{p.name}{p.runningToday ? " (running today)" : !p.active ? " (stopped)" : ""}</td>
              <td style={td}>{p.discountPct}%</td>
              <td style={td}>{p.minQty}</td>
              <td style={td}>{p.allItems ? "All items" : `${p.items.length} item${p.items.length === 1 ? "" : "s"}`}</td>
              <td style={td}>{p.startsOn}{p.endsOn ? ` to ${p.endsOn}` : " onwards"}</td>
              <td style={td}>{canManage && p.active && <button type="button" onClick={() => void stop(p.id)}>Stop</button>}</td>
            </tr>
          ))}
        </tbody>
      </table>

      {canManage && (
        <fieldset style={{ border: "1px solid var(--hf-border)", padding: 12 }}>
          <legend style={{ fontSize: 13 }}>New promotion</legend>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
            <label style={{ fontSize: 12 }}>Name<br /><input aria-label="Promotion name" value={name} onChange={(e) => setName(e.target.value)} maxLength={100} /></label>
            <label style={{ fontSize: 12 }}>Percent off<br /><input aria-label="Percent off" type="number" min="0" max="90" step="0.01" value={pct} onChange={(e) => setPct(e.target.value)} style={{ width: 90 }} /></label>
            <label style={{ fontSize: 12 }}>Smallest quantity<br /><input aria-label="Smallest quantity" type="number" min="0" step="1" value={minQty} onChange={(e) => setMinQty(e.target.value)} style={{ width: 90 }} /></label>
            <label style={{ fontSize: 12 }}>Starts<br /><input aria-label="Starts" type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
            <label style={{ fontSize: 12 }}>Ends (optional)<br /><input aria-label="Ends" type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
          </div>
          <label style={{ fontSize: 13, display: "block", margin: "8px 0" }}><input type="checkbox" checked={all} onChange={(e) => setAll(e.target.checked)} /> All items</label>
          {!all && (
            <div style={{ marginBottom: 8 }}>
              <input aria-label="Find an item" placeholder="Find an item…" value={q} onChange={(e) => setQ(e.target.value)} />
              {matches.map((m) => <div key={m.id}><button type="button" onClick={() => { setChosen([...chosen, { catalogueItemId: m.id, name: m.name }]); setQ("") }}>Add {m.name}</button></div>)}
              <div style={{ fontSize: 12, marginTop: 4 }}>
                {chosen.map((c) => <span key={c.catalogueItemId} style={{ marginRight: 8 }}>{c.name} <button type="button" aria-label={`Remove ${c.name}`} onClick={() => setChosen(chosen.filter((x) => x.catalogueItemId !== c.catalogueItemId))}>×</button></span>)}
              </div>
            </div>
          )}
          <button type="button" onClick={() => void save()} disabled={!name.trim() || !pct}>Save promotion</button>
        </fieldset>
      )}
    </div>
  )
}
