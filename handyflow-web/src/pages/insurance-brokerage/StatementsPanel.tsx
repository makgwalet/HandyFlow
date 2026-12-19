// Insurer commission statements: typed in, matched by a person to expected commission. Records only, nothing posts to accounting.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Empty, ErrorLine, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { lineProblem, statementProblem } from "./statements.logic"
import StatementUpload from "./StatementUpload"

interface Stmt { id: string; insurerId: string; insurerName: string; reference: string; statementDate: string; status: string; lines: number; unmatched: number; total: number }
interface Line { id: string; policyNumber: string | null; description: string | null; amount: number; expectedId: string | null; matchedPolicyNumber: string | null; suggestedExpectedId?: string | null }
interface Detail { id: string; insurerId: string; insurerName: string; reference: string; status: string; lines: Line[] }
interface OpenExp { id: string; policyNumber: string; amount: number; outstanding: number }

function Statement({ id, canWrite, onBack }: { id: string; canWrite: boolean; onBack: () => void }) {
  const qc = useQueryClient()
  const { data } = useQuery({ queryKey: ["ib-statement", id], queryFn: async () => (await apiClient.get(`${BASE}/statements/${id}`)).data as Detail })
  const open = data?.status === "OPEN"
  const exp = useQuery({ queryKey: ["ib-open-expected", data?.insurerId], enabled: !!data && open, queryFn: async () => (await apiClient.get(`${BASE}/statements/open-expected`, { params: { insurerId: data!.insurerId } })).data as OpenExp[] })
  const [l, setL] = useState({ policyNumber: "", description: "", amount: "" }), [err, setErr] = useState(""), [uploading, setUploading] = useState(false)
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ib-statement", id] }); qc.invalidateQueries({ queryKey: ["ib-statements"] }); qc.invalidateQueries({ queryKey: ["ib-expected"] }); qc.invalidateQueries({ queryKey: ["ib-open-expected"] }) }
  const fail = async (e: unknown) => toast.error(await errorText(e, "That did not work"))
  const addLine = useMutation({ mutationFn: () => apiClient.post(`${BASE}/statements/${id}/lines`, { policyNumber: l.policyNumber || null, description: l.description || null, amount: Number(l.amount) }),
    onSuccess: () => { setL({ policyNumber: "", description: "", amount: "" }); setErr(""); refresh() }, onError: async e => setErr(await errorText(e, "Could not add the line")) })
  const del = useMutation({ mutationFn: (lineId: string) => apiClient.delete(`${BASE}/statements/${id}/lines/${lineId}`), onSuccess: refresh, onError: fail })
  const match = useMutation({ mutationFn: (v: { lineId: string; expectedId: string }) => apiClient.post(`${BASE}/statements/${id}/lines/${v.lineId}/match`, { expectedId: v.expectedId }), onSuccess: refresh, onError: fail })
  const unmatch = useMutation({ mutationFn: (lineId: string) => apiClient.post(`${BASE}/statements/${id}/lines/${lineId}/unmatch`), onSuccess: refresh, onError: fail })
  const close = useMutation({ mutationFn: () => apiClient.post(`${BASE}/statements/${id}/close`), onSuccess: () => { toast.success("Statement closed"); refresh() }, onError: fail })
  if (!data) return <Empty>Loading…</Empty>
  const label = (x: OpenExp) => `${x.policyNumber} (R${x.outstanding.toFixed(2)} outstanding)`
  const problem = lineProblem(l)
  return (
    <div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", marginBottom: 8 }}>
        <Btn onClick={onBack}>Back</Btn><b>{data.insurerName} · {data.reference}</b><span style={muted}>{open ? "Open" : "Closed"}</span>
        {canWrite && open && <Btn onClick={() => setUploading(true)}>Add lines from a CSV file</Btn>}
        {canWrite && open && <Btn onClick={() => { if (window.confirm("Close this statement? It cannot be changed afterwards.")) close.mutate() }} disabled={close.isPending}>Close statement</Btn>}
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto", marginBottom: 12 }}>
        {data.lines.length === 0 ? <Empty>No lines yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy number</th><th style={th}>Description</th><th style={th}>Amount</th><th style={th}>Matched to</th><th style={th} /></tr></thead>
            <tbody>{data.lines.map(x => {
              const sug = exp.data?.find(e => e.id === x.suggestedExpectedId)
              return (
                <tr key={x.id}>
                  <td style={td}>{x.policyNumber ?? "—"}</td><td style={td}>{x.description ?? ""}</td><td style={td}>{money(x.amount)}</td>
                  <td style={td}>{x.expectedId ? (x.matchedPolicyNumber ?? "Matched") : <span style={muted}>Not matched</span>}</td>
                  <td style={td}>
                    {canWrite && open && (x.expectedId
                      ? <Btn onClick={() => unmatch.mutate(x.id)}>Unmatch</Btn>
                      : <span style={{ display: "inline-flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
                          {sug && <Btn kind="primary" onClick={() => match.mutate({ lineId: x.id, expectedId: sug.id })}>Match to {label(sug)}</Btn>}
                          <select defaultValue="" onChange={e => { if (e.target.value) match.mutate({ lineId: x.id, expectedId: e.target.value }) }} aria-label="Match to another policy">
                            <option value="">{sug ? "Another policy…" : "Match to…"}</option>
                            {(exp.data ?? []).map(e => <option key={e.id} value={e.id}>{label(e)}</option>)}
                          </select>
                        </span>)}
                    {canWrite && open && !x.expectedId && <Btn onClick={() => del.mutate(x.id)}>Remove</Btn>}
                  </td>
                </tr>)
            })}</tbody>
          </table>)}
      </div>
      {uploading && <StatementUpload statementId={id} onClose={() => setUploading(false)} onDone={refresh} />}
      {canWrite && open && (
        <div style={card}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <Input label="Policy number" value={l.policyNumber} onChange={v => setL({ ...l, policyNumber: v })} />
            <Input label="Description" value={l.description} onChange={v => setL({ ...l, description: v })} />
            <Input label="Amount" type="number" step="0.01" value={l.amount} onChange={v => setL({ ...l, amount: v })} />
            <Btn kind="primary" disabled={!!problem || addLine.isPending} onClick={() => { setErr(""); addLine.mutate() }}>Add line</Btn>
          </div>
          <div style={{ ...muted, marginTop: 6 }}>A charge back is a negative amount. The system suggests a match by policy number; you confirm it.</div>
          {err && <ErrorLine text={err} />}
        </div>)}
    </div>
  )
}

export default function StatementsPanel() {
  const qc = useQueryClient()
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const { insurers } = useLookups()
  const [openId, setOpenId] = useState<string | null>(null)
  const [f, setF] = useState({ insurerId: "", reference: "", date: "" }), [err, setErr] = useState("")
  const list = useQuery({ queryKey: ["ib-statements"], queryFn: async () => (await apiClient.get(`${BASE}/statements`)).data as Stmt[] })
  const add = useMutation({ mutationFn: () => apiClient.post(`${BASE}/statements`, { insurerId: f.insurerId, reference: f.reference.trim(), statementDate: f.date }),
    onSuccess: res => { setF({ insurerId: "", reference: "", date: "" }); setErr(""); qc.invalidateQueries({ queryKey: ["ib-statements"] }); const id = (res as { data?: string }).data; if (id) setOpenId(id) },
    onError: async e => setErr(await errorText(e, "Could not add the statement")) })
  const problem = statementProblem(f)
  if (openId) return <div style={{ marginTop: 20 }}><SectionTitle>Insurer statement</SectionTitle><Statement id={openId} canWrite={canWrite} onBack={() => setOpenId(null)} /></div>
  const rows = list.data ?? []
  return (
    <div style={{ marginTop: 20 }}>
      <SectionTitle>Insurer statements</SectionTitle>
      <div style={{ ...muted, marginBottom: 8, lineHeight: 1.5 }}>Type in what an insurer paid you and match each line to the commission you expected. This is a record only: nothing is posted to accounting. Differences are shown, never corrected for you.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto", marginBottom: 12 }}>
        {list.isError ? <Empty>Could not load the statements.</Empty> : rows.length === 0 ? <Empty>No statements yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Insurer</th><th style={th}>Reference</th><th style={th}>Date</th><th style={th}>Lines</th><th style={th}>Not matched</th><th style={th}>Total</th><th style={th}>Status</th><th style={th} /></tr></thead>
            <tbody>{rows.map(s => (
              <tr key={s.id}><td style={td}>{s.insurerName}</td><td style={td}>{s.reference}</td><td style={td}>{day(s.statementDate)}</td><td style={td}>{s.lines}</td>
                <td style={td}>{s.unmatched}</td><td style={td}>{money(s.total)}</td><td style={td}>{s.status === "OPEN" ? "Open" : "Closed"}</td><td style={td}><Btn onClick={() => setOpenId(s.id)}>Open</Btn></td></tr>))}</tbody>
          </table>)}
      </div>
      {canWrite && (
        <div style={card}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
            <Pick label="Insurer" value={f.insurerId} onChange={v => setF({ ...f, insurerId: v })} blank="Choose…" options={insurers.filter(i => i.active).map(i => [i.id, i.name] as const)} />
            <Input label="Statement reference" value={f.reference} onChange={v => setF({ ...f, reference: v })} />
            <Input label="Statement date" type="date" value={f.date} onChange={v => setF({ ...f, date: v })} />
            <Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>Add statement</Btn>
          </div>
          {err && <ErrorLine text={err} />}
        </div>)}
    </div>
  )
}
