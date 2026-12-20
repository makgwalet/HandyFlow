// The policy page's three working lists: the schedule of items, the contacts, and the documents.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { filenameFrom, saveBlob } from "../../api/recipientAccess.client"
import { toast } from "../../store/toast.store"
import { Btn, ErrorLine, Pill, day, list, muted, th, td } from "../projects/tabs/pmKit"
import {
  ASSET_TYPES, CONTACT_ROLES, DOC_TYPES, contactProblem, contactRequest, emptyContact, emptyItem, fileProblem, fileSize, itemProblem, itemRequest, itemsTotalNote, labelOf,
  type ContactForm, type ItemForm,
} from "./insurance.logic"
import { Input, Pick, money } from "./parts"
import { COVER_STATE_LABEL, coverTone } from "./insurance.logic"

const BASE = "/api/v1/insurance/policies"
const head: React.CSSProperties = { fontSize: 13, fontWeight: 700, margin: "18px 0 6px", display: "flex", justifyContent: "space-between", alignItems: "center" }

/** Two-step remove: the first press asks, the second does it. */
function RemoveButton({ onConfirm, busy }: { onConfirm: () => void; busy: boolean }) {
  const [ask, setAsk] = useState(false)
  return ask
    ? <span style={{ display: "inline-flex", gap: 4 }}><Btn small kind="danger" disabled={busy} onClick={onConfirm}>Yes, remove</Btn><Btn small onClick={() => setAsk(false)}>No</Btn></span>
    : <Btn small onClick={() => setAsk(true)}>Remove</Btn>
}

// ── items ──────────────────────────────────────────────────────────────────────────────────────────────────────────
interface Item { id: string; description: string; assetType: string | null; assetReference: string | null; sumInsured: number | null; notes: string | null; assetSource: string | null; assetId: string | null; assetName: string | null }
interface Hit { source: string; sourceName: string; assetId: string; name: string; reference: string | null; assetType: string; state: string; coveredUntil: string | null }

/** Search the business's own vehicles, machines and buildings and link the item to one, so "is this vehicle insured?" can be answered. */
function AssetPicker({ onPick }: { onPick: (h: Hit) => void }) {
  const [q, setQ] = useState("")
  const { data = [], isFetching } = useQuery<Hit[]>({ queryKey: ["ins-assets", q], queryFn: async () => list<Hit>(await apiClient.get("/api/v1/insurance/assets", { params: { q: q.trim() || undefined } })) })
  return (
    <div style={{ marginBottom: 10 }}>
      <Input label="Link to a vehicle, machine or building you already have" hint="Optional. Search by name or registration." value={q} onChange={setQ} placeholder="e.g. CA 123 or Hilux" />
      <div style={{ maxHeight: 150, overflowY: "auto", border: "1px solid var(--hf-border)", borderRadius: 8 }}>
        {data.length === 0 ? <div style={{ ...muted, padding: 8 }}>{isFetching ? "Searching…" : "Nothing found. You can still type the item in by hand."}</div> : data.map(h => (
          <div key={h.source + h.assetId} onClick={() => onPick(h)} role="button" style={{ padding: "6px 10px", cursor: "pointer", display: "flex", justifyContent: "space-between", gap: 8, fontSize: 13, borderBottom: "1px solid var(--hf-border-subtle, var(--hf-border))" }}>
            <span>{h.name}{h.reference ? ` · ${h.reference}` : ""} <span style={muted}>({h.sourceName})</span></span>
            <Pill tone={coverTone(h.state)}>{COVER_STATE_LABEL[h.state] ?? h.state}</Pill>
          </div>))}
      </div>
    </div>
  )
}

