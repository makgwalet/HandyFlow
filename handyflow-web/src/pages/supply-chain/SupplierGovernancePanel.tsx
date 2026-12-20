// SC-4: a supplier's standing: status and lifecycle moves, compliance documents (add, verify), and the history.
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ratingLabel, pct } from "./scmEdit"
import { actionsFor, DOC_TYPES, docLabel, docProblem, overallLabel } from "./scmSupplier"

interface Doc { id: string; docType: string; referenceNumber?: string | null; expiryDate?: string | null; status: string; verified: boolean; hasFile: boolean; fileName?: string | null }
interface Compliance { overall: string; items: { docType: string; status: string; expiryDate?: string | null }[] }
interface Score { score?: number | null; rating?: string | null; windowMonths: number; onTimePct?: number | null; fillRatePct?: number | null; rejectionPct?: number | null; invoiceAccuracyPct?: number | null; avgLeadTimeDays?: number | null; inspectionPassPct?: number | null; returnRatePct?: number | null; lowConfidence?: boolean }
interface Evt { id?: string; eventType: string; fromStatus?: string | null; toStatus?: string | null; detail?: string | null; actorName?: string | null; createdAt: string }

const B = "/api/v1/supply-chain/suppliers"
const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f
const list = <T,>(r: { data?: { data?: T[] } | T[] }): T[] => { const d = (r.data as { data?: T[] })?.data ?? r.data; return Array.isArray(d) ? d : [] }

