// src/pages/supply-chain/SuppliersTab.tsx
import React, { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Plus, Search, Users, Phone, Mail, ChevronDown, ChevronUp } from "lucide-react"
import { Modal, ErrBox, ModalFooter, Field } from "./scm.shared"
import { SupplierPortalAccess } from "./SupplierPortalAccess"
import SupplierGovernancePanel from "./SupplierGovernancePanel"
import SupplierEditDialog from "./SupplierEditDialog"

interface Supplier {
  id: string; name: string; registrationNumber: string | null; vatNumber: string | null
  bbbeeLevel: number | null; contactName: string | null; contactEmail: string | null
  contactPhone: string | null; paymentTermsDays: number; currency: string; status: string
  totalOrders: number; onTimeDeliveries: number; onTimeRate: number | null
  city: string | null; province: string | null; bankName: string | null
}

const ACCENT = "var(--hf-warning)"            // fills and borders
const ACCENT_TEXT = "var(--hf-warning-text)"  // text and icons (lighter in dark mode)
const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 9, fontSize: 14, boxSizing: "border-box", outline: "none", background: "var(--hf-surface)" }

const STATUS_BADGE: Record<string, { bg: string; color: string }> = {
  ACTIVE:      { bg: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)" },
  INACTIVE:    { bg: "var(--hf-surface-sunken)", color: "var(--hf-text-tertiary)" },
  BLACKLISTED: { bg: "var(--hf-danger-soft-strong)", color: "var(--hf-danger-text)" },
}

function BbbeeBar({ level }: { level: number | null }) {
  if (!level) return <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>—</span>
  const colour = level <= 2 ? "var(--hf-success-text)" : level <= 4 ? "var(--hf-warning-text)" : "var(--hf-danger-text)"
  return (
    <div style={{ display: "flex", alignItems: "center", gap: 6 }}>
      <span style={{ fontSize: 13, fontWeight: 700, color: colour }}>L{level}</span>
      <div style={{ display: "flex", gap: 2 }}>
        {[1,2,3,4,5,6,7,8].map(l => (
          <div key={l} style={{ width: 6, height: 6, borderRadius: 2, background: l <= level ? colour : "var(--hf-surface-strong)" }} />
        ))}
      </div>
    </div>
  )
}

