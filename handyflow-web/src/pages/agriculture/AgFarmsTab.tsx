// src/pages/agriculture/AgFarmsTab.tsx
//
// Top-level farm register — confirmed via AgFarmController
// (/api/v1/agriculture/farms). Manager assignment is validated server-side
// against HR (HrFacade.findEmployeeById) and the display name is
// snapshotted at write time, not live-joined on every read.
//
// The manager is chosen with the HR employee picker. The registered brand mark, ear mark and mark registration number are saved
// with PUT /farms/{id}/marks (separate from the farm's own details); they are printed on sale documents.
import type React from "react"
import { useState } from "react"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useAgToastMutation } from "./agMutation"
import EmployeePicker, { type EmployeeOption } from "../training/EmployeePicker"
import { Tractor, Plus, Pencil, Ban, RotateCcw, Trash2, UserCog, ChevronRight } from "lucide-react"
import { apiClient } from "../../api/client"
import { AG_ACCENT_TEXT, statusBadge, inp, btnPrimary, btnGhost, lbl } from "./constants"
import { agConfirm } from "./agConfirm"
import { Field, EmptyNote, QueryError } from "./agUi"
import { formGrid, rowButtonProps } from "./agUi.logic"
import AgManage from "./AgManage"
import AgOwnerOnly from "./AgOwnerOnly"

export interface FarmResponse {
  id: string
  name: string
  farmType: string
  registrationNumber: string | null
  province: string | null
  region: string | null
  gpsLatitude: number | null
  gpsLongitude: number | null
  totalHectares: number | null
  managerId: string | null
  managerName: string | null
  status: string
  notes: string | null
  createdAt: string
  updatedAt: string
  brandMark?: string | null
  earMark?: string | null
  markRegistrationNumber?: string | null
  ownerName?: string | null
  physicalAddress?: string | null
}
interface Page<T> { content: T[]; totalElements: number }

const FARM_TYPES = ["MIXED", "LIVESTOCK", "CROP", "POULTRY", "DAIRY", "ORCHARD", "AQUACULTURE"]

type FarmValues = { name: string; farmType: string; registrationNumber: string; province: string; region: string; totalHectares: string; notes: string; brandMark: string; earMark: string; markRegistrationNumber: string; ownerName: string; physicalAddress: string }

function FarmForm({ initial, saving, onCancel, onSave }: {
  initial?: Partial<FarmResponse>; saving: boolean; onCancel: () => void
  onSave: (v: FarmValues) => void
}) {
  const [name, setName] = useState(initial?.name ?? "")
  const [farmType, setFarmType] = useState(initial?.farmType ?? "MIXED")
  const [registrationNumber, setRegistrationNumber] = useState(initial?.registrationNumber ?? "")
  const [province, setProvince] = useState(initial?.province ?? "")
  const [region, setRegion] = useState(initial?.region ?? "")
  const [totalHectares, setTotalHectares] = useState(initial?.totalHectares != null ? String(initial.totalHectares) : "")
  const [notes, setNotes] = useState(initial?.notes ?? "")
  const [brandMark, setBrandMark] = useState(initial?.brandMark ?? "")
  const [earMark, setEarMark] = useState(initial?.earMark ?? "")
  const [markRegistrationNumber, setMarkRegistrationNumber] = useState(initial?.markRegistrationNumber ?? "")
  const [ownerName, setOwnerName] = useState(initial?.ownerName ?? "")
  const [physicalAddress, setPhysicalAddress] = useState(initial?.physicalAddress ?? "")
  const markTooLong = [brandMark, earMark, markRegistrationNumber].some(m => m.trim().length > 60)

  return (
    <div style={{ background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 16 }}>
      <div style={{ ...formGrid, marginBottom: 10 }}>
        <Field label="Farm name"><input value={name} onChange={e => setName(e.target.value)} style={inp} /></Field>
        <Field label="Type"><select value={farmType} onChange={e => setFarmType(e.target.value)} style={inp}>
            {FARM_TYPES.map(t => <option key={t} value={t}>{t}</option>)}
          </select></Field>
        <Field label="Registration no."><input value={registrationNumber} onChange={e => setRegistrationNumber(e.target.value)} style={inp} /></Field>
      </div>
      <div style={{ ...formGrid, marginBottom: 10 }}>
        <Field label="Province"><input value={province} onChange={e => setProvince(e.target.value)} style={inp} /></Field>
        <Field label="Region"><input value={region} onChange={e => setRegion(e.target.value)} style={inp} /></Field>
        <Field label="Total hectares"><input type="number" min={0} step="0.01" value={totalHectares} onChange={e => setTotalHectares(e.target.value)} style={inp} /></Field>
      </div>
      <div style={{ ...formGrid, marginBottom: 10 }}>
        <Field label="Registered brand mark"><input value={brandMark} maxLength={60} onChange={e => setBrandMark(e.target.value)} style={inp} /></Field>
        <Field label="Ear mark"><input value={earMark} maxLength={60} onChange={e => setEarMark(e.target.value)} style={inp} /></Field>
        <Field label="Mark registration no."><input value={markRegistrationNumber} maxLength={60} onChange={e => setMarkRegistrationNumber(e.target.value)} style={inp} /></Field>
      </div>
      <div style={{ ...formGrid, marginBottom: 10 }}>
        <Field label="Owner (for sale documents)"><input value={ownerName} maxLength={200} onChange={e => setOwnerName(e.target.value)} style={inp} /></Field>
        <Field label="Physical address (for sale documents)"><input value={physicalAddress} maxLength={300} onChange={e => setPhysicalAddress(e.target.value)} style={inp} /></Field>
      </div>
      <p style={{ fontSize: 11, color: "var(--hf-text-muted)", margin: "-4px 0 10px" }}>Printed on livestock sale documents (Animal Identification Act, Stock Theft Act). Optional. Marks up to 60 characters each.</p>
      <div style={{ marginBottom: 12 }}>
        <Field label="Notes"><textarea value={notes} onChange={e => setNotes(e.target.value)} rows={2} style={{ ...inp, resize: "vertical" }} /></Field>
      </div>
      <div style={{ display: "flex", gap: 8 }}>
        <button disabled={saving || !name.trim() || markTooLong} onClick={() => onSave({ name, farmType, registrationNumber, province, region, totalHectares, notes, brandMark, earMark, markRegistrationNumber, ownerName, physicalAddress })}
          style={{ ...btnPrimary, opacity: saving || !name.trim() || markTooLong ? 0.6 : 1 }}>{saving ? "Saving…" : "Save"}</button>
        <button onClick={onCancel} style={btnGhost}>Cancel</button>
      </div>
    </div>
  )
}