export function ItemsPanel({ policyId, policySum, canWrite, open }: { policyId: string; policySum: number | null; canWrite: boolean; open: boolean }) {
  const qc = useQueryClient()
  const key = ["ins-items", policyId]
  const { data = [], isLoading, isError } = useQuery<Item[]>({ queryKey: key, queryFn: async () => list<Item>(await apiClient.get(`${BASE}/${policyId}/items`)) })
  const [f, setF] = useState<ItemForm | null>(null), [err, setErr] = useState("")
  const set = (k: keyof ItemForm) => (v: string) => setF(s => (s ? { ...s, [k]: v } : s))
  const refresh = () => { qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["ins-events"] }) }
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${policyId}/items`, itemRequest(f!)),
    onSuccess: () => { toast.success("Item added"); setF(null); setErr(""); refresh() },
    onError: async e => setErr(await errorText(e, "Could not add the item")),
  })
  const del = useMutation({
    mutationFn: (id: string) => apiClient.delete(`${BASE}/${policyId}/items/${id}`),
    onSuccess: () => { toast.success("Item removed"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not remove the item")),
  })
  const note = itemsTotalNote(data, policySum)
  const problem = f ? itemProblem(f) : null
  return (
    <div>
      <div style={head}><span>Items covered</span>{canWrite && open && !f && <Btn small onClick={() => setF(emptyItem())}>Add item</Btn>}</div>
      {isLoading ? <div style={muted}>Loading…</div> : isError ? <div style={muted}>Could not load the items.</div> : data.length === 0 && !f ? <div style={muted}>No items listed. Add each vehicle, machine or building the policy covers.</div> : data.length > 0 && (
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Item</th><th style={th}>Reference</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th>{canWrite && open && <th style={th} />}</tr></thead>
            <tbody>{data.map(i => (
              <tr key={i.id}>
                <td style={td}>{i.description}{i.assetType && <div style={muted}>{labelOf(ASSET_TYPES, i.assetType)}</div>}{i.assetId && <div style={muted}>Linked to {i.assetName ?? "an asset"}</div>}</td>
                <td style={td}>{i.assetReference ?? "—"}</td>
                <td style={{ ...td, textAlign: "right" }}>{i.sumInsured != null ? money(i.sumInsured) : "—"}</td>
                {canWrite && open && <td style={td}><RemoveButton busy={del.isPending} onConfirm={() => del.mutate(i.id)} /></td>}
              </tr>))}
              <tr><td style={{ ...td, fontWeight: 700 }} colSpan={2}>Total of items</td><td style={{ ...td, textAlign: "right", fontWeight: 700 }}>{money(note.total)}</td>{canWrite && open && <td style={td} />}</tr>
            </tbody>
          </table>
        </div>)}
      {note.text && <div style={{ ...muted, marginTop: 6, color: "var(--hf-warning, #b45309)" }}>{note.text}</div>}
      {f && (
        <div style={{ marginTop: 10, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10 }}>
          {f.assetId
            ? <div style={{ ...muted, marginBottom: 8 }}>Linked to <b>{f.assetName}</b>. <a href="#" onClick={e => { e.preventDefault(); setF(s => (s ? { ...s, assetSource: "", assetId: "", assetName: "" } : s)) }}>Unlink</a></div>
            : <AssetPicker onPick={h => setF(s => (s ? { ...s, description: s.description.trim() ? s.description : h.name, assetType: h.assetType, assetReference: h.reference ?? "", assetSource: h.source, assetId: h.assetId, assetName: h.name } : s))} />}
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0 12px" }}>
            <Input label="Item" value={f.description} onChange={set("description")} autoFocus maxLength={300} />
            <Pick label="Type" value={f.assetType} onChange={set("assetType")} options={ASSET_TYPES} blank="Not specified" />
            <Input label="Registration, serial or address" value={f.assetReference} onChange={set("assetReference")} />
            <Input label="Sum insured (R)" type="number" min="0" step="0.01" value={f.sumInsured} onChange={set("sumInsured")} />
          </div>
          <Input label="Notes" value={f.notes} onChange={set("notes")} />
          {problem && <div style={muted}>{problem}</div>}
          {err && <ErrorLine text={err} />}
          <div style={{ display: "flex", gap: 8, marginTop: 8 }}><Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add item"}</Btn><Btn onClick={() => { setF(null); setErr("") }}>Cancel</Btn></div>
        </div>)}
    </div>
  )
}

// ── contacts ───────────────────────────────────────────────────────────────────────────────────────────────────────
interface Contact { id: string; role: string; name: string; phone: string | null; email: string | null }

export function ContactsPanel({ policyId, canWrite, open }: { policyId: string; canWrite: boolean; open: boolean }) {
  const qc = useQueryClient()
  const key = ["ins-contacts", policyId]
  const { data = [], isLoading, isError } = useQuery<Contact[]>({ queryKey: key, queryFn: async () => list<Contact>(await apiClient.get(`${BASE}/${policyId}/contacts`)) })
  const [f, setF] = useState<ContactForm | null>(null), [err, setErr] = useState("")
  const set = (k: keyof ContactForm) => (v: string) => setF(s => (s ? { ...s, [k]: v } : s))
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/${policyId}/contacts`, contactRequest(f!)),
    onSuccess: () => { toast.success("Contact added"); setF(null); setErr(""); qc.invalidateQueries({ queryKey: key }) },
    onError: async e => setErr(await errorText(e, "Could not add the contact")),
  })
  const del = useMutation({
    mutationFn: (id: string) => apiClient.delete(`${BASE}/${policyId}/contacts/${id}`),
    onSuccess: () => { toast.success("Contact removed"); qc.invalidateQueries({ queryKey: key }) },
    onError: async e => toast.error(await errorText(e, "Could not remove the contact")),
  })
  const problem = f ? contactProblem(f) : null
  return (
    <div>
      <div style={head}><span>Contacts</span>{canWrite && open && !f && <Btn small onClick={() => setF(emptyContact())}>Add contact</Btn>}</div>
      {isLoading ? <div style={muted}>Loading…</div> : isError ? <div style={muted}>Could not load the contacts.</div> : data.length === 0 && !f ? <div style={muted}>No contacts yet. Add the broker, the claims line and anyone else you call about this policy.</div> : data.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <tbody>{data.map(c => (
            <tr key={c.id}>
              <td style={td}><b>{c.name}</b><div style={muted}>{labelOf(CONTACT_ROLES, c.role)}</div></td>
              <td style={td}>{c.phone ? <a href={`tel:${c.phone}`}>{c.phone}</a> : "—"}</td>
              <td style={td}>{c.email ? <a href={`mailto:${c.email}`}>{c.email}</a> : "—"}</td>
              {canWrite && open && <td style={td}><RemoveButton busy={del.isPending} onConfirm={() => del.mutate(c.id)} /></td>}
            </tr>))}</tbody>
        </table>)}
      {f && (
        <div style={{ marginTop: 10, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10 }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "0 12px" }}>
            <Pick label="Role" value={f.role} onChange={set("role")} options={CONTACT_ROLES} />
            <Input label="Name" value={f.name} onChange={set("name")} autoFocus maxLength={200} />
            <Input label="Phone" value={f.phone} onChange={set("phone")} maxLength={50} />
            <Input label="Email" value={f.email} onChange={set("email")} maxLength={200} />
          </div>
          {problem && <div style={muted}>{problem}</div>}
          {err && <ErrorLine text={err} />}
          <div style={{ display: "flex", gap: 8, marginTop: 8 }}><Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add contact"}</Btn><Btn onClick={() => { setF(null); setErr("") }}>Cancel</Btn></div>
        </div>)}
    </div>
  )
}

