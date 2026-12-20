// Contractors' and suppliers' insurance certificates: who is covered, for what, until when, and the certificate itself.
import { useRef, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { saveBlob } from "../../api/recipientAccess.client"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { CERT_STATE_LABEL, CERT_TYPES, LINK_TYPES, certDaysText, certProblem, certRequest, certTone, emptyCert, isScopeRefusal, labelOf, SCOPE_NOTICE } from "./insurance.logic"
import type { CertForm } from "./insurance.logic"
import { Input, Pick, money } from "./parts"

interface Cert {
  id: string; contractorName: string; contact: string | null; certType: string; insurerName: string | null; policyNumber: string | null; coverAmount: number | null
  validFrom: string | null; expiryDate: string; notes: string | null; linkType: string | null; linkLabel: string | null; state: string; daysLeft: number | null; hasFile: boolean; fileName: string | null
}
interface Totals { valid: number; expiring: number; expired: number; noFile: number }
const BASE = "/api/v1/insurance/certificates"
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export default function CertificatesTab() {
  const qc = useQueryClient()
  const canWrite = usePermissions(["INSURANCE_POLICY_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const [state, setState] = useState(""), [search, setSearch] = useState("")
  const [edit, setEdit] = useState<Cert | "new" | null>(null)
  const list = useQuery<Cert[]>({ queryKey: ["ins-certs", state, search], retry: false, queryFn: async () => unwrap<Cert[]>(await apiClient.get(`${BASE}?${new URLSearchParams({ ...(state ? { state } : {}), ...(search.trim() ? { search: search.trim() } : {}) })}`)) ?? [] })
  const totals = useQuery<Totals>({ queryKey: ["ins-certs-totals"], retry: false, queryFn: async () => unwrap<Totals>(await apiClient.get(`${BASE}/totals`)) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ins-certs"] }); qc.invalidateQueries({ queryKey: ["ins-certs-totals"] }) }
  const remove = async (c: Cert) => {
    if (!window.confirm(`Remove the certificate for ${c.contractorName}?`)) return
    try { await apiClient.delete(`${BASE}/${c.id}`); toast.success("Certificate removed"); refresh() } catch (e) { toast.error(await errorText(e, "Could not remove it")) }
  }
  const open = async (c: Cert) => {
    try { const r = await apiClient.get(`${BASE}/${c.id}/file`, { responseType: "blob" }); saveBlob(r.data as Blob, c.fileName ?? "certificate") } catch { toast.error("Could not open the certificate") }
  }
  const t = totals.data
  if (list.isError && isScopeRefusal(list.error)) return <Empty>{SCOPE_NOTICE}</Empty>
  return (
    <div>
      <SectionTitle>Contractor certificates</SectionTitle>
      <div style={{ ...muted, marginBottom: 10 }}>Keep each contractor's and supplier's proof of insurance here, so you know who is covered before they work for you.</div>
      {t && <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12 }}>
        <Pill tone="success">{t.valid} valid</Pill><Pill tone="warning">{t.expiring} ending soon</Pill><Pill tone="danger">{t.expired} expired</Pill>{t.noFile > 0 && <Pill tone="neutral">{t.noFile} without the certificate on file</Pill>}
      </div>}
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginBottom: 12, alignItems: "center" }}>
        <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search name, insurer or policy" aria-label="Search" style={{ padding: "6px 10px", borderRadius: 8, border: "1px solid var(--hf-border)", minWidth: 220 }} />
        {[["", "All"], ["EXPIRING", "Ending soon"], ["EXPIRED", "Expired"], ["VALID", "Valid"]].map(([v, l]) => <Btn key={v} small kind={state === v ? "primary" : "secondary"} onClick={() => setState(v)}>{l}</Btn>)}
        {canWrite && <span style={{ marginLeft: "auto" }}><Btn kind="primary" onClick={() => setEdit("new")}>Add a certificate</Btn></span>}
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {list.isLoading ? <Empty>Loading…</Empty> : list.isError ? <Empty>Could not load. Please try again.</Empty> : (list.data ?? []).length === 0 ? <Empty>No certificates yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Contractor</th><th style={th}>Cover</th><th style={th}>Ends</th><th style={th}>Status</th><th style={th} /></tr></thead>
            <tbody>{(list.data ?? []).map(c => (
              <tr key={c.id}>
                <td style={td}><b>{c.contractorName}</b>{c.contact && <div style={muted}>{c.contact}</div>}{c.linkLabel && <div style={muted}>{labelOf(LINK_TYPES, c.linkType)}: {c.linkLabel}</div>}</td>
                <td style={td}>{labelOf(CERT_TYPES, c.certType)}{c.coverAmount != null && <div style={muted}>up to {money(c.coverAmount)}</div>}<div style={muted}>{[c.insurerName, c.policyNumber].filter(Boolean).join(" · ")}</div></td>
                <td style={td}>{day(c.expiryDate)}<div style={muted}>{certDaysText(c.daysLeft)}</div></td>
                <td style={td}><Pill tone={certTone(c.state)}>{CERT_STATE_LABEL[c.state] ?? c.state}</Pill>{!c.hasFile && <div style={muted}>No certificate on file</div>}</td>
                <td style={{ ...td, whiteSpace: "nowrap" }}>
                  {c.hasFile && <Btn small onClick={() => void open(c)}>Open</Btn>}{" "}
                  {canWrite && <><Btn small onClick={() => setEdit(c)}>Edit</Btn>{" "}<Btn small kind="danger" onClick={() => void remove(c)}>Remove</Btn></>}
                </td>
              </tr>))}</tbody>
          </table>)}
      </div>
      {edit && <CertDialog cert={edit === "new" ? null : edit} onClose={() => setEdit(null)} onSaved={refresh} />}
    </div>
  )
}