export function SuppliersTab() {
  const qc = useQueryClient()
  const [search, setSearch]   = useState("")
  const [status, setStatus]   = useState("")
  const [expanded, setExpanded] = useState<string | null>(null)
  const [showCreate, setShowCreate] = useState(false)
  const [editing, setEditing] = useState<Supplier | null>(null)
  const [err, setErr]         = useState("")

  const initF = () => ({
    name: "", registrationNumber: "", vatNumber: "", bbbeeLevel: "",
    contactName: "", contactEmail: "", contactPhone: "", website: "",
    street: "", suburb: "", city: "", province: "", postalCode: "",
    bankName: "", bankAccount: "", bankBranchCode: "",
    paymentTermsDays: "30", currency: "ZAR", notes: "",
  })
  const [form, setForm] = useState(initF())
  const sf = (k: string, v: string) => setForm(p => ({ ...p, [k]: v }))

  const { data, isLoading } = useQuery<{ content: Supplier[] }>({
    queryKey: ["scm-suppliers", search, status],
    queryFn: async () => {
      const params = new URLSearchParams({ size: "50" })
      if (search) params.set("search", search)
      if (status) params.set("status", status)
      const r = await apiClient.get(`/api/v1/supply-chain/suppliers?${params}`)
      const d = r.data?.data ?? r.data
      return Array.isArray(d) ? { content: d } : d
    },
    staleTime: 30_000,
  })

  const createMut = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/supply-chain/suppliers", body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["scm-suppliers"] }); qc.invalidateQueries({ queryKey: ["scm-summary"] }); setShowCreate(false); setForm(initF()); setErr("") },
    onError: (e: any) => setErr(e.response?.data?.message || "Failed to create supplier"),
  })

  const suppliers = data?.content ?? []

  const handleCreate = () => {
    if (!form.name.trim()) { setErr("Supplier name is required"); return }
    createMut.mutate({
      name: form.name.trim(),
      registrationNumber: form.registrationNumber || null,
      vatNumber: form.vatNumber || null,
      bbbeeLevel: form.bbbeeLevel ? parseInt(form.bbbeeLevel) : null,
      contactName: form.contactName || null,
      contactEmail: form.contactEmail || null,
      contactPhone: form.contactPhone || null,
      website: form.website || null,
      street: form.street || null, suburb: form.suburb || null,
      city: form.city || null, province: form.province || null, postalCode: form.postalCode || null,
      bankName: form.bankName || null, bankAccount: form.bankAccount || null, bankBranchCode: form.bankBranchCode || null,
      paymentTermsDays: parseInt(form.paymentTermsDays) || 30,
      currency: form.currency || "ZAR",
      notes: form.notes || null,
    })
  }

  return (
    <div>
      {/* Toolbar */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16, gap: 12, flexWrap: "wrap" }}>
        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
          <div style={{ position: "relative" }}>
            <Search size={13} style={{ color: 'var(--hf-text-faint)', position: "absolute", left: 10, top: "50%", transform: "translateY(-50%)" }} />
            <input value={search} onChange={e => setSearch(e.target.value)} placeholder="Search suppliers…"
              style={{ ...inp, paddingLeft: 30, width: 200 }} />
          </div>
          {["", "ACTIVE", "INACTIVE", "BLACKLISTED"].map(s => (
            <button key={s} onClick={() => setStatus(s)}
              style={{ padding: "6px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", fontWeight: status === s ? 700 : 400, border: status === s ? `1.5px solid ${ACCENT}` : "1px solid var(--hf-border)", background: status === s ? "var(--hf-warning-soft-strong)" : "var(--hf-surface)", color: status === s ? ACCENT_TEXT : "var(--hf-text-muted)" }}>
              {s || "All"}
            </button>
          ))}
        </div>
        <button onClick={() => { setShowCreate(true); setErr("") }}
          style={{ display: "flex", alignItems: "center", gap: 5, padding: "8px 14px", background: ACCENT, color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={14} /> Add Supplier
        </button>
      </div>

      {/* Supplier list */}
      {isLoading
        ? <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading…</div>
        : suppliers.length === 0
          ? <div style={{ textAlign: "center", padding: "50px 0", color: "var(--hf-text-faint)" }}>
              <Users size={36} style={{ opacity: .3, marginBottom: 10 }} />
              <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No suppliers found</div>
            </div>
          : <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
              {suppliers.map((s, i) => {
                const sb = STATUS_BADGE[s.status] ?? STATUS_BADGE.ACTIVE
                const isOpen = expanded === s.id
                return (
                  <div key={s.id} style={{ borderTop: i > 0 ? "1px solid var(--hf-border-subtle)" : "none" }}>
                    <div onClick={() => setExpanded(isOpen ? null : s.id)}
                      style={{ display: "flex", alignItems: "center", padding: "12px 16px", cursor: "pointer", background: isOpen ? "var(--hf-warning-soft)" : i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)" }}
                      onMouseEnter={e => { if (!isOpen) (e.currentTarget as HTMLElement).style.background = "var(--hf-info-soft)" }}
                      onMouseLeave={e => { if (!isOpen) (e.currentTarget as HTMLElement).style.background = i % 2 === 0 ? "var(--hf-surface)" : "var(--hf-surface-muted)" }}
                    >
                      {/* Avatar */}
                      <div style={{ width: 38, height: 38, borderRadius: 10, background: "var(--hf-warning-soft-strong)", display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0, marginRight: 12, fontSize: 14, fontWeight: 800, color: ACCENT_TEXT }}>
                        {s.name.charAt(0).toUpperCase()}
                      </div>
                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 3 }}>
                          <span style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>{s.name}</span>
                          <span style={{ background: sb.bg, color: sb.color, fontSize: 10, fontWeight: 700, padding: "1px 7px", borderRadius: 20 }}>{s.status}</span>
                        </div>
                        <div style={{ fontSize: 12, color: "var(--hf-text-muted)", display: "flex", gap: 12 }}>
                          {s.contactEmail && <span style={{ display: "flex", alignItems: "center", gap: 3 }}><Mail size={10} />{s.contactEmail}</span>}
                          {s.contactPhone && <span style={{ display: "flex", alignItems: "center", gap: 3 }}><Phone size={10} />{s.contactPhone}</span>}
                          {s.city && <span>{s.city}{s.province ? `, ${s.province}` : ""}</span>}
                        </div>
                      </div>
                      <div style={{ display: "flex", alignItems: "center", gap: 20, flexShrink: 0 }}>
                        <div style={{ textAlign: "center" }}>
                          <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 600, marginBottom: 3 }}>BBBEE</div>
                          <BbbeeBar level={s.bbbeeLevel} />
                        </div>
                        <div style={{ textAlign: "center" }}>
                          <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 600, marginBottom: 3 }}>TERMS</div>
                          <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)" }}>Net {s.paymentTermsDays}</div>
                        </div>
                        <div style={{ textAlign: "center" }}>
                          <div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 600, marginBottom: 3 }}>ON-TIME</div>
                          <div style={{ fontSize: 13, fontWeight: 700, color: s.onTimeRate != null && s.onTimeRate >= 80 ? "var(--hf-success-text)" : "var(--hf-warning-text)" }}>
                            {s.onTimeRate != null ? `${s.onTimeRate.toFixed(0)}%` : "—"}
                          </div>
                        </div>
                        {isOpen ? <ChevronUp size={16} style={{ color: 'var(--hf-text-faint)' }} /> : <ChevronDown size={16} style={{ color: 'var(--hf-text-faint)' }} />}
                      </div>
                    </div>

                    {/* Expanded detail */}
                    {isOpen && (
                      <div style={{ padding: "16px 20px", background: "var(--hf-warning-soft)", borderTop: "1px solid var(--hf-warning-border)" }}>
                        <div style={{ display: "grid", gridTemplateColumns: "repeat(4, 1fr)", gap: 16 }}>
                          <Detail label="Reg Number"   value={s.registrationNumber} />
                          <Detail label="VAT Number"   value={s.vatNumber} />
                          <Detail label="Orders Total" value={String(s.totalOrders)} />
                          <Detail label="On-time Deliveries" value={`${s.onTimeDeliveries} / ${s.totalOrders}`} />
                          <Detail label="Bank"         value={s.bankName} />
                          <Detail label="Currency"     value={s.currency} />
                          <Detail label="Contact"      value={s.contactName} />
                        </div>
                        <button type="button" onClick={() => setEditing(s)} style={{ marginTop: 10 }}>Edit supplier</button>
                        <SupplierGovernancePanel supplierId={s.id} status={s.status} onStatusChanged={() => qc.invalidateQueries({ queryKey: ["scm-suppliers"] })} />
                        <SupplierPortalAccess supplierId={s.id} />
                      </div>
                    )}
                  </div>
                )
              })}
            </div>
      }

      {editing && (
        <SupplierEditDialog supplier={editing} onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); qc.invalidateQueries({ queryKey: ["scm-suppliers"] }) }} />
      )}

      {/* Create Supplier Modal */}
      {showCreate && (
        <Modal title="Add Supplier" onClose={() => setShowCreate(false)}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
            <Field label="Company Name *" span={2}><input value={form.name} onChange={e => sf("name", e.target.value)} placeholder="Acme Suppliers (Pty) Ltd" style={inp} autoFocus /></Field>
            <Field label="Reg Number"><input value={form.registrationNumber} onChange={e => sf("registrationNumber", e.target.value)} placeholder="2020/123456/07" style={inp} /></Field>
            <Field label="VAT Number"><input value={form.vatNumber} onChange={e => sf("vatNumber", e.target.value)} placeholder="4570123456" style={inp} /></Field>
            <Field label="BBBEE Level (1–8)"><input type="number" min={1} max={8} value={form.bbbeeLevel} onChange={e => sf("bbbeeLevel", e.target.value)} placeholder="1" style={inp} /></Field>
            <Field label="Payment Terms (days)"><input type="number" value={form.paymentTermsDays} onChange={e => sf("paymentTermsDays", e.target.value)} placeholder="30" style={inp} /></Field>

            <div style={{ gridColumn: "span 2", borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 12, marginTop: 4 }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em", marginBottom: 12 }}>Contact</div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
                <Field label="Contact Name"><input value={form.contactName} onChange={e => sf("contactName", e.target.value)} style={inp} /></Field>
                <Field label="Phone"><input value={form.contactPhone} onChange={e => sf("contactPhone", e.target.value)} placeholder="011 234 5678" style={inp} /></Field>
                <Field label="Email" span={2}><input type="email" value={form.contactEmail} onChange={e => sf("contactEmail", e.target.value)} style={inp} /></Field>
              </div>
            </div>

            <div style={{ gridColumn: "span 2", borderTop: "1px solid var(--hf-border-subtle)", paddingTop: 12, marginTop: 4 }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em", marginBottom: 12 }}>Banking</div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr 1fr", gap: 12 }}>
                <Field label="Bank Name"><input value={form.bankName} onChange={e => sf("bankName", e.target.value)} placeholder="FNB" style={inp} /></Field>
                <Field label="Account Number"><input value={form.bankAccount} onChange={e => sf("bankAccount", e.target.value)} style={inp} /></Field>
                <Field label="Branch Code"><input value={form.bankBranchCode} onChange={e => sf("bankBranchCode", e.target.value)} placeholder="250655" style={inp} /></Field>
              </div>
            </div>

            <Field label="Notes" span={2}><textarea value={form.notes} onChange={e => sf("notes", e.target.value)} style={{ ...inp, minHeight: 50, resize: "vertical" }} /></Field>
          </div>
          {err && <ErrBox msg={err} />}
          <ModalFooter onCancel={() => setShowCreate(false)} onConfirm={handleCreate} label={createMut.isPending ? "Saving…" : "Add Supplier"} loading={createMut.isPending} accent={ACCENT} />
        </Modal>
      )}
    </div>
  )
}

// ── Shared helpers ────────────────────────────────────────────────────────────
function Detail({ label, value }: { label: string; value: string | null | undefined }) {
  return <div><div style={{ fontSize: 10, color: "var(--hf-text-faint)", fontWeight: 600, textTransform: "uppercase", letterSpacing: "0.04em", marginBottom: 3 }}>{label}</div><div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{value || "—"}</div></div>
}