// ── documents ──────────────────────────────────────────────────────────────────────────────────────────────────────
interface Doc { id: string; docType: string; fileName: string; sizeBytes: number; uploadedName: string | null; uploadedAt: string }

/** Documents for a policy (default) or, with {@code base}, for any other record that keeps documents the same way, such as a claim. */
export function DocumentsPanel({ policyId, canWrite, base, types = DOC_TYPES, defaultType = "SCHEDULE" }: { policyId: string; canWrite: boolean; base?: string; types?: readonly (readonly [string, string])[]; defaultType?: string }) {
  const qc = useQueryClient()
  const root = base ?? `${BASE}/${policyId}`
  const key = ["ins-docs", root]
  const { data = [], isLoading, isError } = useQuery<Doc[]>({ queryKey: key, queryFn: async () => list<Doc>(await apiClient.get(`${root}/documents`)) })
  const [file, setFile] = useState<File | null>(null), [type, setType] = useState(defaultType), [err, setErr] = useState(""), [adding, setAdding] = useState(false)
  const problem = adding ? fileProblem(file) : null
  const refresh = () => { qc.invalidateQueries({ queryKey: key }); qc.invalidateQueries({ queryKey: ["ins-events"] }) }
  const up = useMutation({
    mutationFn: () => { const fd = new FormData(); fd.append("file", file as File); fd.append("docType", type); return apiClient.post(`${root}/documents`, fd) },
    onSuccess: () => { toast.success("Document added"); setFile(null); setAdding(false); setErr(""); refresh() },
    onError: async e => setErr(await errorText(e, "Could not upload the file")),
  })
  const del = useMutation({
    mutationFn: (id: string) => apiClient.delete(`${root}/documents/${id}`),
    onSuccess: () => { toast.success("Document removed"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not remove the document")),
  })
  const download = async (d: Doc) => {
    try {
      const r = await apiClient.get(`${root}/documents/${d.id}/download`, { responseType: "blob" })
      saveBlob(r.data as Blob, filenameFrom(r.headers?.["content-disposition"]) || d.fileName)
    } catch (e) { toast.error(await errorText(e, "Could not download the file")) }
  }
  return (
    <div>
      <div style={head}><span>Documents</span>{canWrite && !adding && <Btn small onClick={() => setAdding(true)}>Add document</Btn>}</div>
      {isLoading ? <div style={muted}>Loading…</div> : isError ? <div style={muted}>Could not load the documents.</div> : data.length === 0 && !adding ? <div style={muted}>No documents yet. Keep the policy schedule and certificates here.</div> : data.length > 0 && (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <tbody>{data.map(d => (
            <tr key={d.id}>
              <td style={td}><a href="#" onClick={e => { e.preventDefault(); void download(d) }}>{d.fileName}</a><div style={muted}>{labelOf(types, d.docType)} · {fileSize(d.sizeBytes)}</div></td>
              <td style={td}>{day(d.uploadedAt)}<div style={muted}>{d.uploadedName ?? ""}</div></td>
              {canWrite && <td style={td}><RemoveButton busy={del.isPending} onConfirm={() => del.mutate(d.id)} /></td>}
            </tr>))}</tbody>
        </table>)}
      {adding && (
        <div style={{ marginTop: 10, padding: 12, border: "1px solid var(--hf-border)", borderRadius: 10 }}>
          <Pick label="What is it" value={type} onChange={setType} options={types} />
          <label style={{ display: "block", fontSize: 12, marginBottom: 8 }}>File (PDF, picture, Word or Excel, up to 15 MB)
            <input type="file" aria-label="Document file" accept=".pdf,.png,.jpg,.jpeg,.doc,.docx,.xls,.xlsx" onChange={e => setFile(e.target.files?.[0] ?? null)} style={{ display: "block", marginTop: 4 }} />
          </label>
          {file && problem && <div style={muted}>{problem}</div>}
          {err && <ErrorLine text={err} />}
          <div style={{ display: "flex", gap: 8 }}><Btn kind="primary" disabled={!!problem || up.isPending} onClick={() => { setErr(""); up.mutate() }}>{up.isPending ? "Uploading…" : "Upload"}</Btn><Btn onClick={() => { setAdding(false); setFile(null); setErr("") }}>Cancel</Btn></div>
        </div>)}
    </div>
  )
}