export default function AgFarmsTab({ onSelectFarm }: { onSelectFarm: (farm: FarmResponse) => void }) {
  const qc = useQueryClient()
  const [showCreate, setShowCreate] = useState(false)
  const [editing, setEditing] = useState<FarmResponse | null>(null)
  const [assigningManager, setAssigningManager] = useState<FarmResponse | null>(null)
  const [manager, setManager] = useState<EmployeeOption | null>(null)

  const { data, isLoading, isError, refetch } = useQuery<Page<FarmResponse>>({
    queryKey: ["ag-farms"],
    queryFn: async () => (await apiClient.get("/api/v1/agriculture/farms", { params: { size: 200 } })).data,
  })
  const invalidate = () => qc.invalidateQueries({ queryKey: ["ag-farms"] })

  const hasMarks = (v: FarmValues) => !!(v.brandMark.trim() || v.earMark.trim() || v.markRegistrationNumber.trim() || v.ownerName.trim() || v.physicalAddress.trim())
  const saveMarks = (farmId: string, v: FarmValues) =>
    apiClient.put(`/api/v1/agriculture/farms/${farmId}/marks`, { brandMark: v.brandMark, earMark: v.earMark, markRegistrationNumber: v.markRegistrationNumber, ownerName: v.ownerName, physicalAddress: v.physicalAddress })
  const createMut = useAgToastMutation({
    mutationFn: async (v: FarmValues) => {
      const res = await apiClient.post("/api/v1/agriculture/farms", {
        name: v.name, farmType: v.farmType, registrationNumber: v.registrationNumber || null,
        province: v.province || null, region: v.region || null,
        totalHectares: v.totalHectares ? Number(v.totalHectares) : null,
      })
      const id = (res.data as { id?: string } | undefined)?.id
      if (id && hasMarks(v)) await saveMarks(id, v)
      return res
    },
    onSuccess: () => { invalidate(); setShowCreate(false) },
  })
  const updateMut = useAgToastMutation({
    mutationFn: async (v: FarmValues) => {
      const res = await apiClient.put(`/api/v1/agriculture/farms/${editing!.id}`, {
        name: v.name, farmType: v.farmType, registrationNumber: v.registrationNumber || null,
        province: v.province || null, region: v.region || null,
        gpsLatitude: editing?.gpsLatitude ?? null, gpsLongitude: editing?.gpsLongitude ?? null,
        totalHectares: v.totalHectares ? Number(v.totalHectares) : null, notes: v.notes || null,
      })
      const before = [editing?.brandMark ?? "", editing?.earMark ?? "", editing?.markRegistrationNumber ?? "", editing?.ownerName ?? "", editing?.physicalAddress ?? ""].join("|")
      if (before !== [v.brandMark.trim(), v.earMark.trim(), v.markRegistrationNumber.trim(), v.ownerName.trim(), v.physicalAddress.trim()].join("|")) await saveMarks(editing!.id, v)
      return res
    },
    onSuccess: () => { invalidate(); setEditing(null) },
  })
  const deactivateMut = useAgToastMutation({ mutationFn: (id: string) => apiClient.patch(`/api/v1/agriculture/farms/${id}/deactivate`), onSuccess: invalidate })
  const reactivateMut = useAgToastMutation({ mutationFn: (id: string) => apiClient.patch(`/api/v1/agriculture/farms/${id}/reactivate`), onSuccess: invalidate })
  const deleteMut = useAgToastMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/agriculture/farms/${id}`), onSuccess: invalidate })
  const assignManagerMut = useAgToastMutation({
    mutationFn: (v: { id: string; managerId: string | null }) => apiClient.patch(`/api/v1/agriculture/farms/${v.id}/manager`, { managerId: v.managerId }),
    onSuccess: () => { invalidate(); setAssigningManager(null); setManager(null) },
  })

  const farms = data?.content ?? []

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14, flexWrap: "wrap", gap: 10 }}>
        <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: 0 }}>{data?.totalElements ?? 0} farm{(data?.totalElements ?? 0) === 1 ? "" : "s"} registered.</p>
        {!showCreate && <AgManage area="farmSetup"><button onClick={() => setShowCreate(true)} style={btnPrimary}><Plus size={14} style={{ marginRight: 5, verticalAlign: -2 }} />Register farm</button></AgManage>}
      </div>

      {showCreate && <FarmForm saving={createMut.isPending} onCancel={() => setShowCreate(false)} onSave={v => createMut.mutate(v)} />}

      {isLoading ? <EmptyNote>Loading…</EmptyNote> : isError ? <QueryError onRetry={() => void refetch()} /> :
        farms.length === 0 ? <p style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>No farms registered yet.</p> : (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          {farms.map((f, i) => (
            <div key={f.id}>
              <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", flexWrap: "wrap", gap: 10, padding: "14px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)" }}>
                <div {...rowButtonProps(() => onSelectFarm(f), `Open farm ${f.name}`)} style={{ display: "flex", alignItems: "center", gap: 10, cursor: "pointer", flex: "1 1 220px", minWidth: 0 }}>
                  <Tractor size={17} style={{ color: AG_ACCENT_TEXT }} />
                  <div>
                    <p style={{ fontSize: 13.5, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>{f.name}</p>
                    <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: 0 }}>
                      {f.farmType} {f.province ? `· ${f.province}` : ""} {f.totalHectares ? `· ${f.totalHectares} ha` : ""} {f.managerName ? `· Manager: ${f.managerName}` : ""}
                    </p>
                  </div>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                  <span style={statusBadge(f.status)}>{f.status}</span>
                  <AgManage area="farmSetup">
                  <button onClick={() => { setAssigningManager(f); setManager(f.managerId ? { id: f.managerId, fullName: f.managerName } : null) }} title="Assign manager" style={iconBtn}><UserCog size={13} /></button>
                  <button onClick={() => setEditing(f)} title="Edit" style={iconBtn}><Pencil size={13} /></button>
                  {f.status === "ACTIVE" ? (
                    <button onClick={() => deactivateMut.mutate(f.id)} title="Deactivate" style={iconBtn}><Ban size={13} /></button>
                  ) : (
                    <button onClick={() => reactivateMut.mutate(f.id)} title="Reactivate" style={iconBtn}><RotateCcw size={13} /></button>
                  )}
                  <AgOwnerOnly>
                  <button onClick={async () => { if (await agConfirm({ title: `Delete farm "${f.name}"?`, confirmLabel: "Delete", danger: true })) deleteMut.mutate(f.id) }} title="Delete" style={{ ...iconBtn, color: "var(--hf-danger-text)" }}><Trash2 size={13} /></button>
                  </AgOwnerOnly>
                  </AgManage>
                  <button onClick={() => onSelectFarm(f)} title="Open" style={iconBtn}><ChevronRight size={13} /></button>
                </div>
              </div>

              {editing?.id === f.id && (
                <div style={{ padding: "0 16px 16px" }}>
                  <FarmForm initial={editing} saving={updateMut.isPending} onCancel={() => setEditing(null)} onSave={v => updateMut.mutate(v)} />
                </div>
              )}

              {assigningManager?.id === f.id && (
                <div style={{ padding: "0 16px 16px", display: "flex", gap: 8, alignItems: "flex-end" }}>
                  <div style={{ flex: 1 }}>
                    <label style={lbl}>Farm manager (from HR). Leave empty and press Assign to clear the manager.</label>
                    <EmployeePicker value={manager} onChange={setManager} />
                  </div>
                  <button disabled={assignManagerMut.isPending}
                    onClick={() => assignManagerMut.mutate({ id: f.id, managerId: manager?.id ?? null })}
                    style={{ ...btnPrimary, opacity: assignManagerMut.isPending ? 0.6 : 1 }}>Assign</button>
                  <button onClick={() => { setAssigningManager(null); setManager(null) }} style={btnGhost}>Cancel</button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

const iconBtn: React.CSSProperties = { display: "flex", alignItems: "center", justifyContent: "center", width: 28, height: 28, borderRadius: 7, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-muted)", cursor: "pointer" }
