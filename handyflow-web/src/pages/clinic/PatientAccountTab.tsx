// Patient account: what each visit cost, what the scheme and the patient have paid, and what is still owing.
// Charges are never added here as loose items: they come from the consultation and its claim, so the account always
// agrees with the claims and billing pages.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { CreditCard, Download } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { fmtDay } from "./briefing"
import ModalShell from "./ModalShell"
import { BORDER, Empty, GRAY, LIGHT, RED_TEXT, downloadPdf, fmtR, lbl, sinp } from "./patientFile.shared"
import { primaryBtn, smallBtn } from "./OverviewCard"
import CreditNoteRequestsPanel from "./CreditNoteRequestsPanel"
import { CREDIT_NOTE_NOTE, CREDIT_REASON_MAX, REFUND_REASON_MAX, claimStatus, creditNoteProblem, creditableOnVisit, totalCredited, isOwed, methodLabel, onAccountNote, payTowardsLabel, payableVisits, refundCounts, refundListNote, refundProblem, refundable, totalHandedBack, type Account, type AccountPayment, type AccountVisit, type CreditNote, type Refund } from "./accountView"

const unwrap = (r: any) => r?.data?.data ?? r?.data
const TONE = { ok: ["var(--hf-success-soft)", "var(--hf-success-text-strong)"], warn: ["var(--hf-warning-soft)", "var(--hf-warning-text)"],
  info: ["var(--hf-info-soft)", "var(--hf-info-text)"], muted: ["var(--hf-surface-sunken)", "var(--hf-text-muted)"],
  bad: ["var(--hf-danger-soft)", "var(--hf-danger-text)"] } as const

