// Draft financial statements worked out from the latest trial balances and a layout the firm sets for the engagement's statement lines.
// A draft for the firm to complete: it has no notes, accounting policies or disclosures, and it is not stored.
import { Fragment, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { FS_CLASS, fsLineProblem, money, ratioText, statementRatios, statementsCsv } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }
const num: React.CSSProperties = { textAlign: "right", fontVariantNumeric: "tabular-nums", padding: "3px 8px", fontSize: 13 }

interface Line { id: string; caption: string; cls: string; section: string; sortOrder: number; tagElement?: string | null }
interface Pair { current: number | null; prior: number | null }
interface Section { label: string; cls: string; items: { caption: string; current: number | null; prior: number | null }[]; total: Pair }
interface Draft { hasCurrent: boolean; hasPrior: boolean; position: Section[]; profit: Section[]; unclassified: string[]
  totals: { assets: Pair; liabilities: Pair; equity: Pair; result: Pair; equityAndLiabilities: Pair; difference: Pair; income: Pair; expenses: Pair } }
const empty = { caption: "", cls: "ASSET", section: "", order: "", tag: "" }
const amt = (n: number | null) => (n === null || n === undefined ? "–" : money(n))

function Block({ title, sections, extra }: { title: string; sections: Section[]; extra?: { label: string; value: Pair }[] }) {
  return (
    <div style={{ marginBottom: 14 }}>
      <h4 style={{ fontSize: 13, margin: "0 0 4px" }}>{title}</h4>
      <table style={{ borderCollapse: "collapse", width: "100%", maxWidth: 620 }}>
        <thead><tr><th style={{ textAlign: "left", fontSize: 12, padding: "3px 8px" }}> </th><th style={{ ...num, fontSize: 12 }}>Current year</th><th style={{ ...num, fontSize: 12 }}>Prior year</th></tr></thead>
        <tbody>
          {sections.map(s => (
            <Fragment key={s.cls + s.label}>
              <tr><td colSpan={3} style={{ fontSize: 12, fontWeight: 700, padding: "6px 8px 2px" }}>{s.label}</td></tr>
              {s.items.map(i => <tr key={s.label + i.caption}><td style={{ padding: "3px 8px 3px 20px", fontSize: 13 }}>{i.caption}</td><td style={num}>{amt(i.current)}</td><td style={num}>{amt(i.prior)}</td></tr>)}
              <tr><td style={{ padding: "3px 8px", fontSize: 13, fontWeight: 600 }}>Total {s.label.toLowerCase()}</td><td style={{ ...num, fontWeight: 600 }}>{amt(s.total.current)}</td><td style={{ ...num, fontWeight: 600 }}>{amt(s.total.prior)}</td></tr>
            </Fragment>))}
          {(extra ?? []).map(e => <tr key={e.label}><td style={{ padding: "5px 8px", fontSize: 13, fontWeight: 700 }}>{e.label}</td><td style={{ ...num, fontWeight: 700 }}>{amt(e.value.current)}</td><td style={{ ...num, fontWeight: 700 }}>{amt(e.value.prior)}</td></tr>)}
        </tbody>
      </table>
    </div>
  )
}

