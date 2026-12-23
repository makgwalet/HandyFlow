// "My pay": the signed-in person's own issued payslips, with a PDF for each. The server finds the person from the login.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtDate } from "./er.logic"
import { card, downloadLetter, errorText, plain, td, th, unwrap } from "./letters.shared"
import { Notice } from "./ErParts"
import { cleanNotes, noteHeading, ownNotesUrl, type OwnNote } from "./payslipNoteText.logic"
import { newestFirst, notLinkedText, payslipFileName, payslipTitle, rand, type MyPayslip, type SelfMe } from "./selfService.logic"

const BASE = "/api/v1/hr/me"

export default function MyPay() {
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)
  const me = useQuery<SelfMe>({ queryKey: ["hr-me"], queryFn: async () => unwrap<SelfMe>(await apiClient.get(BASE)) })
  const linked = me.data?.linked === true
  const q = useQuery<MyPayslip[]>({
    queryKey: ["hr-me-payslips"], enabled: linked,
    queryFn: async () => unwrap<MyPayslip[]>(await apiClient.get(`${BASE}/payslips`)) ?? [],
  })
  const rows = newestFirst(q.data ?? [])
  const open = async (p: MyPayslip) => {
    setBusy(p.id)
    setError(await downloadLetter(`${BASE}/payslips/${p.id}/pdf`, payslipFileName(p)))
    setBusy(null)
  }
  return (
    <div>
      <p style={{ margin: "0 0 14px", fontSize: 13, color: "var(--hf-text-muted)" }}>
        Your payslips, once each pay run has been finalised. You see only your own.
      </p>
      {me.isError && <Notice kind="error">{errorText(me.error, "Your pay could not be loaded.")}</Notice>}
      {me.data && !linked && <div style={{ ...card, padding: 14, fontSize: 13 }}>{notLinkedText(me.data)}</div>}
      {q.isError && <Notice kind="error">{errorText(q.error, "Your payslips could not be loaded.")}</Notice>}
      {error && <Notice kind="error">{error}</Notice>}
      {linked && (
        <div style={card}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Payslip</th><th style={th}>Date</th><th style={{ ...th, textAlign: "right" }}>Earnings</th><th style={{ ...th, textAlign: "right" }}>Deductions</th><th style={{ ...th, textAlign: "right" }}>Net pay</th><th style={th}></th></tr></thead>
            <tbody>
              {q.isLoading && <tr><td style={td} colSpan={6}>Loading…</td></tr>}
              {!q.isLoading && rows.length === 0 && <tr><td style={td} colSpan={6}>No payslip has been issued to you yet.</td></tr>}
              {rows.map(p => (
                <tr key={p.id}>
                  <td style={td}><strong>{payslipTitle(p)}</strong><div style={{ color: "var(--hf-text-muted)" }}>Tax year {p.taxYear}</div><OwnNotes slipId={p.id} /></td>
                  <td style={td}>{p.createdAt ? fmtDate(p.createdAt.slice(0, 10)) : "—"}</td>
                  <td style={{ ...td, textAlign: "right" }}>{rand(p.totalEarnings)}</td>
                  <td style={{ ...td, textAlign: "right" }}>{rand(p.totalDeductions)}</td>
                  <td style={{ ...td, textAlign: "right" }}><strong>{rand(p.netPay)}</strong></td>
                  <td style={td}><button onClick={() => open(p)} disabled={busy === p.id} style={plain}>{busy === p.id ? "Opening…" : "Download PDF"}</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

/** What payroll staff wrote to this person about this payslip. Nothing shows when there is no note. */
function OwnNotes({ slipId }: { slipId: string }) {
  const q = useQuery<OwnNote[]>({
    queryKey: ["hr-me-payslip-notes", slipId], retry: false,
    queryFn: async () => cleanNotes<OwnNote>(unwrap<OwnNote[]>(await apiClient.get(ownNotesUrl(slipId)))),
  })
  const rows = q.data ?? []
  if (rows.length === 0) return null
  return (
    <div style={{ marginTop: 4, fontSize: 12 }}>
      <div style={{ fontWeight: 600 }}>{noteHeading(rows.length)}</div>
      <ul aria-label="Notes from payroll" style={{ margin: "2px 0 0", paddingLeft: 16 }}>{rows.map(n => <li key={n.id}>{n.note}</li>)}</ul>
    </div>)
}
