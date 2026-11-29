// The VAT201 return of one VAT period: what the books say, what the preparer adds, the boxes, and what stops the period closing.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import {
  BOX_ROWS, FIELDS, type EntryForm, type Vat201Return,
  emptyForm, formFromEntries, formProblem, isDirty, payableText, payloadFromForm, reopenProblem,
} from "./vat201.logic"

export interface PanelPeriod { id: string; periodStart: string; periodEnd: string; status: string }

const fmtR = (n: number) => `R ${(n ?? 0).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const fmtDt = (d: string) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const apiMessage = (e: unknown, fallback: string) =>
  (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

const box: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginTop: 20 }
const btn: React.CSSProperties = { padding: "7px 14px", border: "none", borderRadius: 7, fontSize: 12, fontWeight: 700, cursor: "pointer",
  background: "var(--hf-violet)", color: "var(--hf-text-on-solid)" }
const plain: React.CSSProperties = { padding: "7px 14px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 12, cursor: "pointer",
  background: "var(--hf-surface)", color: "var(--hf-text-secondary)" }

export default function Vat201Panel({ period, onRequestClose, onDismiss, onChanged }: {
  period: PanelPeriod
  onRequestClose: () => void
  onDismiss: () => void
  onChanged: () => void
}) {
  const qc = useQueryClient()
  const canManage = usePermission("ACCOUNTING_MANAGE")
  const canClose = usePermission("ACCOUNTING_ADMIN")
  const canReopen = usePermission("ACCOUNTING_PERIOD_REOPEN")
  const url = `/api/v1/accounting/vat-periods/${period.id}`
  const key = ["vat201-return", period.id]

  const { data, isLoading, error: loadError } = useQuery<Vat201Return>({
    queryKey: key,
    queryFn: async () => (await apiClient.get(`${url}/vat201`)).data?.data as Vat201Return,
  })

  const [form, setForm] = useState<EntryForm>(emptyForm())
  const [notice, setNotice] = useState("")
  const [problem, setProblem] = useState("")
  const [reason, setReason] = useState("")
  const [reopening, setReopening] = useState(false)

  // Reset the boxes to what the server holds whenever a fresh copy arrives (adjusting state while rendering, not in an effect).
  const [seen, setSeen] = useState<Vat201Return | undefined>(undefined)
  if (data && data !== seen) { setSeen(data); setForm(formFromEntries(data.entries)) }

  const refresh = () => { qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["vat-periods"] }); onChanged() }
  const failed = (fallback: string) => (e: unknown) => { setNotice(""); setProblem(apiMessage(e, fallback)) }

  const save = useMutation({
    mutationFn: () => apiClient.put(`${url}/vat201-entries`, payloadFromForm(form)),
    onSuccess: () => { setProblem(""); setNotice(attached ? "Saved. The attached figures were cleared: attach again." : "Saved."); refresh() },
    onError: failed("The entries could not be saved."),
  })
  const attach = useMutation({
    mutationFn: () => apiClient.post(`${url}/attach-vat201`),
    onSuccess: () => { setProblem(""); setNotice("The VAT201 was attached."); refresh() },
    onError: failed("The VAT201 could not be attached."),
  })
  const reopen = useMutation({
    mutationFn: () => apiClient.post(`${url}/reopen`, { reason: reason.trim() }),
    onSuccess: () => { setProblem(""); setReopening(false); setReason(""); setNotice("The period is open again."); refresh() },
    onError: failed("The period could not be reopened."),
  })

  const attached = !!data?.attachedAt
  const open = (data?.status ?? period.status) === "OPEN"
  const closed = (data?.status ?? period.status) === "CLOSED"
  const typed = formProblem(form)
  const dirty = data ? isDirty(form, data.entries) : false
  const why = reopenProblem(reason)

  return (
    <section aria-label="VAT201 return" style={box}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
        <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-violet-text)" }}>
          VAT201 return: {fmtDt(period.periodStart)} – {fmtDt(period.periodEnd)}
        </div>
        <button style={plain} onClick={onDismiss}>Hide</button>
      </div>

      {isLoading && <div style={{ color: "var(--hf-text-faint)" }}>Loading...</div>}
      {loadError && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 13 }}>{apiMessage(loadError, "The return could not be loaded.")}</div>}

      {data && (<>
        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 12 }}>
          The books show output VAT {fmtR(data.ledgerOutputVat)} and input VAT {fmtR(data.ledgerInputVat)} for the period at {data.ratePercent}%.
          Enter what the books cannot tell: the boxes are worked out from these and the ledger.
          {attached && <> Attached {fmtDt(data.attachedAt!)}.</>}
        </div>

        {notice && <div role="status" style={{ padding: "8px 12px", marginBottom: 10, borderRadius: 8, fontSize: 12,
          background: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)" }}>{notice}</div>}
        {problem && <div role="alert" style={{ padding: "8px 12px", marginBottom: 10, borderRadius: 8, fontSize: 12,
          background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)" }}>{problem}</div>}

        {(["output", "input"] as const).map(group => (
          <fieldset key={group} disabled={!open || !canManage} style={{ border: "1px solid var(--hf-border-subtle)", borderRadius: 8, marginBottom: 12, padding: "8px 12px" }}>
            <legend style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase" }}>
              {group === "output" ? "Output: what you supplied" : "Input: what was supplied to you"}
            </legend>
            {FIELDS.filter(f => f.group === group).map(f => (
              <div key={f.key} style={{ display: "grid", gridTemplateColumns: "1fr 140px", gap: 12, alignItems: "center", padding: "5px 0" }}>
                <label htmlFor={`vat201-${f.key}`} style={{ fontSize: 12, color: "var(--hf-text)" }}>
                  <strong>Box {f.box}</strong> {f.title}
                  <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{f.hint}</div>
                </label>
                <input id={`vat201-${f.key}`} inputMode="decimal" disabled={!open || !canManage} value={form[f.key]}
                  onChange={e => { const v = e.target.value; setForm(p => ({ ...p, [f.key]: v })) }}
                  style={{ padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, textAlign: "right" }} />
              </div>
            ))}
          </fieldset>
        ))}
        {typed && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 8 }}>{typed}</div>}

        <table style={{ width: "100%", borderCollapse: "collapse", marginTop: 8 }} aria-label="VAT201 boxes">
          <tbody>
            {BOX_ROWS.map(r => (
              <tr key={r.box} style={{ borderBottom: "1px solid var(--hf-border-subtle)", fontWeight: r.total ? 800 : 400 }}>
                <td style={{ padding: "5px 8px", fontSize: 12, width: 48 }}>{r.box}</td>
                <td style={{ padding: "5px 8px", fontSize: 12 }}>{r.title}</td>
                <td style={{ padding: "5px 8px", fontSize: 12, textAlign: "right" }}>{fmtR(data.boxes[r.key])}</td>
              </tr>
            ))}
          </tbody>
        </table>
        <div style={{ fontSize: 12, marginTop: 6, color: "var(--hf-text-secondary)" }}>Box 20: {payableText(data.boxes.b20)}</div>

        {[["Cannot be worked out yet", data.problems, "danger"], ["Check", data.warnings, "warning"],
          ["Cannot close yet", open ? data.closeProblems : [], "warning"]].map(([title, items, tone]) =>
          (items as string[]).length > 0 && (
            <div key={title as string} style={{ marginTop: 12, padding: "8px 12px", borderRadius: 8, fontSize: 12,
              background: `var(--hf-${tone}-soft)`, color: `var(--hf-${tone}-text${tone === "warning" ? "-deep" : ""})` }}>
              <strong>{title as string}</strong>
              <ul style={{ margin: "4px 0 0 16px", padding: 0 }}>{(items as string[]).map(i => <li key={i}>{i}</li>)}</ul>
            </div>
          ))}

        <div style={{ display: "flex", gap: 8, marginTop: 14, flexWrap: "wrap" }}>
          {open && canManage && (
            <button style={btn} disabled={save.isPending || !!typed || !dirty} onClick={() => { setNotice(""); setProblem(""); save.mutate() }}>
              {save.isPending ? "Saving..." : "Save entries"}
            </button>
          )}
          {open && canManage && (
            <button style={btn} disabled={attach.isPending || dirty || data.problems.length > 0}
              title={dirty ? "Save your entries first" : undefined}
              onClick={() => { setNotice(""); setProblem(""); attach.mutate() }}>
              {attach.isPending ? "Attaching..." : attached ? "Attach again" : "Attach VAT201"}
            </button>
          )}
          {open && canClose && (
            <button style={btn} disabled={dirty} title={dirty ? "Save your entries first" : undefined} onClick={onRequestClose}>Close period…</button>
          )}
          {closed && canReopen && !reopening && (
            <button style={plain} onClick={() => { setNotice(""); setProblem(""); setReopening(true) }}>Reopen period…</button>
          )}
        </div>

        {closed && reopening && (
          <div style={{ marginTop: 12, padding: "12px 14px", borderRadius: 8, background: "var(--hf-warning-soft)", fontSize: 12 }}>
            <label htmlFor="vat201-reopen-reason" style={{ fontWeight: 700 }}>Why is this period being reopened?</label>
            <textarea id="vat201-reopen-reason" value={reason} onChange={e => setReason(e.target.value)} rows={2}
              style={{ width: "100%", boxSizing: "border-box", marginTop: 4, padding: 8, borderRadius: 8, border: "1.5px solid var(--hf-border)" }} />
            {reason.length > 0 && why && <div style={{ color: "var(--hf-danger-text)" }}>{why}</div>}
            <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
              <button style={btn} disabled={!!why || reopen.isPending} onClick={() => reopen.mutate()}>
                {reopen.isPending ? "Reopening..." : "Reopen"}
              </button>
              <button style={plain} onClick={() => { setReopening(false); setReason("") }}>Cancel</button>
            </div>
          </div>
        )}
      </>)}
    </section>
  )
}
