// Needs analysis and advice records for one client. Typed by staff; a record only, with no rating, suggestion or standard. A saved record is never
// changed: a correction is a new entry that points at the original, and the original stays visible.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { adviserLabel, type Person } from "./adviser.logic"
import { DECISIONS, KINDS, adviceProblem, adviceRequest, correctionStart, emptyAdvice, labelOf, recordsLine, standingText, type AdviceForm } from "./advice.logic"

interface A {
  id: string; kind: string; occurredOn: string; policyId: string | null; policyNumber: string | null; needsDiscussed: string | null; coverConsidered: string | null
  adviceSummary: string | null; clientDecision: string | null; correctionOfId: string | null; correctionNote: string | null; recordedBy: string; correctionCount: number
}
const todayIso = () => new Date().toISOString().slice(0, 10)

export function AdvicePanel({ clientId }: { clientId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [adding, setAdding] = useState<{ kind: string; fix: A | null } | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-advice", clientId], queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/advice-records`)).data as A[] })
  const people = useQuery({ queryKey: ["ib-people"], enabled: canWrite, retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-advice", clientId] })
  const rows = data ?? []
  return (
    <div style={{ marginBottom: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 4 }}>
        <div style={{ fontWeight: 600 }}>Needs and advice</div>
        {canWrite && <span><Btn small onClick={() => setAdding({ kind: "NEEDS", fix: null })}>Record needs</Btn>{" "}<Btn small onClick={() => setAdding({ kind: "ADVICE", fix: null })}>Record advice</Btn></span>}
      </div>
      <div style={muted}>{isLoading || isError ? "" : recordsLine(rows)} A record of what was discussed and advised, typed by staff. Nothing here is rated or checked. A saved record is never changed: add a correction instead.</div>
      {isError ? <Empty>Could not load the records. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length > 0 && (
        <div style={{ ...card, padding: 0, overflowX: "auto", marginTop: 6 }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Date</th><th style={th}>Kind</th><th style={th}>Record</th><th style={th}>Recorded by</th><th /></tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.id}>
                <td style={td}>{day(r.occurredOn)}</td>
                <td style={td}>{labelOf(KINDS, r.kind)}{r.policyNumber && <div style={muted}>Policy {r.policyNumber}</div>}</td>
                <td style={td}>
                  {r.kind === "NEEDS" ? <>{r.needsDiscussed}{r.coverConsidered && <div style={muted}>Cover considered: {r.coverConsidered}</div>}</>
                    : <>{r.adviceSummary}<div><Pill tone="neutral">{labelOf(DECISIONS, r.clientDecision)}</Pill></div></>}
                  {r.correctionNote && <div style={muted}>Correction: {r.correctionNote}</div>}
                  {standingText(r) && <div style={muted}>{standingText(r)}</div>}
                </td>
                <td style={td}>{adviserLabel(r.recordedBy, people.data ?? [])}</td>
                <td style={{ ...td, textAlign: "right" }}>{canWrite && <Btn small onClick={() => setAdding({ kind: r.kind, fix: r })}>Correct</Btn>}</td>
              </tr>))}</tbody></table>
        </div>)}
      {adding && <AdviceDialog clientId={clientId} kind={adding.kind} fix={adding.fix} onClose={() => setAdding(null)} onSaved={refresh} />}
    </div>
  )
}

function AdviceDialog({ clientId, kind, fix, onClose, onSaved }: { clientId: string; kind: string; fix: A | null; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const [f, setF] = useState<AdviceForm>(fix ? correctionStart(fix, today) : emptyAdvice(kind, today)), [err, setErr] = useState("")
  const policies = useQuery({ queryKey: ["ib-fee-policies", clientId], queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/fee-policies`)).data as { id: string; policyNumber: string | null }[] })
  const set = (k: keyof AdviceForm) => (v: string) => setF({ ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/advice-records`, adviceRequest(clientId, f, fix?.id ?? null)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = adviceProblem(f, today, !!fix)
  const needs = f.kind === "NEEDS"
  return (
    <Dialog title={`${fix ? "Correct" : "Record"}: ${labelOf(KINDS, f.kind).toLowerCase()}`} onClose={onClose} width={560}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {fix && <div style={muted}>The earlier record stays as it is. This adds a new entry that corrects it.</div>}
      <Input label="Date" type="date" value={f.occurredOn} onChange={set("occurredOn")} />
      <Pick label="Policy (optional)" value={f.policyId} onChange={set("policyId")} blank="Not tied to a policy" options={(policies.data ?? []).map(p => [p.id, p.policyNumber ?? "Bound"] as const)} />
      {needs ? <>
        <Input label="Needs discussed" value={f.needsDiscussed} onChange={set("needsDiscussed")} autoFocus />
        <Input label="Cover considered (optional)" value={f.coverConsidered} onChange={set("coverConsidered")} />
      </> : <>
        <Input label="Advice given" value={f.adviceSummary} onChange={set("adviceSummary")} autoFocus />
        <Pick label="Client's decision" value={f.clientDecision} onChange={set("clientDecision")} blank="Choose" options={DECISIONS.map(([c, l]) => [c, l] as const)} />
      </>}
      {fix && <Input label="What does this correct?" value={f.correctionNote} onChange={set("correctionNote")} />}
      <div style={muted}>You are recorded as the person who saved this. Do not record identity numbers.</div>
      {problem && (f.needsDiscussed || f.adviceSummary || f.correctionNote) && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
