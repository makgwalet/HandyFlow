// One page per client: the latest policies, quote requests, claims, complaints and fees, then the onboarding checklist, contact notes and people,
// and the change history. It shows what is already recorded and works out nothing new. Quick actions open the same forms the other screens use.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Btn, Dialog, Empty, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, money } from "../insurance/parts"
import { STATUS_LABEL } from "../insurance/insurance.logic"
import { BASE, useLookups } from "./lookups"
import { OnboardingPanel } from "./OnboardingPanel"
import { ClientProfilePanel } from "./ClientProfilePanel"
import { PeoplePanel } from "./ClientRelations"
import { AdvicePanel } from "./AdvicePanel"
import HistoryDialog from "./HistoryDialog"
import { RequestDialog } from "./QuotesTab"
import { FeeDialog } from "./FeesTab"
import { STATUSES as CLAIM_STATUSES } from "./claims.logic"
import { STATUSES as COMPLAINT_STATUSES } from "./complaints.logic"
import { STATUSES as FEE_STATUSES } from "./fees.logic"
import { FREQUENCIES, LINES, STEPS, labelOf } from "./quotes.logic"
import { cutNote, findClients, overviewLine, searchHint } from "./client360.logic"

interface Ov {
  client: { id: string; clientName: string; clientType: string; contactName: string | null; contactEmail: string | null; contactPhone: string | null; active: boolean }
  policies: { id: string; policyNumber: string | null; quoteReference: string | null; lineOfBusiness: string; status: string; expiryDate: string | null; premiumAmount: number | null; premiumFrequency: string | null; insurerName: string }[]
  quoteRequests: { id: string; lineOfBusiness: string; description: string; status: string; quoteCount: number }[]
  claims: { id: string; policyNumber: string | null; incidentDate: string; status: string }[]
  complaints: { id: string; receivedOn: string; subject: string; status: string }[]
  fees: { id: string; feeTypeName: string; amount: number; chargedOn: string; status: string }[]
}
const LATEST = 10

