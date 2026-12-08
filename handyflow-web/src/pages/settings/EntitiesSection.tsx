// Legal entities and their business units: the shared directory every module points at. Reading needs ENTITY_READ, changing needs ENTITY_MANAGE.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import {
  ENTITY_TYPES, formProblem, nextStatuses, registrationText, statusLabel, toBody, typeLabel, unitsOf,
  type BusinessUnit, type EntityForm, type LegalEntity,
} from "./entities.logic"

const base = "/api/v1/organisation"
const unwrap = <T,>(r: { data: { data?: T } & T }) => (r.data?.data ?? r.data) as T
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const input: React.CSSProperties = { padding: "7px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, boxSizing: "border-box", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, fontSize: 12, fontWeight: 600, cursor: "pointer", border: "1px solid var(--hf-border)", background: "var(--hf-surface-muted)", color: "var(--hf-text)" }
const empty: EntityForm = { legalName: "", entityType: "COMPANY", country: "", registrationNumber: "", vat: "" }

export default function EntitiesSection() {
  const canRead = usePermission("ENTITY_READ")
  const canManage = usePermission("ENTITY_MANAGE")
  const qc = useQueryClient()
  const [form, setForm] = useState<EntityForm>(empty)
  const [err, setErr] = useState("")
  const [open, setOpen] = useState<string | null>(null)
  const [unitName, setUnitName] = useState("")
  const [moving, setMoving] = useState<{ id: string; to: string; reason: string } | null>(null)

  const entities = useQuery<LegalEntity[]>({ queryKey: ["legal-entities"], enabled: canRead, retry: false, queryFn: async () => unwrap<LegalEntity[]>(await apiClient.get(`${base}/legal-entities`)) })
  const units = useQuery<BusinessUnit[]>({ queryKey: ["business-units"], enabled: canRead, retry: false, queryFn: async () => unwrap<BusinessUnit[]>(await apiClient.get(`${base}/business-units`)) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["legal-entities"] }); qc.invalidateQueries({ queryKey: ["business-units"] }) }

  const add = useMutation({ mutationFn: () => apiClient.post(`${base}/legal-entities`, toBody(form)), onSuccess: () => { setForm(empty); setErr(""); refresh() }, onError: e => setErr(apiMsg(e, "Could not add the legal entity")) })
  const move = useMutation({
    mutationFn: (m: { id: string; to: string; reason: string }) => apiClient.post(`${base}/legal-entities/${m.id}/status`, { status: m.to, reason: m.reason.trim() }),
    onSuccess: () => { setMoving(null); setErr(""); refresh() }, onError: e => setErr(apiMsg(e, "Could not change the status")),
  })
  const addUnit = useMutation({
    mutationFn: (entityId: string) => apiClient.post(`${base}/legal-entities/${entityId}/business-units`, { name: unitName.trim() }),
    onSuccess: () => { setUnitName(""); setErr(""); refresh() }, onError: e => setErr(apiMsg(e, "Could not add the business unit")),
  })

  // Hidden when the person cannot see it or it cannot be loaded.
  if (!canRead || entities.isError || !entities.data) return null
  const submit = () => { const p = formProblem(form); if (p) setErr(p); else { setErr(""); add.mutate() } }

  return (
    <div style={{ display: "grid", gap: 12 }}>
      <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-muted)" }}>
        The companies and other legal entities the business is made up of, and their internal business units. Seeing a name here does not give access to any work on it.
      </p>
      {err && <p role="alert" style={{ margin: 0, fontSize: 13, color: "var(--hf-danger-text)" }}>{err}</p>}
      {entities.data.length === 0 ? <p style={{ margin: 0, fontSize: 13, color: "var(--hf-text-faint)" }}>No legal entities yet.</p> : (
        <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: 8 }}>
          {entities.data.map(e => {
            const us = unitsOf(units.data ?? [], e.id)
            const moves = canManage ? nextStatuses(e.status) : []
            return (
              <li key={e.id} style={{ border: "1px solid var(--hf-border-subtle)", borderRadius: 8, padding: "8px 12px" }}>
                <div style={{ display: "flex", gap: 8, alignItems: "baseline", flexWrap: "wrap" }}>
                  <strong style={{ fontSize: 14 }}>{e.legalName}</strong>
                  <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{typeLabel(e.entityType)} · {registrationText(e)} · {statusLabel(e.status)}</span>
                  <button style={{ ...btn, marginLeft: "auto" }} aria-expanded={open === e.id} onClick={() => setOpen(open === e.id ? null : e.id)}>
                    {open === e.id ? "Hide" : `Business units (${us.length})`}
                  </button>
                </div>
                {e.taxReferences.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{e.taxReferences.map(t => `${t.type} ${t.country} ${t.reference}`).join(" · ")}</div>}
                {open === e.id && (
                  <div style={{ marginTop: 8, display: "grid", gap: 6 }}>
                    {us.length === 0 ? <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No business units.</span>
                      : <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13 }}>{us.map(u => <li key={u.id}>{u.name}{u.status !== "ACTIVE" ? " (inactive)" : ""}</li>)}</ul>}
                    {canManage && (
                      <div style={{ display: "flex", gap: 6 }}>
                        <input aria-label={`New business unit of ${e.legalName}`} placeholder="New business unit" style={{ ...input, flex: 1, maxWidth: 280 }} value={unitName} maxLength={255} onChange={x => setUnitName(x.target.value)} />
                        <button style={btn} disabled={!unitName.trim() || addUnit.isPending} onClick={() => addUnit.mutate(e.id)}>Add unit</button>
                      </div>
                    )}
                    {moves.length > 0 && (
                      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
                        {moves.map(s => <button key={s} style={btn} onClick={() => setMoving({ id: e.id, to: s, reason: "" })}>Mark {statusLabel(s).toLowerCase()}</button>)}
                      </div>
                    )}
                    {moving?.id === e.id && (
                      <div style={{ display: "flex", gap: 6, alignItems: "center" }}>
                        <input aria-label="Reason for the change" placeholder={`Why is it ${statusLabel(moving.to).toLowerCase()}?`} style={{ ...input, flex: 1 }} value={moving.reason} maxLength={300} onChange={x => setMoving({ ...moving, reason: x.target.value })} />
                        <button style={btn} disabled={!moving.reason.trim() || move.isPending} onClick={() => move.mutate(moving)}>Confirm</button>
                        <button style={btn} onClick={() => setMoving(null)}>Cancel</button>
                      </div>
                    )}
                  </div>
                )}
              </li>
            )
          })}
        </ul>
      )}
      {canManage && (
        <div style={{ display: "grid", gap: 6, maxWidth: 720 }}>
          <strong style={{ fontSize: 13 }}>Add a legal entity</strong>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
            <input aria-label="Legal name" placeholder="Legal name" style={{ ...input, flex: "1 1 220px" }} value={form.legalName} maxLength={255} onChange={e => setForm({ ...form, legalName: e.target.value })} />
            <select aria-label="Type" style={input} value={form.entityType} onChange={e => setForm({ ...form, entityType: e.target.value })}>{ENTITY_TYPES.map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}</select>
          </div>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
            <input aria-label="Country that issued the registration" placeholder="Country (ZA)" style={{ ...input, width: 110 }} value={form.country} maxLength={2} onChange={e => setForm({ ...form, country: e.target.value })} />
            <input aria-label="Registration number" placeholder="Registration number" style={{ ...input, flex: "1 1 180px" }} value={form.registrationNumber} maxLength={100} onChange={e => setForm({ ...form, registrationNumber: e.target.value })} />
            <input aria-label="VAT or tax number" placeholder="VAT number (optional)" style={{ ...input, flex: "1 1 160px" }} value={form.vat} maxLength={60} onChange={e => setForm({ ...form, vat: e.target.value })} />
            <button style={btn} disabled={add.isPending} onClick={submit}>Add</button>
          </div>
        </div>
      )}
    </div>
  )
}
