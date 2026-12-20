// Requests to cancel a policy or lower a sum insured, waiting for a second person to approve or refuse them.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { toast } from "../../store/toast.store"
import { Btn, Empty, Pill, ReasonDialog, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { APPROVAL_STATUS_LABEL, LINES, approvalTone, approvalWho, labelOf } from "./insurance.logic"

export interface Approval {
  id: string; policyId: string; policyNumber: string; insurerName: string; lineOfBusiness: string; assetReference: string | null
  kind: string; status: string; summary: string; reason: string | null; requestedName: string | null; requestedAt: string
  decidedName: string | null; decidedAt: string | null; decisionNote: string | null; mine: boolean; canDecide: boolean
}
const BASE = "/api/v1/insurance/approvals"
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export function useApprovals(status: "PENDING" | "HISTORY") {
  return useQuery<Approval[]>({ queryKey: ["ins-approvals", status], queryFn: async () => unwrap<Approval[]>(await apiClient.get(`${BASE}?status=${status}`)) ?? [] })
}

/** A short note on one policy's window when a change to it is waiting for approval. */
export function PendingApprovals({ policyId }: { policyId: string }) {
  const { data = [] } = useApprovals("PENDING")
  const mine = data.filter(a => a.policyId === policyId)
  if (mine.length === 0) return null
  return (
    <div role="status" style={{ ...card, background: "var(--hf-warning-bg, var(--hf-surface-muted))", marginBottom: 12, fontSize: 13 }}>
      <b>Waiting for approval</b>
      {mine.map(a => <div key={a.id}>{a.summary}{a.requestedName ? ` · asked by ${a.requestedName}` : ""}</div>)}
    </div>
  )
}

export default function ApprovalsTab() {
  const qc = useQueryClient()
  const [view, setView] = useState<"PENDING" | "HISTORY">("PENDING")
  const [ask, setAsk] = useState<{ a: Approval; act: "approve" | "reject" } | null>(null)
  const { data = [], isLoading, isError } = useApprovals(view)
  const done = () => { qc.invalidateQueries({ queryKey: ["ins-approvals"] }); qc.invalidateQueries({ queryKey: ["ins-policies"] }); qc.invalidateQueries({ queryKey: ["ins-policy"] }); qc.invalidateQueries({ queryKey: ["ins-events"] }) }
  const withdraw = async (a: Approval) => {
    try { await apiClient.post(`${BASE}/${a.id}/withdraw`); toast.success("Request withdrawn"); done() }
    catch { toast.error("Could not withdraw the request") }
  }
  return (
    <div>
      <SectionTitle>Approvals</SectionTitle>
      <div style={{ ...muted, marginBottom: 10 }}>When your business asks for a second person on a cancellation or a lower sum insured, the request waits here. Nothing changes on the policy until it is approved.</div>
      <div style={{ display: "flex", gap: 8, marginBottom: 12 }}>
        <Btn small kind={view === "PENDING" ? "primary" : "secondary"} onClick={() => setView("PENDING")}>Waiting</Btn>
        <Btn small kind={view === "HISTORY" ? "primary" : "secondary"} onClick={() => setView("HISTORY")}>History</Btn>
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isLoading ? <Empty>Loading…</Empty> : isError ? <Empty>Could not load. Please try again.</Empty> : data.length === 0 ? <Empty>{view === "PENDING" ? "Nothing is waiting for approval." : "No decisions yet."}</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Request</th><th style={th}>Asked</th><th style={th}>Status</th><th style={th} /></tr></thead>
            <tbody>{data.map(a => (
              <tr key={a.id}>
                <td style={td}><b>{a.policyNumber}</b><div style={muted}>{a.insurerName} · {labelOf(LINES, a.lineOfBusiness)}{a.assetReference ? ` · ${a.assetReference}` : ""}</div></td>
                <td style={td}>{a.summary}{a.reason && <div style={muted}>{a.reason}</div>}</td>
                <td style={td}>{a.requestedName ?? "—"}<div style={muted}>{day(a.requestedAt)}</div></td>
                <td style={td}>
                  <Pill tone={approvalTone(a.status)}>{APPROVAL_STATUS_LABEL[a.status] ?? a.status}</Pill>
                  {a.status === "PENDING" ? <div style={muted}>{approvalWho(a)}</div>
                    : <div style={muted}>{a.decidedName ?? ""}{a.decidedAt ? ` · ${day(a.decidedAt)}` : ""}{a.decisionNote ? ` · ${a.decisionNote}` : ""}</div>}
                </td>
                <td style={{ ...td, whiteSpace: "nowrap" }}>
                  {a.canDecide && <><Btn small kind="primary" onClick={() => setAsk({ a, act: "approve" })}>Approve</Btn>{" "}<Btn small onClick={() => setAsk({ a, act: "reject" })}>Refuse</Btn></>}
                  {a.status === "PENDING" && a.mine && <>{" "}<Btn small onClick={() => void withdraw(a)}>Withdraw</Btn></>}
                </td>
              </tr>))}</tbody>
          </table>)}
      </div>
      {ask?.act === "approve" && (
        <ReasonDialog title={`Approve: ${ask.a.summary}`} confirm="Approve" required={false} label="Note" intro={`${ask.a.policyNumber} will be changed as soon as you approve.`}
          onSubmit={async note => { await apiClient.post(`${BASE}/${ask.a.id}/approve`, { note: note || null }); toast.success("Approved and done"); done() }} onClose={() => setAsk(null)} />)}
      {ask?.act === "reject" && (
        <ReasonDialog title={`Refuse: ${ask.a.summary}`} confirm="Refuse" danger label="Why" intro="The person who asked will see this. The policy stays as it is."
          onSubmit={async note => { await apiClient.post(`${BASE}/${ask.a.id}/reject`, { note }); toast.success("Request refused"); done() }} onClose={() => setAsk(null)} />)}
    </div>
  )
}
