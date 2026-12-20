// Public page for a broker's private link (no sign-in). Route: /insurance-broker/:token
import { useState } from "react"
import { useParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { toast } from "../../store/toast.store"
import { Btn, Empty, ErrorLine, Pill, card, day, muted, th, td, inp } from "../projects/tabs/pmKit"
import { downloadPdf } from "./pdfDownload"
import { brokerNoteProblem, labelOf, LINES, PREMIUM_STATE_LABEL, premiumTone, STATUS_LABEL } from "./insurance.logic"
import { money } from "./parts"

interface Info { label: string; canWrite: boolean; expiresAt: string; policyDocTypes: string[]; claimDocTypes: string[] }
interface Policy { id: string; policyNumber: string; insurerName: string; lineOfBusiness: string; assetReference: string | null; sumInsured: number | null; premiumAmount: number; premiumFrequency: string; startDate: string; expiryDate: string; status: string; legalEntityName?: string | null }
interface Claim { id: string; claimNumber: string; status: string; incidentType: string; incidentDate: string; policyNumber: string; insurerName: string; insurerReference: string | null; estimatedLoss: number | null }
interface Premium { id: string; policyNumber: string; insurerName: string; dueDate: string; amount: number; state: string; paidOn: string | null }
interface Overview { info: Info; policies: Policy[]; claims: Claim[]; premiums: Premium[] }
interface Doc { id: string; docType: string; fileName: string; sizeBytes: number; uploadedName: string | null }
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T
const TABS: [string, string][] = [["policies", "Policies"], ["claims", "Claims"], ["premiums", "Premiums"]]
const shell: React.CSSProperties = { minHeight: "100vh", background: "var(--hf-surface-2, #f6f7f9)", fontFamily: "'Inter', sans-serif", padding: 16 }

export function BrokerPortalPage() {
  const { token } = useParams<{ token: string }>()
  const [tab, setTab] = useState("policies")
  const base = `/api/public/insurance-broker/${token}`
  const { data, isLoading, isError } = useQuery<Overview>({ queryKey: ["ins-broker", token], queryFn: async () => unwrap<Overview>(await apiClient.get(base)), enabled: !!token, retry: false })
  if (isLoading) return <div style={shell}><Empty>Loading…</Empty></div>
  if (isError || !data) return <div style={shell}><div style={{ ...card, maxWidth: 480, margin: "80px auto", textAlign: "center" }}><b>This link is not available</b><div style={muted}>It may have expired or been switched off. Please ask for a new one.</div></div></div>
  const { info } = data
  return (
    <div style={shell}>
      <div style={{ maxWidth: 1000, margin: "0 auto" }}>
        <div style={{ marginBottom: 12 }}>
          <div style={{ fontSize: 18, fontWeight: 700 }}>Insurance portal</div>
          <div style={muted}>Opened for {info.label} · this link works until {day(info.expiresAt)} · {info.canWrite ? "you can add documents and claim notes" : "view only"}</div>
        </div>
        <div style={{ display: "flex", gap: 6, marginBottom: 12 }}>{TABS.map(([k, l]) => <Btn key={k} kind={tab === k ? "primary" : undefined} onClick={() => setTab(k)}>{l}</Btn>)}</div>
        {tab === "policies" && <PoliciesView base={base} data={data} />}
        {tab === "claims" && <ClaimsView base={base} data={data} />}
        {tab === "premiums" && <PremiumsView data={data} />}
      </div>
    </div>
  )
}

function Docs({ base, root, types, canWrite }: { base: string; root: string; types: string[]; canWrite: boolean }) {
  const qc = useQueryClient()
  const key = ["ins-broker-docs", root]
  const docs = useQuery<Doc[]>({ queryKey: key, queryFn: async () => unwrap<Doc[]>(await apiClient.get(`${base}${root}/documents`)) ?? [] })
  const [file, setFile] = useState<File | null>(null), [type, setType] = useState(types[types.length - 1] ?? "OTHER"), [err, setErr] = useState("")
  const up = useMutation({
    mutationFn: () => { const fd = new FormData(); fd.append("file", file as File); fd.append("docType", type); return apiClient.post(`${base}${root}/documents`, fd) },
    onSuccess: () => { toast.success("Document added"); setFile(null); setErr(""); qc.invalidateQueries({ queryKey: key }) },
    onError: async e => setErr(await errorText(e, "Could not upload the file")),
  })
  return (
    <div style={{ marginTop: 8 }}>
      <div style={{ fontSize: 12, fontWeight: 600 }}>Documents</div>
      {(docs.data ?? []).length === 0 ? <div style={muted}>None yet.</div> : (docs.data ?? []).map(d => <div key={d.id} style={muted}>{d.fileName} · {d.docType.replaceAll("_", " ").toLowerCase()}{d.uploadedName ? ` · ${d.uploadedName}` : ""}</div>)}
      {canWrite && (
        <div style={{ display: "flex", gap: 6, alignItems: "center", marginTop: 6, flexWrap: "wrap" }}>
          <select value={type} onChange={e => setType(e.target.value)} style={{ ...inp, width: 170 }} aria-label="Document type">{types.map(t => <option key={t} value={t}>{t.replaceAll("_", " ").toLowerCase()}</option>)}</select>
          <input type="file" aria-label="Choose a file" onChange={e => setFile(e.target.files?.[0] ?? null)} />
          <Btn small disabled={!file || up.isPending} onClick={() => { setErr(""); up.mutate() }}>{up.isPending ? "Adding…" : "Add"}</Btn>
        </div>)}
      {err && <ErrorLine text={err} />}
    </div>
  )
}

function PoliciesView({ base, data }: { base: string; data: Overview }) {
  const [open, setOpen] = useState<string | null>(null)
  if (data.policies.length === 0) return <Empty>No policies to show.</Empty>
  return (
    <div style={{ ...card, padding: 0, overflowX: "auto" }}>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Policy</th><th style={th}>Cover</th><th style={th}>Term</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th><th style={th}>Status</th><th style={th} /></tr></thead>
        <tbody>{data.policies.map(p => (
          <>
            <tr key={p.id}>
              <td style={td}><b>{p.policyNumber}</b><div style={muted}>{p.insurerName}{p.assetReference ? ` · ${p.assetReference}` : ""}{p.legalEntityName ? ` · ${p.legalEntityName}` : ""}</div></td>
              <td style={td}>{labelOf(LINES, p.lineOfBusiness)}</td>
              <td style={td}>{day(p.startDate)} – {day(p.expiryDate)}</td>
              <td style={{ ...td, textAlign: "right" }}>{p.sumInsured != null ? money(p.sumInsured) : ""}</td>
              <td style={td}>{STATUS_LABEL[p.status] ?? p.status}</td>
              <td style={{ ...td, textAlign: "right" }}><Btn small onClick={() => setOpen(open === p.id ? null : p.id)}>{open === p.id ? "Close" : "Open"}</Btn></td>
            </tr>
            {open === p.id && <tr key={p.id + "x"}><td style={td} colSpan={6}>
              <div style={{ display: "flex", gap: 6 }}>
                <Btn small onClick={() => downloadPdf(`${base}/policies/${p.id}/pdf/schedule`, "schedule.pdf")}>Policy schedule PDF</Btn>
                <Btn small onClick={() => downloadPdf(`${base}/policies/${p.id}/pdf/proof-of-cover`, "proof-of-cover.pdf")}>Proof of cover PDF</Btn>
              </div>
              <Docs base={base} root={`/policies/${p.id}`} types={data.info.policyDocTypes} canWrite={data.info.canWrite} />
            </td></tr>}
          </>))}</tbody>
      </table>
    </div>
  )
}

function ClaimsView({ base, data }: { base: string; data: Overview }) {
  const [open, setOpen] = useState<string | null>(null)
  if (data.claims.length === 0) return <Empty>No claims to show.</Empty>
  return (
    <div style={{ ...card, padding: 0, overflowX: "auto" }}>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Claim</th><th style={th}>Policy</th><th style={th}>Incident</th><th style={th}>Status</th><th style={th} /></tr></thead>
        <tbody>{data.claims.map(c => (
          <>
            <tr key={c.id}>
              <td style={td}><b>{c.claimNumber}</b>{c.insurerReference && <div style={muted}>Insurer ref {c.insurerReference}</div>}</td>
              <td style={td}>{c.policyNumber}<div style={muted}>{c.insurerName}</div></td>
              <td style={td}>{c.incidentType.replaceAll("_", " ").toLowerCase()} · {day(c.incidentDate)}</td>
              <td style={td}>{c.status.replaceAll("_", " ").toLowerCase()}</td>
              <td style={{ ...td, textAlign: "right" }}><Btn small onClick={() => setOpen(open === c.id ? null : c.id)}>{open === c.id ? "Close" : "Open"}</Btn></td>
            </tr>
            {open === c.id && <tr key={c.id + "x"}><td style={td} colSpan={5}>
              {data.info.canWrite && <NoteBox base={base} claimId={c.id} />}
              <Docs base={base} root={`/claims/${c.id}`} types={data.info.claimDocTypes} canWrite={data.info.canWrite} />
            </td></tr>}
          </>))}</tbody>
      </table>
    </div>
  )
}

function NoteBox({ base, claimId }: { base: string; claimId: string }) {
  const [text, setText] = useState(""), [err, setErr] = useState("")
  const add = useMutation({
    mutationFn: () => apiClient.post(`${base}/claims/${claimId}/notes`, { text: text.trim() }),
    onSuccess: () => { toast.success("Note added"); setText(""); setErr("") },
    onError: async e => setErr(await errorText(e, "Could not add the note")),
  })
  const problem = text ? brokerNoteProblem(text) : null
  return (
    <div>
      <div style={{ fontSize: 12, fontWeight: 600 }}>Add a note to this claim</div>
      <textarea value={text} onChange={e => setText(e.target.value)} rows={2} maxLength={1000} aria-label="Claim note" style={{ ...inp, width: "100%" }} />
      <Btn small kind="primary" disabled={!text.trim() || !!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add note"}</Btn>
      {problem && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </div>
  )
}

function PremiumsView({ data }: { data: Overview }) {
  if (data.premiums.length === 0) return <Empty>No premiums to show.</Empty>
  return (
    <div style={{ ...card, padding: 0, overflowX: "auto" }}>
      <table style={{ width: "100%", borderCollapse: "collapse" }}>
        <thead><tr><th style={th}>Due</th><th style={th}>Policy</th><th style={{ ...th, textAlign: "right" }}>Amount</th><th style={th}>Status</th></tr></thead>
        <tbody>{data.premiums.map(r => (
          <tr key={r.id}>
            <td style={td}>{day(r.dueDate)}</td>
            <td style={td}><b>{r.policyNumber}</b><div style={muted}>{r.insurerName}</div></td>
            <td style={{ ...td, textAlign: "right" }}>{money(r.amount)}</td>
            <td style={td}><Pill tone={premiumTone(r.state)}>{PREMIUM_STATE_LABEL[r.state] ?? r.state}</Pill>{r.paidOn && <div style={muted}>Paid {day(r.paidOn)}</div>}</td>
          </tr>))}</tbody>
      </table>
    </div>
  )
}
