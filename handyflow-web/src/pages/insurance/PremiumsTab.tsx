// Premium calendar: what is due, what is late, and a record of what was paid.
import { useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { filenameFrom, saveBlob } from "../../api/recipientAccess.client"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { POSTING_LABEL, PREMIUM_STATE_LABEL, groupByMonth, overdueText, payDefaults, payProblem, payRequest, postingLine, postingTone, premiumTone, spreadLine } from "./insurance.logic"
import type { PayForm } from "./insurance.logic"
import { Input, money } from "./parts"

interface Instalment { id: string; policyId: string; policyNumber: string; insurerName: string; lineOfBusiness: string; dueDate: string; amount: number; state: string; paidOn: string | null; paidAmount: number | null; reference: string | null; recordedName: string | null; daysOverdue: number; postingStatus: string | null; journalNumber: string | null; postingNote: string | null; spreadMonths: number; releasedMonths: number; apBillNumber: string | null; apBillStatus: string | null }
interface Totals { overdueCount: number; overdueAmount: number; dueSoonCount: number; dueSoonAmount: number; next30Count: number; next30Amount: number }
const BASE = "/api/v1/insurance/premiums"
const FILTERS = [["OPEN", "Not yet paid"], ["OVERDUE", "Overdue"], ["DUE_SOON", "Due this week"], ["PAID", "Paid"], ["", "Everything"]] as const
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export default function PremiumsTab() {
  const canWrite = usePermissions(["INSURANCE_PREMIUM_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const canExport = usePermissions(["INSURANCE_EXPORT", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const qc = useQueryClient()
  const [filter, setFilter] = useState<string>("OPEN")
  const [paying, setPaying] = useState<Instalment | null>(null)
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ins-premiums"] }); qc.invalidateQueries({ queryKey: ["ins-premium-totals"] }) }
  const { data = [], isLoading, isError } = useQuery<Instalment[]>({ queryKey: ["ins-premiums", filter], queryFn: async () => unwrap<Instalment[]>(await apiClient.get(BASE, { params: { state: filter || undefined } })) ?? [] })
  const totals = useQuery<Totals>({ queryKey: ["ins-premium-totals"], queryFn: async () => unwrap<Totals>(await apiClient.get(`${BASE}/totals`)) })
  const undo = useMutation({
    mutationFn: (i: Instalment) => apiClient.post(`${BASE}/${i.id}/unpay`),
    onSuccess: () => { toast.success("Put back as unpaid"); refresh() },
    onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const toBill = useMutation({
    mutationFn: (i: Instalment) => apiClient.post(`${BASE}/${i.id}/bill`),
    onSuccess: () => { toast.success("Sent to Accounts Payable as a bill"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not send it to Accounts Payable")),
  })
  const postAgain = useMutation({
    mutationFn: (i: Instalment) => apiClient.post(`${BASE}/${i.id}/post`),
    onSuccess: () => { toast.success("Posting tried again"); refresh() },
    onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const exportCsv = async () => {
    try { const r = await apiClient.get(`${BASE}/export`, { responseType: "blob" }); saveBlob(r.data as Blob, filenameFrom(r.headers?.["content-disposition"]) || "insurance-premiums.csv") }
    catch (e) { toast.error(await errorText(e, "Could not export")) }
  }
  const groups = useMemo(() => groupByMonth(data), [data])
  return (
    <div>
      <SectionTitle right={canExport ? <Btn onClick={() => void exportCsv()}>Export CSV</Btn> : undefined}>Premium calendar</SectionTitle>
      {totals.data && (
        <div style={{ ...muted, marginBottom: 10 }}>
          {totals.data.overdueCount > 0 ? <b style={{ color: "var(--hf-danger-text)" }}>{totals.data.overdueCount} overdue ({money(totals.data.overdueAmount)})</b> : "Nothing overdue"}
          {" · "}{totals.data.next30Count} due in the next 30 days ({money(totals.data.next30Amount)})
        </div>)}
      <div style={{ display: "flex", gap: 8, marginBottom: 12, flexWrap: "wrap" }}>
        {FILTERS.map(([id, label]) => <Btn key={label} small kind={filter === id ? "primary" : "secondary"} onClick={() => setFilter(id)}>{label}</Btn>)}
      </div>
      {isLoading ? <Empty>Loading…</Empty> : isError ? <Empty>Could not load the calendar. Please try again.</Empty> : data.length === 0 ? (
        <div style={card}><Empty>{filter === "OPEN" ? "Nothing waiting to be paid." : "Nothing to show."}</Empty></div>
      ) : groups.map(g => (
        <div key={g.month} style={{ marginBottom: 14 }}>
          <div style={{ fontSize: 13, fontWeight: 700, margin: "6px 0" }}>{g.month}</div>
          <div style={{ ...card, padding: 0, overflowX: "auto" }}>
            <table style={{ width: "100%", borderCollapse: "collapse" }}>
              <thead><tr><th style={th}>Due</th><th style={th}>Policy</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Status</th>{canWrite && <th style={th} />}</tr></thead>
              <tbody>{g.rows.map(r => (
                <tr key={r.id}>
                  <td style={td}>{day(r.dueDate)}</td>
                  <td style={td}><b>{r.policyNumber}</b><div style={muted}>{r.insurerName}</div></td>
                  <td style={{ ...td, textAlign: "right" }}>{money(r.amount)}</td>
                  <td style={td}><Pill tone={premiumTone(r.state)}>{PREMIUM_STATE_LABEL[r.state] ?? r.state}</Pill>
                    {r.apBillNumber && <div style={muted}>Bill {r.apBillNumber}{r.apBillStatus ? ` · ${r.apBillStatus}` : ""}</div>}
                    {r.state === "OVERDUE" && <div style={muted}>{overdueText(r.daysOverdue)}</div>}
                    {r.state === "PAID" && <div style={muted}>{day(r.paidOn)} · {money(r.paidAmount)}{r.reference ? ` · ${r.reference}` : ""}</div>}
                    {r.state === "PAID" && r.postingStatus && <div style={muted}><Pill tone={postingTone(r.postingStatus)}>{POSTING_LABEL[r.postingStatus] ?? r.postingStatus}</Pill> {postingLine(r)}{r.spreadMonths > 0 && <div>{spreadLine(r.spreadMonths, r.releasedMonths)}</div>}</div>}</td>
                  {canWrite && <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>
                    {r.state === "PAID" && r.postingStatus === "FAILED" && <><Btn small disabled={postAgain.isPending} onClick={() => postAgain.mutate(r)}>Post again</Btn>{" "}</>}
                    {(r.state === "DUE_SOON" || r.state === "OVERDUE" || r.state === "UPCOMING") && !r.apBillNumber && <><Btn small disabled={toBill.isPending} onClick={() => toBill.mutate(r)}>Send to Payables</Btn>{" "}</>}
                    {r.state === "PAID" ? <Btn small kind="ghost" disabled={undo.isPending} onClick={() => undo.mutate(r)}>Undo</Btn> : r.state !== "CANCELLED" && <Btn small kind="primary" onClick={() => setPaying(r)}>Mark paid</Btn>}
                  </td>}
                </tr>))}</tbody>
            </table>
          </div>
        </div>))}
      {paying && <PayDialog row={paying} onClose={() => setPaying(null)} onDone={() => { setPaying(null); refresh() }} />}
    </div>
  )
}

function PayDialog({ row, onClose, onDone }: { row: Instalment; onClose: () => void; onDone: () => void }) {
  const [f, setF] = useState<PayForm>(() => payDefaults(row.amount))
  const [err, setErr] = useState("")
  const set = (k: keyof PayForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const go = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${row.id}/pay`, payRequest(f)),
    onSuccess: () => { toast.success("Payment recorded"); onDone() },
    onError: async e => setErr(await errorText(e, "That did not work")),
  })
  const submit = () => { const p = payProblem(f); if (p) { setErr(p); return } setErr(""); go.mutate() }
  return (
    <Dialog title={`Premium for ${row.policyNumber}, due ${day(row.dueDate)}`} onClose={onClose} width={440}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={go.isPending} onClick={submit}>{go.isPending ? "Saving…" : "Record payment"}</Btn></>}>
      <Input label="Date paid" type="date" value={f.paidOn} onChange={set("paidOn")} />
      <Input label="Amount paid (R)" type="number" min="0" value={f.paidAmount} onChange={set("paidAmount")} hint={`Premium due: ${money(row.amount)}`} />
      <Input label="Reference" value={f.reference} onChange={set("reference")} />
      <div style={muted}>This records the payment here only. It does not pay anyone or post to Accounts.</div>
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
