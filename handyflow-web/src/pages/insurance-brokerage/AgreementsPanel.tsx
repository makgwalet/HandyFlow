// Insurer commission agreements and the commission each policy term is expected to earn. Records only: nothing here posts to accounting.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Empty, ErrorLine, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { LINES } from "../insurance/insurance.logic"
import { Input, Pick, money } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { agreementProblem } from "./commission.logic"
import { differenceLabel } from "./statements.logic"

interface Agreement { id: string; insurerName: string; lineOfBusiness: string | null; ratePct: number; effectiveFrom: string; effectiveTo: string | null; active: boolean }
interface Expected { id: string; policyNumber: string | null; insurerName: string; amount: number; received: number; ratePct: number; rateSource: string; status: string }
const SOURCE: Record<string, string> = { POLICY: "Policy", AGREEMENT: "Agreement", CLIENT_DEFAULT: "Client default" }

export default function AgreementsPanel() {
  const qc = useQueryClient()
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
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
            <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th><th style={th}>Rate</th><th style={th}>Source</th><th style={th}>Expected</th><th style={th}>Received</th><th style={th}>Difference</th><th style={th}>Status</th></tr></thead>
            <tbody>{ex.map(e => (
              <tr key={e.id}><td style={td}>{e.policyNumber ?? "—"}</td><td style={td}>{e.insurerName}</td><td style={td}>{e.ratePct}%</td>
                <td style={td}>{SOURCE[e.rateSource] ?? e.rateSource}</td><td style={td}>{money(e.amount)}</td><td style={td}>{money(e.received)}</td><td style={td}>{e.status === "VOID" ? "—" : differenceLabel(e.amount, e.received)}</td><td style={td}>{e.status === "VOID" ? "Void" : "Expected"}</td></tr>))}</tbody>
          </table>)}
      </div>
    </div>
  )
}
