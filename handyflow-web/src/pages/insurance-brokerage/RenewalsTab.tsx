// Policies due for renewal, soonest first. Recording what happened changes no policy and raises no invoice.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { OUTCOMES, STATE_LABEL, STATE_TONE, daysLeftText, lookaheadProblem, outcomeLabel, outcomeProblem, outcomeRequest, summaryLine } from "./renewals.logic"

interface Row { policyId: string; policyNumber: string | null; lineOfBusiness: string; expiryDate: string; clientName: string; insurerName: string; daysLeft: number; state: string; outcome: string | null; outcomeNote: string | null }

export default function RenewalsTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [openOnly, setOpenOnly] = useState(true), [acting, setActing] = useState<Row | null>(null), [setup, setSetup] = useState(false)
  const key = ["ib-renewals", openOnly]
  const { data, isLoading, isError } = useQuery({ queryKey: key, queryFn: async () => (await apiClient.get(`${BASE}/renewals`, { params: { openOnly } })).data as Row[] })
  const settings = useQuery({ queryKey: ["ib-renewal-settings"], queryFn: async () => (await apiClient.get(`${BASE}/renewal-settings`)).data as { lookaheadDays: number } })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-renewals"] })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <label style={{ fontSize: 13, marginRight: 8 }}><input type="checkbox" checked={openOnly} onChange={e => setOpenOnly(e.target.checked)} /> Only what is still open</label>
        {isAdmin && <Btn onClick={() => setSetup(true)}>How far ahead</Btn>}
      </>}>Renewals</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>
        {isLoading || isError ? "" : summaryLine(rows)} Policies appear {settings.data?.lookaheadDays ?? 90} days before they expire. Recording an outcome here changes no policy and raises no invoice: renew the policy itself on the Policies tab.
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the renewals. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>Nothing to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Client</th><th style={th}>Insurer</th><th style={th}>Expires</th><th style={th}>Where it stands</th><th /></tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.policyId}>
                <td style={td}>{r.policyNumber ?? "—"}<div style={muted}>{r.lineOfBusiness}</div></td>
                <td style={td}>{r.clientName}</td>
                <td style={td}>{r.insurerName}</td>
                <td style={td}>{day(r.expiryDate)}<div style={muted}>{daysLeftText(r.daysLeft)}</div></td>
                <td style={td}><Pill tone={STATE_TONE[r.state] ?? "neutral"}>{r.outcome ? outcomeLabel(r.outcome) : STATE_LABEL[r.state] ?? r.state}</Pill>{r.outcomeNote && <div style={muted}>{r.outcomeNote}</div>}</td>
                <td style={{ ...td, textAlign: "right" }}>{canWrite && !r.outcome && <Btn small onClick={() => setActing(r)}>Record outcome</Btn>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {acting && <OutcomeDialog row={acting} onClose={() => setActing(null)} onSaved={refresh} />}
      {setup && <LookaheadDialog current={settings.data?.lookaheadDays ?? 90} onClose={() => setSetup(false)} onSaved={() => { qc.invalidateQueries({ queryKey: ["ib-renewal-settings"] }); refresh() }} />}
    </div>
  )
}

function OutcomeDialog({ row, onClose, onSaved }: { row: Row; onClose: () => void; onSaved: () => void }) {
  const [outcome, setOutcome] = useState("RENEWED"), [note, setNote] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/renewals/${row.policyId}/outcome`, outcomeRequest(outcome, note)),
    onSuccess: () => { toast.success("Outcome recorded"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not record the outcome")),
  })
  const problem = outcomeProblem(outcome, note)
  return (
    <Dialog title={`Renewal outcome: ${row.policyNumber ?? "policy"}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Record outcome"}</Btn></>}>
      <Pick label="What happened" value={outcome} onChange={setOutcome} options={OUTCOMES} />
      <Input label={outcome === "RENEWED" ? "Note (optional)" : "Why"} value={note} onChange={setNote} />
      <div style={muted}>An outcome is kept as written and cannot be edited. It changes nothing on the policy. Do not record identity numbers.</div>
      {note && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function LookaheadDialog({ current, onClose, onSaved }: { current: number; onClose: () => void; onSaved: () => void }) {
  const [days, setDays] = useState(String(current)), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/renewal-settings`, { lookaheadDays: Number(days) }),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save")),
  })
  const problem = lookaheadProblem(days)
  return (
    <Dialog title="How far ahead renewals appear" onClose={onClose} width={420}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Days before a policy expires" type="number" value={days} onChange={setDays} />
      {problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