function CertDialog({ cert, onClose, onSaved }: { cert: Cert | null; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<CertForm>(() => cert ? {
    contractorName: cert.contractorName, contact: cert.contact ?? "", certType: cert.certType, insurerName: cert.insurerName ?? "", policyNumber: cert.policyNumber ?? "",
    coverAmount: cert.coverAmount != null ? String(cert.coverAmount) : "", validFrom: cert.validFrom ?? "", expiryDate: cert.expiryDate, notes: cert.notes ?? "",
    linkType: cert.linkType ?? "", linkLabel: cert.linkLabel ?? "",
  } : emptyCert())
  const [err, setErr] = useState("")
  const file = useRef<HTMLInputElement>(null)
  const set = (k: keyof CertForm) => (v: string) => setF(s => ({ ...s, [k]: v }))
  const problem = certProblem(f)
  const save = useMutation({
    mutationFn: async () => {
      const r = cert ? await apiClient.put(`${BASE}/${cert.id}`, certRequest(f)) : await apiClient.post(BASE, certRequest(f))
      const id = unwrap<Cert>(r)?.id ?? cert?.id
      const chosen = file.current?.files?.[0]
      if (chosen && id) { const fd = new FormData(); fd.append("file", chosen); await apiClient.post(`${BASE}/${id}/file`, fd) }
    },
    onSuccess: () => { toast.success(cert ? "Certificate saved" : "Certificate added"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save the certificate")),
  })
  return (
    <Dialog title={cert ? `Edit ${cert.contractorName}` : "Add a certificate"} onClose={onClose} width={620}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0 12px" }}>
        <Input label="Contractor or supplier" value={f.contractorName} onChange={set("contractorName")} autoFocus maxLength={200} />
        <Input label="Contact" value={f.contact} onChange={set("contact")} maxLength={200} />
        <Pick label="Type of cover" value={f.certType} onChange={set("certType")} options={CERT_TYPES} />
        <Input label="Cover amount (R)" type="number" min="0" step="0.01" value={f.coverAmount} onChange={set("coverAmount")} />
        <Input label="Insurer" value={f.insurerName} onChange={set("insurerName")} maxLength={200} />
        <Input label="Policy number" value={f.policyNumber} onChange={set("policyNumber")} maxLength={100} />
        <Input label="Cover starts" type="date" value={f.validFrom} onChange={set("validFrom")} />
        <Input label="Cover ends" type="date" value={f.expiryDate} onChange={set("expiryDate")} />
      </div>
      <div style={{ display: "grid", gridTemplateColumns: "1fr 2fr", gap: "0 12px" }}>
        <Pick label="Working on a" value={f.linkType} onChange={set("linkType")} options={LINK_TYPES} blank="Nothing in particular" />
        <Input label="Project or contract name" value={f.linkLabel} onChange={set("linkLabel")} maxLength={200} />
      </div>
      <Input label="Notes" value={f.notes} onChange={set("notes")} />
      <div style={{ margin: "8px 0" }}>
        <label style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>{cert?.hasFile ? "Replace the certificate (PDF or image)" : "Certificate (PDF or image)"}</label>
        <input ref={file} type="file" aria-label="Certificate file" accept=".pdf,.png,.jpg,.jpeg,.doc,.docx" />
        {cert?.hasFile && <div style={muted}>On file: {cert.fileName}</div>}
      </div>
      {problem && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
