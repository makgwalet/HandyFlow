// Maintenance requests tenants send from the portal. Staff move them along and leave a note the tenant can see.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { day } from "./format"
import { Btn, Pill, Banner, Empty, Field, Modal, Table, th, td, inp } from "./ui"
import PhotoStrip from "./PhotoStrip"
import MaintenanceJobsPanel from "./MaintenanceJobsPanel"
import { maintenancePaths } from "../../api/propertyInspections.api"

interface Row { id: string; leaseId: string; lessee: string; unit: string; title: string; description: string | null; category: string; urgent: boolean; status: string; staffNote: string | null; createdAt: string }
const LABEL: Record<string, string> = { OPEN: "New", IN_PROGRESS: "In progress", DONE: "Done", CANCELLED: "Cancelled" }

export default function MaintenanceTab() {
  const qc = useQueryClient()
  const canManage = usePermission("PROPERTY_LEASE")
  const [status, setStatus] = useState("")
  const [edit, setEdit] = useState<Row | null>(null)
  const q = useQuery<Row[]>({
    queryKey: ["property-maintenance", status],
    queryFn: async () => { const r = await apiClient.get("/api/v1/property/maintenance", { params: status ? { status } : {} }); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : [] },
  })
  const rows = q.data ?? []
  return (
    <div>
      <div style={{ marginBottom: 12 }}>
        <select aria-label="Status" value={status} onChange={e => setStatus(e.target.value)} style={{ ...inp, width: 200 }}>
          <option value="">All requests</option>{Object.entries(LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </div>
      {q.isError && <Banner tone="bad">{errorMessage(q.error, "Could not load requests.")}</Banner>}
      {rows.length === 0 ? <Empty>{q.isLoading ? "Loading…" : "No maintenance requests."}</Empty> : (
        <Table>
          <thead><tr><th style={th}>Request</th><th style={th}>Tenant</th><th style={th}>Sent</th><th style={th}>Status</th><th style={th}></th></tr></thead>
          <tbody>{rows.map(r => (
            <tr key={r.id}>
              <td style={td}><strong>{r.title}</strong> {r.urgent && <Pill tone="bad">Urgent</Pill>}<div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{r.category.toLowerCase()}{r.description ? ` · ${r.description}` : ""}</div></td>
              <td style={td}>{r.lessee}{r.unit && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Unit {r.unit}</div>}</td>
              <td style={td}>{day(r.createdAt)}</td>
              <td style={td}><Pill tone={r.status === "DONE" ? "ok" : r.status === "OPEN" ? "warn" : r.status === "IN_PROGRESS" ? "info" : undefined}>{LABEL[r.status] ?? r.status}</Pill></td>
              <td style={td}>{canManage && r.status !== "CANCELLED" && <Btn kind="ghost" onClick={() => setEdit(r)}>Update</Btn>}</td>
            </tr>))}</tbody>
        </Table>
      )}
      {edit && <UpdateDialog row={edit} onClose={() => setEdit(null)} onDone={() => { setEdit(null); qc.invalidateQueries({ queryKey: ["property-maintenance"] }) }} />}
    </div>
  )
}

function UpdateDialog({ row, onClose, onDone }: { row: Row; onClose: () => void; onDone: () => void }) {
  const [status, setStatus] = useState(row.status); const [note, setNote] = useState(row.staffNote ?? "")
  const save = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/property/maintenance/${row.id}`, { status, staffNote: note.trim() || undefined }),
    onSuccess: () => { toast.success("Updated."); onDone() }, onError: e => toast.error(errorMessage(e, "Could not update the request.")),
  })
  return (
    <Modal title={row.title} onClose={onClose}>
      <Field label="Status"><select value={status} onChange={e => setStatus(e.target.value)} style={inp}>{Object.entries(LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></Field>
      <Field label="Pictures" hint="Pictures the tenant sent, and ones you add."><PhotoStrip listPath={maintenancePaths.staff(row.id)} canAdd={true} canDelete={true} max={6} label="Photo" /></Field>
      <MaintenanceJobsPanel requestId={row.id} />
      <Field label="Note for the tenant" hint="The tenant sees this in the portal."><textarea value={note} onChange={e => setNote(e.target.value)} maxLength={1000} style={{ ...inp, minHeight: 80 }} /></Field>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}><Btn kind="ghost" onClick={onClose}>Cancel</Btn><Btn disabled={save.isPending} onClick={() => save.mutate()}>Save</Btn></div>
    </Modal>
  )
}
