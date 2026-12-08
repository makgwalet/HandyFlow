// src/pages/accountant/ClientSearchSelect.tsx
// Pick a client by typing part of a name or a registration, tax or VAT number. Asks the server for 20 matches at a
// time, so a practice with thousands of clients does not load them all into the page.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"

export const SEARCH_DELAY_MS = 250
export const MIN_SEARCH_CHARS = 2

/** The text to send to the server, or null when it is too short to be worth a request. */
export function searchTerm(typed: string): string | null {
  const t = typed.trim()
  return t.length >= MIN_SEARCH_CHARS ? t : null
}

/** Search results without the clients that are not wanted (already in the group, the client itself, …). */
export function withoutExcluded(rows: any[], exclude?: Set<string>): any[] {
  return exclude && exclude.size ? rows.filter(r => !exclude.has(r.id)) : rows
}

interface Props {
  value: string
  valueName?: string
  onChange: (id: string, name: string) => void
  placeholder?: string
  style?: React.CSSProperties
  exclude?: Set<string>
}

export default function ClientSearchSelect({ value, valueName, onChange, placeholder = "Search for a client…", style, exclude }: Props) {
  const [typed, setTyped] = useState("")
  const [open, setOpen] = useState(false)
  const [rows, setRows] = useState<any[]>([])
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const q = searchTerm(typed)
    if (!q) { setRows([]); setFailed(false); return }
    let stale = false
    const t = setTimeout(async () => {
      setBusy(true)
      try {
        const r = await apiClient.get(`/api/v1/accountant/clients`, { params: { q, size: 20, page: 0 } })
        const p = r.data?.data ?? r.data
        if (!stale) { setRows(Array.isArray(p) ? p : p?.content ?? []); setFailed(false) }
      } catch { if (!stale) { setRows([]); setFailed(true) } }
      finally { if (!stale) setBusy(false) }
    }, SEARCH_DELAY_MS)
    return () => { stale = true; clearTimeout(t) }
  }, [typed])

  const box: React.CSSProperties = { padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, outline: "none", background: "var(--hf-surface)", minWidth: 260, ...style }
  if (value && !open) {
    return (
      <span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}>
        <span style={{ ...box, display: "inline-block" }}>{valueName || "Selected client"}</span>
        <button type="button" onClick={() => { setOpen(true); setTyped("") }} style={{ padding: "6px 10px", cursor: "pointer" }}>Change</button>
      </span>
    )
  }
  return (
    <span style={{ position: "relative", display: "inline-block" }}>
      <input value={typed} onChange={e => { setTyped(e.target.value); setOpen(true) }} placeholder={placeholder} style={box} autoFocus={open} />
      {open && searchTerm(typed) && (
        <div style={{ position: "absolute", zIndex: 20, left: 0, right: 0, background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 8, maxHeight: 260, overflowY: "auto" }}>
          {busy && <div style={{ padding: 8, fontSize: 12 }}>Searching…</div>}
          {!busy && failed && <div style={{ padding: 8, fontSize: 12 }}>Could not search. Try again.</div>}
          {!busy && !failed && withoutExcluded(rows, exclude).length === 0 && <div style={{ padding: 8, fontSize: 12 }}>No client matches.</div>}
          {withoutExcluded(rows, exclude).map((c: any) => (
            <button key={c.id} type="button" onClick={() => { onChange(c.id, c.tradingName); setOpen(false); setTyped("") }}
              style={{ display: "block", width: "100%", textAlign: "left", padding: "7px 10px", background: "none", border: "none", cursor: "pointer", fontSize: 13 }}>
              {c.tradingName}{c.vatNumber ? <span style={{ color: "var(--hf-text-secondary)" }}> · VAT {c.vatNumber}</span> : null}
            </button>))}
        </div>)}
      {value && <button type="button" onClick={() => { setOpen(false); setTyped("") }} style={{ marginLeft: 6, padding: "6px 10px", cursor: "pointer" }}>Cancel</button>}
    </span>
  )
}