export default function Client360Tab() {
  const { clients } = useLookups()
  const [q, setQ] = useState(""), [open, setOpen] = useState<{ id: string; name: string } | null>(null)
  const found = findClients(clients, q)
  return (
    <div>
      <SectionTitle>Find a client</SectionTitle>
      <div style={{ ...card, marginBottom: 8 }}>
        <Input label="Client or contact name" value={q} onChange={setQ} autoFocus />
        <div style={muted}>{searchHint(q, found.length)} You see only the clients your access allows.</div>
      </div>
      {found.length > 0 && (
        <div style={{ ...card, padding: 0, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Client</th><th style={th}>Contact</th><th /></tr></thead>
            <tbody>{found.map(c => (
              <tr key={c.id} style={{ opacity: c.active ? 1 : 0.6 }}>
                <td style={td}>{c.clientName}{!c.active && <> <Pill tone="neutral">Inactive</Pill></>}</td>
                <td style={td}>{c.contactName ?? ""}</td>
                <td style={{ ...td, textAlign: "right" }}><Btn small onClick={() => setOpen({ id: c.id, name: c.clientName })}>Open</Btn></td>
              </tr>))}</tbody></table>
        </div>)}
      {open && <Client360 clientId={open.id} name={open.name} onClose={() => setOpen(null)} />}
    </div>
  )
}

export function Client360({ clientId, name, onClose }: { clientId: string; name: string; onClose: () => void }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [quick, setQuick] = useState<"quote" | "fee" | null>(null), [history, setHistory] = useState(false)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-overview", clientId], queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/overview`)).data as Ov })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-overview", clientId] })
  return (
    <Dialog title={name} onClose={onClose} width={1000} footer={<Btn onClick={onClose}>Close</Btn>}>
      {isError ? <Empty>Could not load this client. You may not have access to it.</Empty> : isLoading || !data ? <Empty>Loading…</Empty> : (
        <div>
          <div style={{ marginBottom: 8 }}>
            {!data.client.active && <><Pill tone="neutral">Inactive</Pill>{" "}</>}
            <span style={muted}>{[data.client.contactName, data.client.contactEmail, data.client.contactPhone].filter(Boolean).join(" · ")}</span>
          </div>
          <div style={{ marginBottom: 8 }}>{overviewLine(data)}</div>
          <div style={{ marginBottom: 12 }}>
            {canWrite && <><Btn small kind="primary" onClick={() => setQuick("quote")}>Request quotes</Btn>{" "}<Btn small onClick={() => setQuick("fee")}>Record a fee</Btn>{" "}</>}
            <Btn small onClick={() => setHistory(true)}>Change history</Btn>
            <div style={muted}>Add a contact note or a needs or advice record below. Policies, claims and complaints are changed on their own screens.</div>
          </div>
          <Block title="Policies" empty="No policies yet." rows={data.policies.length} note={cutNote(data.policies.length, LATEST, "policies")}
            head={["Policy", "Cover", "Insurer", "Expires", "Premium", "Status"]}>
            {data.policies.map(p => <tr key={p.id}>
              <td style={td}>{p.policyNumber ?? p.quoteReference ?? "Quote"}</td><td style={td}>{labelOf(LINES, p.lineOfBusiness)}</td><td style={td}>{p.insurerName}</td>
              <td style={td}>{p.expiryDate ? day(p.expiryDate) : ""}</td>
              <td style={td}>{p.premiumAmount != null ? `${money(p.premiumAmount)} ${p.premiumFrequency ? labelOf(FREQUENCIES, p.premiumFrequency).toLowerCase() : ""}` : ""}</td>
              <td style={td}><Pill tone="neutral">{STATUS_LABEL[p.status] ?? p.status}</Pill></td></tr>)}
          </Block>
          <Block title="Quote requests" empty="No quote requests." rows={data.quoteRequests.length} note={cutNote(data.quoteRequests.length, LATEST, "quote requests")} head={["For", "Cover", "Quotes", "Step"]}>
            {data.quoteRequests.map(r => <tr key={r.id}><td style={td}>{r.description}</td><td style={td}>{labelOf(LINES, r.lineOfBusiness)}</td><td style={td}>{r.quoteCount}</td><td style={td}><Pill tone="neutral">{labelOf(STEPS, r.status)}</Pill></td></tr>)}
          </Block>
          <Block title="Claims" empty="No claims." rows={data.claims.length} note={cutNote(data.claims.length, LATEST, "claims")} head={["Policy", "Incident", "Status"]}>
            {data.claims.map(k => <tr key={k.id}><td style={td}>{k.policyNumber ?? ""}</td><td style={td}>{day(k.incidentDate)}</td><td style={td}><Pill tone="neutral">{labelOf(CLAIM_STATUSES, k.status)}</Pill></td></tr>)}
          </Block>
          <Block title="Complaints" empty="No complaints." rows={data.complaints.length} note={cutNote(data.complaints.length, LATEST, "complaints")} head={["Received", "Subject", "Status"]}>
            {data.complaints.map(k => <tr key={k.id}><td style={td}>{day(k.receivedOn)}</td><td style={td}>{k.subject}</td><td style={td}><Pill tone="neutral">{labelOf(COMPLAINT_STATUSES, k.status)}</Pill></td></tr>)}
          </Block>
          <Block title="Fees" empty="No fees." rows={data.fees.length} note={cutNote(data.fees.length, LATEST, "fees")} head={["Fee", "Charged", "Amount", "Status"]}>
            {data.fees.map(f => <tr key={f.id}><td style={td}>{f.feeTypeName}</td><td style={td}>{day(f.chargedOn)}</td><td style={{ ...td, textAlign: "right" }}>{money(f.amount)}</td><td style={td}><Pill tone="neutral">{labelOf(FEE_STATUSES, f.status)}</Pill></td></tr>)}
          </Block>
          <ClientProfilePanel clientId={clientId} />
          <AdvicePanel clientId={clientId} />
          <OnboardingPanel clientId={clientId} />
          <PeoplePanel clientId={clientId} />
        </div>)}
      {quick === "quote" && <RequestDialog clientId={clientId} onClose={() => setQuick(null)} onSaved={refresh} />}
      {quick === "fee" && <FeeDialog f={null} clientId={clientId} onClose={() => setQuick(null)} onSaved={refresh} />}
      {history && <HistoryDialog entityType="CLIENT" entityId={clientId} onClose={() => setHistory(false)} />}
    </Dialog>
  )
}

function Block({ title, empty, rows, note, head, children }: { title: string; empty: string; rows: number; note: string; head: string[]; children: React.ReactNode }) {
  return (
    <div style={{ marginBottom: 12 }}>
      <div style={{ fontWeight: 600, marginBottom: 4 }}>{title}</div>
      {rows === 0 ? <div style={muted}>{empty}</div> : (
        <div style={{ ...card, padding: 0, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}><thead><tr>{head.map(h => <th key={h} style={th}>{h}</th>)}</tr></thead><tbody>{children}</tbody></table>
        </div>)}
      {note && <div style={muted}>{note}</div>}
    </div>
  )
}