export default function PatientAccountTab({ patientId }: { patientId: string }) {
  const qc = useQueryClient()
  const canPay = usePermission("CLINIC_PAYMENT_CREATE")
  const canLink = usePermission("CLINIC_PAYMENT_ALLOCATE")
  const key = ["pf-account", patientId]
  const { data: acc, isLoading, isError } = useQuery<Account>({ queryKey: key, retry: false,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/clinic/patients/${patientId}/account`)) })
  const canRefund = usePermission("CLINIC_PAYMENT_REVERSE")
  const canSeeRefunds = usePermission("CLINIC_PAYMENT_READ")
  const refundsKey = ["pf-refunds", patientId]
  const { data: refunds = [] } = useQuery<Refund[]>({ queryKey: refundsKey, retry: false, enabled: canSeeRefunds,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/clinic/billing/patients/${patientId}/refunds`)) ?? [] })
  const canCredit = usePermission("CLINIC_CREDIT_NOTE_ISSUE")
  const notesKey = ["pf-credit-notes", patientId]
  const { data: notesData } = useQuery<CreditNote[]>({ queryKey: notesKey, retry: false, enabled: canSeeRefunds || canCredit,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/clinic/billing/patients/${patientId}/credit-notes`)) ?? [] })
  const notes: CreditNote[] = Array.isArray(notesData) ? notesData : []
  const [crediting, setCrediting] = useState<AccountVisit | null>(null)
  const [cn, setCn] = useState({ amount: "", reason: "" })
  const credit = useMutation({
    mutationFn: () => apiClient.post("/api/v1/clinic/billing/credit-notes", { claimId: crediting!.claimId, amount: Number(cn.amount), reason: cn.reason.trim() }),
    onSuccess: () => { setCrediting(null); setCn({ amount: "", reason: "" }); qc.invalidateQueries({ queryKey: ["pf-credit-note-requests"] }) },
  })
  const creditError = (credit.error as any)?.response?.data?.message ?? (credit.isError ? "The request could not be saved." : null)
  const [refunding, setRefunding] = useState<AccountPayment | null>(null)
  const [rf, setRf] = useState({ amount: "", bankAccountId: "", reason: "" })
  const { data: banks = [], isError: banksError } = useQuery<{ id: string; label: string }[]>({ queryKey: ["pf-refund-banks"], retry: false, enabled: refunding != null,
    queryFn: async () => unwrap(await apiClient.get("/api/v1/clinic/billing/refund-banks")) ?? [] })
  const refund = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/clinic/billing/payments/${refunding!.id}/refund`, { amount: Number(rf.amount), bankAccountId: rf.bankAccountId, reason: rf.reason.trim() }),
    onSuccess: () => { setRefunding(null); setRf({ amount: "", bankAccountId: "", reason: "" }); qc.invalidateQueries({ queryKey: refundsKey }) },
  })
  const refundError = (refund.error as any)?.response?.data?.message ?? (refund.isError ? "The refund could not be saved." : null)
  const [paying, setPaying] = useState(false)
  const [form, setForm] = useState({ amount: "", method: "CASH", reference: "", claimId: "" })
  const pay = useMutation({
    mutationFn: () => apiClient.post("/api/v1/clinic/billing/payments", { patientId, method: form.method, amount: Number(form.amount), reference: form.reference || undefined, ...(form.claimId ? { claimId: form.claimId } : {}) }),
    onSuccess: () => { setPaying(false); setForm({ amount: "", method: "CASH", reference: "", claimId: "" }); qc.invalidateQueries({ queryKey: key }) },
  })
  const link = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/clinic/billing/patients/${patientId}/payments/link-on-account`),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
  })
  const payError = (pay.error as any)?.response?.data?.message ?? (pay.isError ? "The payment could not be saved." : null)
  const amountOk = Number(form.amount) > 0

  if (isLoading) return <div style={{ color: GRAY, fontSize: 13 }}>Loading the account…</div>
  if (isError || !acc) return <div role="alert" style={{ color: RED_TEXT, fontSize: 13 }}>The account could not be loaded.</div>

  const stat = (label: string, value: string, strong = false) => (
    <div style={{ flex: "1 1 150px", padding: "12px 14px", border: `1px solid ${BORDER}`, borderRadius: 10, background: strong ? LIGHT : "var(--hf-surface)" }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: GRAY, textTransform: "uppercase", letterSpacing: "0.04em" }}>{label}</div>
      <div style={{ fontSize: strong ? 20 : 16, fontWeight: 700, color: "var(--hf-text)", marginTop: 4 }}>{value}</div>
    </div>
  )

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14, gap: 12, flexWrap: "wrap" }}>
        <div>
          <div style={{ fontSize: 15, fontWeight: 700, color: "var(--hf-text)" }}>Patient account</div>
          <div style={{ fontSize: 12, color: GRAY, marginTop: 2 }}>Charges come from each consultation and its claim. To change a charge, open the visit or its claim.</div>
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          <button type="button" style={smallBtn} onClick={() => downloadPdf(`/api/v1/clinic/billing/patients/${patientId}/statement-pdf`, `statement-${patientId}.pdf`)}>
            <Download size={12} /> Statement
          </button>
          {canPay && <button type="button" style={primaryBtn} onClick={() => setPaying(true)}><CreditCard size={13} /> Record payment</button>}
        </div>
      </div>

      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 16 }}>
        {stat("Charged", fmtR(acc.totalCharged))}
        {stat("Scheme share", fmtR(acc.schemeShare))}
        {stat("Patient share", fmtR(acc.patientShare))}
        {stat("Paid by patient", fmtR(acc.paidByPatient))}
        {stat("Balance owing", fmtR(acc.balanceOwing), true)}
      </div>
      {onAccountNote(acc) && <div style={{ fontSize: 12, color: GRAY, marginBottom: 10, display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap" }}>
        <span>R {onAccountNote(acc)}</span>
        {canLink && <button type="button" style={smallBtn} disabled={link.isPending} onClick={() => link.mutate()}>{link.isPending ? "Linking…" : "Link to the visits that owe"}</button>}
        {link.isError && <span role="alert" style={{ color: RED_TEXT }}>Could not link the payments.</span>}
      </div>}
      {acc.schemeOutstanding > 0 && <div style={{ fontSize: 12, color: GRAY, marginBottom: 10 }}>The scheme still owes {fmtR(acc.schemeOutstanding)} on submitted claims. That is not part of the patient's balance.</div>}
      {acc.visitsNotBilled > 0 && <div style={{ fontSize: 12, color: "var(--hf-warning-text)", marginBottom: 10 }}>
        {acc.visitsNotBilled} visit{acc.visitsNotBilled !== 1 ? "s have" : " has"} not been billed yet. Create the claim from the visit or on the Claims page.</div>}

      {acc.visits.length === 0 ? <Empty icon={CreditCard} msg="Nothing charged yet"><div style={{ fontSize: 13, color: GRAY, marginTop: 4 }}>Charges appear here once a consultation is billed.</div></Empty> : (
        <div style={{ border: `1px solid ${BORDER}`, borderRadius: 12, overflow: "hidden", marginBottom: 18 }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr style={{ background: LIGHT, borderBottom: `1px solid ${BORDER}` }}>
              {["Visit", "Claim", "Charged", "Scheme", "Patient", "Paid"].map(h => <th key={h} style={{ padding: "9px 12px", textAlign: "left", fontSize: 11, fontWeight: 700, color: GRAY }}>{h}</th>)}
            </tr></thead>
            <tbody>{acc.visits.map(v => {
              const st = claimStatus(v.claimStatus), tone = TONE[st.tone], owed = isOwed(v.claimStatus)
              const num = (n?: number | null) => n == null ? "—" : fmtR(n)
              const strike = !owed && v.claimStatus !== "NOT_BILLED" ? { textDecoration: "line-through", color: GRAY } : {}
              return (
                <tr key={v.consultationId} style={{ borderBottom: `1px solid ${BORDER}` }}>
                  <td style={{ padding: "10px 12px", fontSize: 13 }}>
                    <div style={{ fontWeight: 600, color: "var(--hf-text)" }}>{v.visitDate ? fmtDay(v.visitDate) : "—"}</div>
                    <div style={{ fontSize: 12, color: GRAY }}>{v.chiefComplaint || "No reason recorded"}</div>
                  </td>
                  <td style={{ padding: "10px 12px", fontSize: 12 }}>
                    <span style={{ padding: "2px 8px", borderRadius: 999, fontWeight: 600, background: tone[0], color: tone[1] }}>{st.label}</span>
                    {v.schemeName && <div style={{ color: GRAY, marginTop: 3 }}>{v.schemeName}</div>}
                    {v.claimId && v.claimStatus !== "NOT_BILLED" && (
                      <button type="button" onClick={() => downloadPdf(`/api/v1/clinic/billing/claims/${v.claimId}/patient-invoice-pdf`, `invoice-${v.claimId}.pdf`)}
                        style={{ ...smallBtn, marginTop: 4 }}>Invoice</button>)}
                    {canCredit && creditableOnVisit(v) > 0 && (
                      <button type="button" aria-label={`Ask for a credit note for the visit of ${v.visitDate ? fmtDay(v.visitDate) : "unknown date"}`}
                        onClick={() => { credit.reset(); setCn({ amount: "", reason: "" }); setCrediting(v) }}
                        style={{ ...smallBtn, marginTop: 4, marginLeft: 4 }}>Credit note</button>)}
                  </td>
                  <td style={{ padding: "10px 12px", fontSize: 13, ...strike }}>{num(v.charged)}</td>
                  <td style={{ padding: "10px 12px", fontSize: 13, ...strike }}>{num(v.schemePortion)}</td>
                  <td style={{ padding: "10px 12px", fontSize: 13, ...strike }}>{num(v.patientPortion)}</td>
                  <td style={{ padding: "10px 12px", fontSize: 13 }}>{v.paidAgainstVisit ? fmtR(v.paidAgainstVisit) : "—"}</td>
                </tr>)
            })}</tbody>
          </table>
        </div>
      )}

      <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 8 }}>Payments received</div>
      {acc.payments.length === 0 ? <div style={{ fontSize: 13, color: GRAY }}>No payments recorded.</div> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          {acc.payments.map(p => (
            <div key={p.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "8px 12px", border: `1px solid ${BORDER}`, borderRadius: 8, fontSize: 13 }}>
              <span>{p.paidAt ? fmtDay(p.paidAt) : "—"} · {methodLabel(p.method)}{p.reference ? ` · ${p.reference}` : ""}</span>
              <span style={{ display: "flex", gap: 10, alignItems: "center" }}>
                <strong>{fmtR(p.amount)}</strong>
                {canRefund && refundable(p, refunds) > 0 && (
                  <button type="button" style={smallBtn} aria-label={`Hand back money from the payment of ${fmtR(p.amount)}`}
                    onClick={() => { refund.reset(); setRf({ amount: "", bankAccountId: "", reason: "" }); setRefunding(p) }}>Hand back</button>)}
              </span>
            </div>))}
        </div>
      )}

      {refunds.length > 0 && (
        <div style={{ marginTop: 16 }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Handed back to the patient</div>
          <div style={{ fontSize: 12, color: GRAY, marginBottom: 8 }}>{refundListNote(refunds)}</div>
          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
            {refunds.map(r => (
              <div key={r.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "8px 12px", border: `1px solid ${BORDER}`, borderRadius: 8, fontSize: 13 }}>
                <span>{r.refundedAt ? fmtDay(r.refundedAt) : "—"}{r.reason ? ` · ${r.reason}` : ""}</span>
                <span style={{ display: "flex", gap: 10, alignItems: "center" }}>
                  <span style={{ fontSize: 11, color: GRAY }}>{refundCounts(r) ? "Taken off paid" : "Record only"}</span>
                  <strong>{fmtR(r.amount)}</strong>
                </span>
              </div>))}
            <div style={{ fontSize: 13, textAlign: "right" }}>Total handed back: <strong>{fmtR(totalHandedBack(refunds))}</strong></div>
          </div>
        </div>
      )}

      <CreditNoteRequestsPanel patientId={patientId} />

      {notes.length > 0 && (
        <div style={{ marginTop: 16 }}>
          <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Credit notes</div>
          <div style={{ fontSize: 12, color: GRAY, marginBottom: 8 }}>{CREDIT_NOTE_NOTE}</div>
          <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
            {notes.map(c => (
              <div key={c.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "8px 12px", border: `1px solid ${BORDER}`, borderRadius: 8, fontSize: 13 }}>
                <span>{c.label} · {c.issuedAt ? fmtDay(c.issuedAt) : "—"}{c.reason ? ` · ${c.reason}` : ""}</span>
                <span style={{ display: "flex", gap: 10, alignItems: "center" }}>
                  <strong>{fmtR(c.amount)}</strong>
                  <button type="button" style={smallBtn} aria-label={`Download credit note ${c.label}`}
                    onClick={() => downloadPdf(`/api/v1/clinic/billing/patients/${patientId}/credit-notes/${c.id}/pdf`, `credit-note-${c.label}.pdf`)}>PDF</button>
                </span>
              </div>))}
            <div style={{ fontSize: 13, textAlign: "right" }}>Total credited: <strong>{fmtR(totalCredited(notes))}</strong></div>
          </div>
        </div>
      )}

      {crediting && (() => {
        const max = creditableOnVisit(crediting)
        const problem = creditNoteProblem(cn, max)
        return (
          <ModalShell title="Ask for a credit note" onClose={() => setCrediting(null)} width={440}
            footer={<><button type="button" style={smallBtn} onClick={() => setCrediting(null)}>Cancel</button>
              <button type="button" style={{ ...primaryBtn, opacity: problem || credit.isPending ? 0.6 : 1 }} disabled={problem != null || credit.isPending} title={problem ?? undefined} onClick={() => credit.mutate()}>{credit.isPending ? "Saving…" : "Ask for credit note"}</button></>}>
            <p style={{ fontSize: 12.5, color: GRAY, margin: "0 0 10px" }}>This asks for a credit note that lowers what the patient owes on this visit. Nothing changes until a second person approves it. It does not change what the scheme owes, it cannot be changed once issued, and nothing is posted to your books from here. Up to {fmtR(max)} can be credited.</p>
            <label style={lbl} htmlFor="cn-amount">Amount (R)</label>
            <input id="cn-amount" style={sinp} type="number" min="0" step="0.01" value={cn.amount} onChange={e => setCn(f => ({ ...f, amount: e.target.value }))} />
            <label style={{ ...lbl, marginTop: 10 }} htmlFor="cn-reason">Reason (not printed)</label>
            <textarea id="cn-reason" style={{ ...sinp, minHeight: 60 }} maxLength={CREDIT_REASON_MAX} value={cn.reason} onChange={e => setCn(f => ({ ...f, reason: e.target.value }))} />
            {creditError && <div role="alert" style={{ color: RED_TEXT, fontSize: 13, marginTop: 8 }}>{creditError}</div>}
          </ModalShell>)
      })()}

      {refunding && (() => {
        const max = refundable(refunding, refunds)
        const problem = refundProblem(rf, max)
        return (
          <ModalShell title="Hand money back" onClose={() => setRefunding(null)} width={440}
            footer={<><button type="button" style={smallBtn} onClick={() => setRefunding(null)}>Cancel</button>
              <button type="button" style={{ ...primaryBtn, opacity: problem || refund.isPending ? 0.6 : 1 }} disabled={problem != null || refund.isPending} title={problem ?? undefined} onClick={() => refund.mutate()}>{refund.isPending ? "Saving…" : "Record refund"}</button></>}>
            <p style={{ fontSize: 12.5, color: GRAY, margin: "0 0 10px" }}>This records money you have handed back to the patient. Nothing is paid out from here, and a refund cannot be changed afterwards. Up to {fmtR(max)} can still be handed back from this payment.</p>
            <label style={lbl} htmlFor="rf-amount">Amount (R)</label>
            <input id="rf-amount" style={sinp} type="number" min="0" step="0.01" value={rf.amount} onChange={e => setRf(f => ({ ...f, amount: e.target.value }))} />
            <label style={{ ...lbl, marginTop: 10 }} htmlFor="rf-bank">Bank account the money left</label>
            <select id="rf-bank" style={sinp} value={rf.bankAccountId} onChange={e => setRf(f => ({ ...f, bankAccountId: e.target.value }))}>
              <option value="">Choose…</option>{banks.map(b => <option key={b.id} value={b.id}>{b.label}</option>)}
            </select>
            {banksError && <div role="alert" style={{ color: RED_TEXT, fontSize: 12, marginTop: 4 }}>The bank accounts could not be loaded.</div>}
            <label style={{ ...lbl, marginTop: 10 }} htmlFor="rf-reason">Reason</label>
            <textarea id="rf-reason" style={{ ...sinp, minHeight: 60 }} maxLength={REFUND_REASON_MAX} value={rf.reason} onChange={e => setRf(f => ({ ...f, reason: e.target.value }))} />
            {refundError && <div role="alert" style={{ color: RED_TEXT, fontSize: 13, marginTop: 8 }}>{refundError}</div>}
          </ModalShell>)
      })()}

      {paying && (
        <ModalShell title="Record payment" onClose={() => setPaying(false)} width={420}
          footer={<><button type="button" style={smallBtn} onClick={() => setPaying(false)}>Cancel</button>
            <button type="button" style={{ ...primaryBtn, opacity: amountOk && !pay.isPending ? 1 : 0.6 }} disabled={!amountOk || pay.isPending} onClick={() => pay.mutate()}>Save payment</button></>}>
          <label style={lbl}>Amount (R)</label>
          <input aria-label="Amount" style={sinp} type="number" min="0" step="0.01" value={form.amount} onChange={e => setForm(f => ({ ...f, amount: e.target.value }))} />
          <label style={{ ...lbl, marginTop: 10 }}>Method</label>
          <select aria-label="Method" style={sinp} value={form.method} onChange={e => setForm(f => ({ ...f, method: e.target.value }))}>
            <option value="CASH">Cash</option><option value="EFT">EFT</option><option value="CARD">Card</option>
          </select>
          <label style={{ ...lbl, marginTop: 10 }} htmlFor="pay-towards">Pay towards</label>
          <select id="pay-towards" style={sinp} value={form.claimId} onChange={e => setForm(f => ({ ...f, claimId: e.target.value }))}>
            <option value="">The oldest visit that owes, then the next</option>
            {payableVisits(acc).map(v => <option key={v.claimId!} value={v.claimId!}>{payTowardsLabel(v, fmtDay, fmtR)}</option>)}
          </select>
          <label style={{ ...lbl, marginTop: 10 }}>Reference (optional)</label>
          <input aria-label="Reference" style={sinp} value={form.reference} onChange={e => setForm(f => ({ ...f, reference: e.target.value }))} />
          {payError && <div role="alert" style={{ color: RED_TEXT, fontSize: 13, marginTop: 8 }}>{payError}</div>}
        </ModalShell>
      )}
    </div>
  )
}