export default function SupplierGovernancePanel({ supplierId, status, onStatusChanged }: { supplierId: string; status: string; onStatusChanged: () => void }) {
  const qc = useQueryClient()
  const [pending, setPending] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [err, setErr] = useState("")
  const [type, setType] = useState("")
  const [ref, setRef] = useState("")
  const [issued, setIssued] = useState("")
  const [expiry, setExpiry] = useState("")
  const [file, setFile] = useState<File | null>(null)

  const comp = useQuery<Compliance | null>({ queryKey: ["scm-sup-compliance", supplierId], queryFn: async () => { const r = await apiClient.get(`${B}/${supplierId}/compliance`); return (r.data?.data ?? r.data) ?? null }, staleTime: 15_000, retry: false })
  const docs = useQuery<Doc[]>({ queryKey: ["scm-sup-docs", supplierId], queryFn: async () => list<Doc>(await apiClient.get(`${B}/${supplierId}/documents`)), staleTime: 15_000, retry: false })
  const card = useQuery<Score | null>({ queryKey: ["scm-sup-scorecard", supplierId], queryFn: async () => { const r = await apiClient.get(`${B}/${supplierId}/scorecard`); return (r.data?.data ?? r.data) ?? null }, staleTime: 60_000, retry: false })
  const events = useQuery<Evt[]>({ queryKey: ["scm-sup-events", supplierId], queryFn: async () => list<Evt>(await apiClient.get(`/api/v1/supply-chain/suppliers/${supplierId}/events`)), staleTime: 15_000, retry: false })
  const refresh = () => { for (const k of ["scm-sup-compliance", "scm-sup-docs", "scm-sup-events"]) void qc.invalidateQueries({ queryKey: [k, supplierId] }) }

  const run = async (path: string, needsReason: boolean) => {
    setErr("")
    if (needsReason && reason.trim().length < 3) { setErr("Give a reason, at least 3 characters"); return }
    try {
      await apiClient.post(`/api/v1/supply-chain/suppliers/${supplierId}/${path}`, { reason: reason.trim() || null })
      setPending(null); setReason(""); refresh(); onStatusChanged()
    } catch (e) { setErr(msg(e, "That did not work.")) }
  }

  const addDoc = async () => {
    setErr("")
    const bad = docProblem(type, expiry, issued)
    if (bad) { setErr(bad); return }
    const fd = new FormData()
    fd.append("docType", type)
    if (ref.trim()) fd.append("referenceNumber", ref.trim())
    if (issued) fd.append("issuedDate", issued)
    if (expiry) fd.append("expiryDate", expiry)
    if (file) fd.append("file", file)
    try {
      await apiClient.post(`${B}/${supplierId}/documents`, fd, { headers: { "Content-Type": "multipart/form-data" } })
      setType(""); setRef(""); setIssued(""); setExpiry(""); setFile(null); refresh()
    } catch (e) { setErr(msg(e, "The document could not be saved.")) }
  }
  const verify = async (id: string) => {
    setErr("")
    try { await apiClient.post(`${B}/${supplierId}/documents/${id}/verify`, {}); refresh() } catch (e) { setErr(msg(e, "Could not verify it.")) }
  }

  const acts = actionsFor(status)
  return (
    <div style={{ marginTop: 14, borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 12 }}>
      <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>Standing: {status.replace(/_/g, " ").toLowerCase()}
        {comp.data && <span style={{ marginLeft: 12, fontWeight: 400 }}>Documents: {overallLabel(comp.data.overall)}</span>}
      </div>
      {err && <div role="alert" style={{ color: "var(--hf-danger, #b00020)", fontSize: 12, marginBottom: 6 }}>{err}</div>}

      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 8 }}>
        {acts.map((a) => (
          <button key={a.path} type="button" onClick={() => { setErr(""); if (a.needsReason) { setPending(a.path) } else void run(a.path, false) }}>{a.label}</button>
        ))}
      </div>
      {pending && (
        <div style={{ marginBottom: 8 }}>
          <input aria-label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} placeholder="Reason" maxLength={300} style={{ width: "60%" }} />{" "}
          <button type="button" onClick={() => void run(pending, true)}>Confirm {actionsFor(status).find((a) => a.path === pending)?.label.toLowerCase()}</button>{" "}
          <button type="button" onClick={() => { setPending(null); setReason("") }}>Back</button>
        </div>
      )}

      <div style={{ fontSize: 12, fontWeight: 700, margin: "10px 0 4px" }}>Compliance documents</div>
      {(docs.data ?? []).length === 0 && <div style={{ fontSize: 12, opacity: 0.7 }}>None on file.</div>}
      {(docs.data ?? []).map((d) => (
        <div key={d.id} style={{ fontSize: 12, marginBottom: 2 }}>
          {docLabel(d.docType)}{d.referenceNumber ? ` (${d.referenceNumber})` : ""} — {d.expiryDate ? `expires ${d.expiryDate}` : "no expiry"} — {d.status.toLowerCase().replace(/_/g, " ")}
          {d.verified ? " — verified" : <> <button type="button" onClick={() => void verify(d.id)}>Verify</button></>}
        </div>
      ))}
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "flex-end", marginTop: 6 }}>
        <select aria-label="Document type" value={type} onChange={(e) => setType(e.target.value)}>
          <option value="">Document type…</option>
          {DOC_TYPES.map((t) => <option key={t} value={t}>{docLabel(t)}</option>)}
        </select>
        <input aria-label="Reference" placeholder="Reference" value={ref} onChange={(e) => setRef(e.target.value)} maxLength={100} />
        <label style={{ fontSize: 11 }}>Issued <input aria-label="Issued" type="date" value={issued} onChange={(e) => setIssued(e.target.value)} /></label>
        <label style={{ fontSize: 11 }}>Expires <input aria-label="Expires" type="date" value={expiry} onChange={(e) => setExpiry(e.target.value)} /></label>
        <input aria-label="File" type="file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
        <button type="button" onClick={() => void addDoc()}>Add document</button>
      </div>

      {card.data && (
        <>
          <div style={{ fontSize: 12, fontWeight: 700, margin: "10px 0 4px" }}>Scorecard, last {card.data.windowMonths} months: {ratingLabel(card.data.rating)}{card.data.score != null ? ` (${card.data.score}/100)` : ""}</div>
          <div style={{ fontSize: 12 }}>
            On time {pct(card.data.onTimePct)} · Delivered in full {pct(card.data.fillRatePct)} · Goods rejected {pct(card.data.rejectionPct)} · Invoices right first time {pct(card.data.invoiceAccuracyPct)}
            {card.data.avgLeadTimeDays != null ? ` · Lead time ${Math.round(card.data.avgLeadTimeDays)} days` : ""}
          </div>
          {card.data.lowConfidence && <div style={{ fontSize: 11, opacity: 0.7 }}>Not much history yet, so treat the score with care.</div>}
        </>
      )}

      <div style={{ fontSize: 12, fontWeight: 700, margin: "10px 0 4px" }}>History</div>
      {(events.data ?? []).slice(0, 8).map((e, i) => (
        <div key={e.id ?? i} style={{ fontSize: 11, opacity: 0.8 }}>
          {new Date(e.createdAt).toLocaleDateString("en-ZA")} — {e.eventType.replace(/_/g, " ").toLowerCase()}{e.toStatus ? ` → ${e.toStatus.toLowerCase()}` : ""}{e.detail ? `: ${e.detail}` : ""}{e.actorName ? ` (${e.actorName})` : ""}
        </div>
      ))}
    </div>
  )
}
