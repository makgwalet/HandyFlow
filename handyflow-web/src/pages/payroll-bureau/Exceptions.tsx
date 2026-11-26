// Exception workspace: what the run checks found on every open run. Warnings can be explained with a reason the reviewer sees;
// blocking problems stay until they are fixed on the run.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { ExceptionWorkspace, ExceptionItem } from "../../types/payExceptions.types"
import type { BureauView } from "./BureauDashboard"
import { Table, Empty, ErrorBox, StatusBadge } from "./ui"
import { INK, MUTED, inputStyle, btnPrimary, btnSecondary, btnLink, rowStyle, cellStyle, card, pageTitle, fmtD } from "./uiStyles"
import { filterExceptions, consultantsOf, reasonProblem, type ExceptionFilter } from "./exceptionHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

export function BureauExceptionsPage({ go }: { go: (v: BureauView, client?: string, tab?: string) => void }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; data?: ExceptionWorkspace; error?: string } | null>(null)
  const [filter, setFilter] = useState<ExceptionFilter>("attention")
  const [consultant, setConsultant] = useState("all")
  useEffect(() => {
    payrollBureauApi.getExceptions()
      .then(data => setLoaded({ version, data }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load the exceptions") }))
  }, [version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)
  const data = cur?.data

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <h1 style={pageTitle}>Exceptions</h1>
        <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>
          What the run checks found on runs that are still being worked on. Fix a problem on the run and it clears here. A warning that is fine can be explained; the reviewer sees your reason.
        </p>
      </div>
      {!cur ? <Empty text="Loading…" /> : cur.error || !data ? <ErrorBox text={cur.error ?? "Could not load the exceptions"} /> : (
        <>
          <div style={{ display: "flex", gap: 12, flexWrap: "wrap" as const, marginBottom: 14 }}>
            <Count label="Must fix" value={data.blocking} />
            <Count label="To look at" value={data.open} />
            <Count label="Explained" value={data.explained} />
          </div>
          <div style={{ display: "flex", gap: 10, marginBottom: 12, flexWrap: "wrap" as const }}>
            <label style={{ fontSize: 12, color: MUTED }}>Show{" "}
              <select aria-label="Show" value={filter} onChange={e => setFilter(e.target.value as ExceptionFilter)} style={{ ...inputStyle, width: "auto" }}>
                <option value="attention">Needs attention</option>
                <option value="explained">Explained</option>
                <option value="all">All</option>
              </select>
            </label>
            <label style={{ fontSize: 12, color: MUTED }}>Consultant{" "}
              <select aria-label="Consultant" value={consultant} onChange={e => setConsultant(e.target.value)} style={{ ...inputStyle, width: "auto" }}>
                <option value="all">Everyone</option>
                {consultantsOf(data.items).map(c => <option key={c.id} value={c.id}>{c.name}</option>)}
                <option value="none">No consultant</option>
              </select>
            </label>
          </div>
          <List items={filterExceptions(data.items, filter, consultant)} go={go} onChanged={reload} />
        </>
      )}
    </div>
  )
}

function Count({ label, value }: { label: string; value: number }) {
  return <div style={{ ...card, padding: "10px 16px", minWidth: 110 }}><div style={{ fontSize: 22, fontWeight: 800, color: INK }}>{value}</div><div style={{ fontSize: 12, color: MUTED }}>{label}</div></div>
}

function List({ items, go, onChanged }: { items: ExceptionItem[]; go: (v: BureauView, client?: string, tab?: string) => void; onChanged: () => void }) {
  if (items.length === 0) return <Empty text="Nothing to show. Every open run is clear." />
  return (
    <Table headers={["Client", "Run", "Problem", "Consultant", ""]}>
      {items.map(i => (
        <tr key={i.id} style={rowStyle}>
          <td style={cellStyle}>{i.clientName ?? "—"}</td>
          <td style={cellStyle}>
            <div>{i.runNumber ?? "—"}</div>
            <div style={{ fontSize: 11.5, color: MUTED }}>Pays {fmtD(i.payDate)}</div>
            {i.runStatus && <StatusBadge status={i.runStatus} />}
          </td>
          <td style={cellStyle}>
            <strong style={{ color: i.severity === "BLOCK" ? "var(--hf-danger-text, #b91c1c)" : "var(--hf-warning-text)" }}>
              {i.severity === "BLOCK" ? "Must fix: " : "Look at: "}
            </strong>{i.message}
            {i.status === "EXPLAINED" && (
              <div style={{ fontSize: 12, color: MUTED, marginTop: 4 }}>
                Explained{i.explainedByName ? ` by ${i.explainedByName}` : ""}: {i.note}
              </div>
            )}
          </td>
          <td style={cellStyle}>{i.consultantName ?? "—"}</td>
          <td style={{ ...cellStyle, whiteSpace: "nowrap" as const }}>
            <Actions item={i} onChanged={onChanged} />
            <button style={btnLink} onClick={() => go("clients", i.clientId, "payruns")}>Open client</button>
          </td>
        </tr>
      ))}
    </Table>
  )
}

function Actions({ item, onChanged }: { item: ExceptionItem; onChanged: () => void }) {
  const [editing, setEditing] = useState(false)
  const [note, setNote] = useState("")
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState("")
  const run = async (fn: () => Promise<unknown>, fallback: string) => {
    setBusy(true); setError("")
    try { await fn(); setEditing(false); setNote(""); onChanged() }
    catch (e) { setError(message(e, fallback)) }
    finally { setBusy(false) }
  }
  if (item.severity === "BLOCK") return null
  if (item.status === "EXPLAINED") {
    return <><button style={btnLink} disabled={busy} onClick={() => run(() => payrollBureauApi.reopenException(item.id), "Could not reopen")}>Reopen</button>{error && <span role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12 }}>{error}</span>}</>
  }
  if (!editing) return <button style={btnLink} onClick={() => setEditing(true)}>Explain</button>
  const problem = reasonProblem(note)
  return (
    <div style={{ display: "grid", gap: 6, minWidth: 240, marginBottom: 6, whiteSpace: "normal" as const }}>
      <input aria-label="Reason" style={inputStyle} value={note} maxLength={1000} placeholder="Why is this fine?" onChange={e => setNote(e.target.value)} />
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12 }}>{error}</div>}
      <div style={{ display: "flex", gap: 6 }}>
        <button style={btnPrimary} disabled={busy || !!problem} onClick={() => run(() => payrollBureauApi.explainException(item.id, note.trim()), "Could not save the reason")}>Save reason</button>
        <button style={btnSecondary} onClick={() => { setEditing(false); setNote(""); setError("") }}>Cancel</button>
      </div>
    </div>
  )
}
