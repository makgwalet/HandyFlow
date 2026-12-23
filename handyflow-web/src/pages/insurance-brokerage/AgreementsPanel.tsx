// Insurer commission agreements and the commission each policy term is expected to earn. Records only: nothing here posts to accounting.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { LINES } from "./quotes.logic"
import { Input, Pick, money } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { agreementProblem } from "./commission.logic"
import { clawbackProblem, canTakeBack, clawbackProposalUrl, differenceLabel, proposalFill, riskLabel, type ClawbackProposal } from "./statements.logic"

interface Agreement { id: string; insurerName: string; lineOfBusiness: string | null; ratePct: number; effectiveFrom: string; effectiveTo: string | null; active: boolean }
interface Expected { id: string; policyNumber: string | null; insurerName: string; amount: number; received: number; clawedBack: number; policyStatus: string; ratePct: number; rateSource: string; status: string }
const SOURCE: Record<string, string> = { POLICY: "Policy", AGREEMENT: "Agreement", CLIENT_DEFAULT: "Client default" }

export default function AgreementsPanel() {
  const qc = useQueryClient()
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const [claw, setClaw] = useState<Expected | null>(null)
  const { insurers } = useLookups()
  const agreements = useQuery({ queryKey: ["ib-agreements"], queryFn: async () => (await apiClient.get(`${BASE}/commission-agreements`)).data as Agreement[] })
  const expected = useQuery({ queryKey: ["ib-expected"], queryFn: async () => (await apiClient.get(`${BASE}/expected-commissions`)).data as Expected[] })
  const [f, setF] = useState({ insurerId: "", line: "", ratePct: "", from: "", to: "" }), [err, setErr] = useState("")
  const problem = agreementProblem({ insurerId: f.insurerId, ratePct: f.ratePct, from: f.from, to: f.to })
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/commission-agreements`, { insurerId: f.insurerId, lineOfBusiness: f.line || null, ratePct: Number(f.ratePct), effectiveFrom: f.from, effectiveTo: f.to || null }),
    onSuccess: () => { toast.success("Agreement added"); setF({ insurerId: "", line: "", ratePct: "", from: "", to: "" }); qc.invalidateQueries({ queryKey: ["ib-agreements"] }) },
    onError: async e => setErr(await errorText(e, "Could not add the agreement")),
  })
  const end = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/commission-agreements/${id}/end`, { endDate: new Date().toISOString().slice(0, 10) }),
    onSuccess: () => { toast.success("Agreement ended"); qc.invalidateQueries({ queryKey: ["ib-agreements"] }) },
    onError: async e => toast.error(await errorText(e, "Could not end the agreement")),
  })
  const ag = agreements.data ?? [], ex = expected.data ?? []
  const open = ex.filter(e => e.status === "EXPECTED").reduce((s, e) => s + e.amount, 0)
  return (
    <div style={{ marginTop: 20 }}>
      <SectionTitle>Insurer commission agreements</SectionTitle>
      <div style={{ ...muted, marginBottom: 8, lineHeight: 1.5 }}>What each insurer has agreed to pay you. A policy's own rate wins, then the agreement, then the client's default. To change a rate, end the old agreement and add a new one.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto", marginBottom: 12 }}>
        {agreements.isError ? <Empty>Could not load the agreements.</Empty> : ag.length === 0 ? <Empty>No agreements yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Insurer</th><th style={th}>Cover</th><th style={th}>Rate</th><th style={th}>From</th><th style={th}>To</th><th style={th} /></tr></thead>
            <tbody>{ag.map(a => (
              <tr key={a.id}>
                <td style={td}>{a.insurerName}</td><td style={td}>{a.lineOfBusiness ?? "All covers"}</td><td style={td}>{a.ratePct}%</td>
                <td style={td}>{day(a.effectiveFrom)}</td><td style={td}>{a.effectiveTo ? day(a.effectiveTo) : "Open"}</td>
                <td style={td}>{isAdmin && !a.effectiveTo && <Btn onClick={() => end.mutate(a.id)} disabled={end.isPending}>End today</Btn>}</td>
              </tr>))}</tbody>
          </table>)}
      </div>
      {isAdmin && (
        <div style={{ ...card, marginBottom: 12 }}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <Pick label="Insurer" value={f.insurerId} onChange={v => { setF({ ...f, insurerId: v }); setErr("") }} blank="Choose…" options={insurers.filter(i => i.active).map(i => [i.id, i.name] as const)} />
            <Pick label="Cover" value={f.line} onChange={v => setF({ ...f, line: v })} blank="All covers" options={LINES} />
            <Input label="Rate (%)" type="number" min="0" max="100" step="0.01" value={f.ratePct} onChange={v => setF({ ...f, ratePct: v })} />
            <Input label="From" type="date" value={f.from} onChange={v => setF({ ...f, from: v })} />
            <Input label="To (optional)" type="date" value={f.to} onChange={v => setF({ ...f, to: v })} />
            <Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add agreement"}</Btn>
          </div>
          {err && <ErrorLine text={err} />}
        </div>)}
      <SectionTitle>Commission expected from insurers</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>Worked out when a policy is activated or renewed. A record only: nothing is posted to accounting. Still expected: {money(open)}</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {expected.isError ? <Empty>Could not load the expected commission.</Empty> : ex.length === 0 ? <Empty>Nothing expected yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th><th style={th}>Rate</th><th style={th}>Source</th><th style={th}>Expected</th><th style={th}>Taken back</th><th style={th}>Received</th><th style={th}>Difference</th><th style={th}>Status</th><th style={th} /></tr></thead>
            <tbody>{ex.map(e => (
              <tr key={e.id}><td style={td}>{e.policyNumber ?? "—"}</td><td style={td}>{e.insurerName}</td><td style={td}>{e.ratePct}%</td>
                <td style={td}>{SOURCE[e.rateSource] ?? e.rateSource}</td><td style={td}>{money(e.amount)}</td><td style={td}>{e.clawedBack > 0 ? money(e.clawedBack) : "—"}</td><td style={td}>{money(e.received)}</td><td style={td}>{e.status === "VOID" ? "—" : differenceLabel(e.amount - e.clawedBack, e.received)}</td><td style={td}>{e.status === "VOID" ? "Void" : "Expected"}{riskLabel(e.policyStatus) && <div style={muted}>{riskLabel(e.policyStatus)}</div>}</td><td style={td}>{canWrite && canTakeBack(e.status, e.policyStatus) && <Btn onClick={() => setClaw(e)}>Taken back</Btn>}</td></tr>))}</tbody>
          </table>)}
      </div>
      {claw && <ClawbackDialog exp={claw} onClose={() => setClaw(null)} onChanged={() => qc.invalidateQueries({ queryKey: ["ib-expected"] })} />}
    </div>
  )
}