export function StatementsSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [f, setF] = useState(empty)
  const [editing, setEditing] = useState<string | null>(null)
  const lines = useQuery<Line[]>({ queryKey: ["ap-fs-lines", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/statement-lines`)) ?? [] })
  const draft = useQuery<Draft>({ queryKey: ["ap-fs-draft", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/statements`)) })
  const done = () => { setError(null); setEditing(null); setF(empty); qc.invalidateQueries({ queryKey: ["ap-fs-lines", id] }); qc.invalidateQueries({ queryKey: ["ap-fs-draft", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const body = () => ({ caption: f.caption.trim(), cls: f.cls, section: f.section.trim(), sortOrder: f.order.trim() === "" ? null : Number(f.order), tagElement: f.tag.trim() === "" ? null : f.tag.trim() })
  const save = useMutation({ mutationFn: () => editing ? apiClient.put(`${BASE}/${id}/statement-lines/${editing}`, body()) : apiClient.post(`${BASE}/${id}/statement-lines`, body()), onSuccess: done, onError: fail })
  const remove = useMutation({ mutationFn: (lid: string) => apiClient.delete(`${BASE}/${id}/statement-lines/${lid}`), onSuccess: done, onError: fail })
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const rows = Array.isArray(lines.data) ? lines.data : []
  const d = draft.data && Array.isArray(draft.data.position) ? draft.data : null
  const problem = fsLineProblem(f.caption, f.section, f.order, f.tag)
  const download = () => {
    if (!d) return
    const url = URL.createObjectURL(new Blob([statementsCsv(d)], { type: "text/csv" }))
    const a = document.createElement("a"); a.href = url; a.download = "draft-statements.csv"; a.click(); URL.revokeObjectURL(url)
  }
  return (
    <section>
      <h3 style={h3}>Draft financial statements</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {draft.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the draft statements. Please try again.</p>}
      {d && !d.hasCurrent && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Import a current-year trial balance and set out the statement lines below to see a draft.</p>}
      {d && d.hasCurrent && d.position.length === 0 && d.profit.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>Set out the statement lines below (using the captions from the account map) to build the draft.</p>}
      {d && (d.position.length > 0 || d.profit.length > 0) && (
        <>
          <Block title="Statement of financial position" sections={d.position} extra={[{ label: "Profit or loss for the year (from the statement below)", value: d.totals.result }, { label: "Total equity and liabilities", value: d.totals.equityAndLiabilities }, { label: "Total assets less equity and liabilities", value: d.totals.difference }]} />
          <Block title="Statement of profit or loss" sections={d.profit} extra={[{ label: "Profit or loss for the year", value: d.totals.result }]} />
          {(d.totals.difference.current ?? 0) !== 0 && <p role="status" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The current-year statement of financial position does not balance by {amt(d.totals.difference.current)}. Check for unclassified lines or a trial balance that does not balance.</p>}
          <button style={btn} onClick={download}>Download as CSV</button>
          {d.hasCurrent && (
            <div style={{ marginTop: 14 }}>
              <h4 style={{ fontSize: 13, margin: "0 0 4px" }}>Ratios from the draft</h4>
              <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "0 0 6px" }}>
                Worked out from the totals above, to help decide where to ask questions; they are not conclusions. They use only the five statement classes, so there is no current ratio, which would need you to say which lines are current. A dash means it cannot be worked out.
              </p>
              <table style={{ borderCollapse: "collapse" }}>
                <thead><tr><th style={{ textAlign: "left", fontSize: 12, padding: "4px 8px" }}>Ratio</th><th style={{ textAlign: "right", fontSize: 12, padding: "4px 8px" }}>This year</th><th style={{ textAlign: "right", fontSize: 12, padding: "4px 8px" }}>Last year</th></tr></thead>
                <tbody>{statementRatios(d.totals).map(r => (
                  <tr key={r.key}>
                    <td style={{ fontSize: 13, padding: "4px 8px" }} title={r.how}>{r.label}</td>
                    <td style={{ fontSize: 13, padding: "4px 8px", textAlign: "right" }}>{ratioText(r.current, r.kind)}</td>
                    <td style={{ fontSize: 13, padding: "4px 8px", textAlign: "right" }}>{d.hasPrior && !r.key.endsWith("Change") ? ratioText(r.prior, r.kind) : "–"}</td>
                  </tr>))}</tbody>
              </table>
              {(d.totals.difference.current ?? 0) !== 0 && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>These ratios use a draft that does not balance, so treat them with care.</p>}
            </div>
          )}
        </>)}
      {d && d.unclassified.length > 0 && <p style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Not in the draft because they are not laid out below: {d.unclassified.join(", ")}.</p>}

      <h4 style={{ fontSize: 13, margin: "12px 0 4px" }}>Layout of the statement lines</h4>
      {rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No lines laid out yet.</p>}
      {rows.map(l => (
        <div key={l.id} style={{ fontSize: 13, padding: "4px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
          <strong>{l.caption}</strong> · {FS_CLASS[l.cls]} · under {l.section} · order {l.sortOrder}{l.tagElement ? <> · tagged {l.tagElement}</> : null}
          {open && <> <button style={btn} onClick={() => { setEditing(l.id); setF({ caption: l.caption, cls: l.cls, section: l.section, order: String(l.sortOrder), tag: l.tagElement ?? "" }) }}>Edit {l.caption}</button> <button style={btn} onClick={() => remove.mutate(l.id)}>Remove {l.caption}</button></>}
        </div>))}
      {open && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Statement line" style={inp} placeholder="Caption from the account map" value={f.caption} onChange={e => setF({ ...f, caption: e.target.value })} />
          <select aria-label="Line class" style={inp} value={f.cls} onChange={e => setF({ ...f, cls: e.target.value })}>{Object.entries(FS_CLASS).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
          <input aria-label="Heading" style={inp} placeholder="Heading, e.g. Current assets" value={f.section} onChange={e => setF({ ...f, section: e.target.value })} />
          <input aria-label="Taxonomy element" style={{ ...inp, width: 220 }} placeholder="Taxonomy element (optional)" value={f.tag} onChange={e => setF({ ...f, tag: e.target.value })} />
          <input aria-label="Order" style={{ ...inp, width: 80 }} inputMode="numeric" placeholder="Order" value={f.order} onChange={e => setF({ ...f, order: e.target.value })} />
          <button style={btn} disabled={!!problem || save.isPending} onClick={() => save.mutate()}>{editing ? "Save changes" : "Add line"}</button>
          {editing && <button style={btn} onClick={() => { setEditing(null); setF(empty) }}>Cancel entry</button>}
          {problem && f.caption.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</span>}
        </div>)}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The statements are worked out from the latest current and prior trial balances each time you open this; nothing is stored, so they follow the trial balance and the layout. Assets and expenses show as they are, liabilities, equity and income with the sign turned. The headings and their order are yours. This is a draft for the firm and client to complete: it has no notes, accounting policies, directors' report or disclosures, and no filing file. The taxonomy element is only a note of what you will report the line under; copy it from the filing taxonomy, it is not checked against it.</p>
    </section>
  )
}
