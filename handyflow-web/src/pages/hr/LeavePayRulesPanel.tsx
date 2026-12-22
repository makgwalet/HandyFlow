// "Pay during leave": what the company pays for maternity, paternity, study and parental leave. Full pay until a company chooses.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import {
  MODE_LABEL, NOT_CHOSEN_NOTE, canSetLeavePay, formFor, leavePayBody, leavePayProblem, ruleTypeLabel, unchanged,
  type LeavePayRuleForm, type LeavePayRuleRow,
} from "./leavePayRules.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }

function Row({ row, canSet }: { row: LeavePayRuleRow; canSet: boolean }) {
  const qc = useQueryClient()
  const [form, setForm] = useState<LeavePayRuleForm>(formFor(row))
  const [error, setError] = useState("")
  const [saved, setSaved] = useState(false)
  const save = useMutation({
    mutationFn: async () => unwrap<LeavePayRuleRow[]>(await apiClient.put(`/api/v1/hr/leave-pay-rules/${row.leaveType}`, leavePayBody(form))),
    onSuccess: () => { setError(""); setSaved(true); setForm(f => ({ ...f, reason: "" })); qc.invalidateQueries({ queryKey: ["hr-leave-pay-rules"] }) },
    onError: (e: any) => { setSaved(false); setError(e?.response?.data?.message ?? "The rule could not be saved.") },
  })
  const problem = leavePayProblem(form)
  const same = unchanged(row, form)
  const id = `lpr-${row.leaveType}`
  return (
    <div style={{ padding: "12px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
      <div style={{ fontWeight: 700 }}>{ruleTypeLabel(row.leaveType)}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "2px 0 8px" }}>{row.chosen ? row.summary : NOT_CHOSEN_NOTE}</div>
      {canSet && (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          <div>
            <label htmlFor={`${id}-mode`} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Pay</label>
            <select id={`${id}-mode`} value={form.mode} style={field} onChange={e => { setSaved(false); setForm(f => ({ ...f, mode: e.target.value })) }}>
              {Object.entries(MODE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </div>
          {form.mode === "PERCENT" && (
            <div>
              <label htmlFor={`${id}-pct`} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>% of pay</label>
              <input id={`${id}-pct`} inputMode="decimal" value={form.percent} style={{ ...field, width: 80 }} onChange={e => { setSaved(false); setForm(f => ({ ...f, percent: e.target.value })) }} />
            </div>
          )}
          <div style={{ flex: "1 1 220px" }}>
            <label htmlFor={`${id}-why`} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason for the change</label>
            <input id={`${id}-why`} value={form.reason} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(false); setForm(f => ({ ...f, reason: e.target.value })) }} />
          </div>
          <button type="button" disabled={!!problem || same || save.isPending} aria-label={`Save ${ruleTypeLabel(row.leaveType)} rule`} onClick={() => save.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer",
              background: problem || same ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
        </div>
      )}
      {canSet && !same && problem && form.reason.trim() !== "" && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>Saved. It applies to pay runs calculated from now on.</div>}
    </div>
  )
}

export default function LeavePayRulesPanel({ permissions }: { permissions: string[] }) {
  const canSet = canSetLeavePay(permissions)
  const q = useQuery<LeavePayRuleRow[]>({
    queryKey: ["hr-leave-pay-rules"],
    queryFn: async () => unwrap<LeavePayRuleRow[]>(await apiClient.get("/api/v1/hr/leave-pay-rules")) ?? [],
  })
  const rows = Array.isArray(q.data) ? q.data : []
  return (
    <section style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 16 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 15 }}>Pay during leave</h3>
      <p style={{ margin: "0 0 8px", fontSize: 12, color: "var(--hf-text-muted)" }}>
        What your company pays during maternity, paternity, study and parental leave. Until you choose, all of it is paid in full. Unpaid leave is always deducted.
        A change applies to pay runs calculated afterwards; a run already finalised is not changed. Check the right rule for your company with a payroll or labour adviser.
      </p>
      {q.isError && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The leave pay rules could not be loaded.</div>}
      {q.isLoading && <div style={{ fontSize: 13 }}>Loading…</div>}
      {rows.map(r => <Row key={r.leaveType + (r.setAt ?? "")} row={r} canSet={canSet} />)}
      {!canSet && rows.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only someone with payroll configuration access can change these.</div>}
    </section>
  )
}