interface Claw { id: string; amount: number; reason: string; status: string }
function ClawbackDialog({ exp, onClose, onChanged }: { exp: Expected; onClose: () => void; onChanged: () => void }) {
  const qc = useQueryClient()
  const list = useQuery({ queryKey: ["ib-clawbacks", exp.id], queryFn: async () => (await apiClient.get(`${BASE}/expected-commissions/${exp.id}/clawbacks`)).data as Claw[] })
  const [c, setC] = useState({ amount: "", reason: "" }), [err, setErr] = useState("")
  const [asOf, setAsOf] = useState(new Date().toISOString().slice(0, 10)), [hint, setHint] = useState("")
  const suggest = useMutation({
    mutationFn: async () => (await apiClient.get(clawbackProposalUrl(exp.id), { params: { asOf } })).data as ClawbackProposal,
    onSuccess: p => { const f = proposalFill(p); setHint(p?.note ?? ""); if (f) setC(f) },
    onError: async e => setErr(await errorText(e, "Could not work out a suggestion")),
  })
  const active = (list.data ?? []).filter(x => x.status === "ACTIVE").reduce((s, x) => s + x.amount, 0)
  const problem = clawbackProblem(c, exp.amount - active)
  const done = () => { qc.invalidateQueries({ queryKey: ["ib-clawbacks", exp.id] }); onChanged() }
  const add = useMutation({ mutationFn: () => apiClient.post(`${BASE}/expected-commissions/${exp.id}/clawbacks`, { amount: Number(c.amount), reason: c.reason.trim() }),
    onSuccess: () => { setC({ amount: "", reason: "" }); setErr(""); done() }, onError: async e => setErr(await errorText(e, "Could not record it")) })
  const withdraw = useMutation({ mutationFn: (id: string) => apiClient.delete(`${BASE}/clawbacks/${id}`), onSuccess: done, onError: async e => setErr(await errorText(e, "Could not withdraw it")) })
  return (
    <Dialog title={`Commission taken back: ${exp.policyNumber ?? "policy"}`} onClose={onClose} footer={<Btn onClick={onClose}>Close</Btn>}>
      <div style={{ ...muted, marginBottom: 10, lineHeight: 1.5 }}>Enter the amount the insurer takes back, from the insurer's own terms. Nothing is worked out for you and nothing is posted to accounting. When the insurer charges it back on a statement, match that negative line to this commission.</div>
      {(list.data ?? []).length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse", marginBottom: 10 }}>
          <tbody>{(list.data ?? []).map(x => (
            <tr key={x.id}><td style={td}>{money(x.amount)}</td><td style={td}>{x.reason}</td><td style={td}>{x.status === "WITHDRAWN" ? "Withdrawn" : <Btn onClick={() => withdraw.mutate(x.id)}>Withdraw</Btn>}</td></tr>))}</tbody>
        </table>)}
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", marginBottom: 8 }}>
        <Input label="Cancelled or lapsed on" type="date" value={asOf} onChange={setAsOf} />
        <Btn disabled={!asOf || suggest.isPending} onClick={() => { setErr(""); suggest.mutate() }}>Suggest from days left</Btn>
      </div>
      {hint && <div style={{ ...muted, marginBottom: 8, lineHeight: 1.5 }}>{hint}</div>}
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
        <Input label="Amount" type="number" step="0.01" value={c.amount} onChange={v => setC({ ...c, amount: v })} />
        <Input label="Reason" value={c.reason} onChange={v => setC({ ...c, reason: v })} />
        <Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>Record</Btn>
      </div>
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
