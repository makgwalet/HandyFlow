// src/pages/payroll-bureau/PayrollBureauPage.tsx
//
// UPDATED: added Bureau Profile — the tenant's OWN practice identity
// (firm name, registration, SDL number, contact details, logo URL),
// distinct from any individual client. Uses PayBureauProfile's existing
// getProfile()/upsertProfile() backend, which was already fully built
// with zero UI before this change. Uses a plain logoUrl string field —
// NOT the Evidence-backed upload system built for PayClient earlier —
// two different, coexisting mechanisms, matching what's real rather
// than silently unifying them.
import { fetchBankAccounts, type BankAccountOption } from "../../api/bankAccounts"
import { PayeMethodToggle } from "./PayeMethodToggle"
import { ServiceTab } from "./Operations"
import { InputsTab } from "./Inputs"
import { ImportEmployees } from "./ImportEmployees"
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import { PricingSection, CancelFeeNoteModal } from "./Pricing"
import type { ExceptionItem } from "../../types/payExceptions.types"
import type { PayGroup, PayClient, PayEmployee, PayRun, Payslip, PayDeadline, PayFeeNote, BureauClientRow, PortalAccessGrant, PayEmployeeChange, EmailResult, PayRunReview } from "../../types/payrollBureau.types"
import { SarsTab, EmployeeEtiModal } from "./SarsFiling"
import { PayGroupsTab, ComponentsTab, EmployeeComponentsModal, RunItemsModal, PayGroupSelect, GroupPeriodPicker } from "./PayGroupsAndComponents"
import { required, validateSaId, validateTaxNumber, validateEmail, validatePhone,
  validatePositiveNumber, validateDayOfMonth, type FieldErrors } from "./validation"
import { StatusBadge, Table, Empty, Modal, Field, FieldError, ErrorBox, ModalActions } from "./ui"
import { fmtR, fmtD, NAVY, NAVY_TEXT, BORDER, CANVAS, INK, MUTED, FAINT, inputStyle, errorInputStyle, btnPrimary, btnPrimarySmall, btnSecondary, btnLink, rowStyle, cellStyle, card, pageTitle } from "./uiStyles"
import { useInvoiceVat } from "../../components/vat/useInvoiceVat"
import { VatNote } from "../../components/vat/VatNotes"

type Tab = "service" | "inputs" | "employees" | "groups" | "components" | "payruns" | "sars" | "deadlines" | "feenotes" | "portal"

// Authenticated logo image — a plain <img src=...> can't work here, the
// logo download endpoint requires a Bearer token and browsers send no
// auth header on image requests. Fetches as a blob through the
// authenticated API client instead, same pattern already proven for
// payslip PDF downloads.
function LogoImage({ clientId, maxHeight = 48, refreshKey }: { clientId: string; maxHeight?: number; refreshKey?: number }) {
  const [url, setUrl] = useState<string | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    let objectUrl: string | null = null
    let cancelled = false
    setFailed(false)
    payrollBureauApi.downloadLogo(clientId)
      .then(blob => {
        if (cancelled) return
        objectUrl = window.URL.createObjectURL(blob)
        setUrl(objectUrl)
      })
      .catch(() => { if (!cancelled) setFailed(true) })
    return () => { cancelled = true; if (objectUrl) window.URL.revokeObjectURL(objectUrl) }
  }, [clientId, refreshKey])

  if (failed || !url) return null
  return <img src={url} alt="Client logo" style={{ maxHeight, maxWidth: 160, objectFit: "contain" as const }} />
}

// NEW: the bureau's own practice profile — tenant-wide, not per-client.
// getProfile()/upsertProfile() already existed fully on the backend with
// zero UI before this change.
function BureauProfileModal({ onClose }: { onClose: () => void }) {
  const [firmName, setFirmName] = useState("")
  const [registrationNumber, setRegistrationNumber] = useState("")
  const [sdlNumber, setSdlNumber] = useState("")
  const [email, setEmail] = useState("")
  const [phone, setPhone] = useState("")
  const [physicalAddress, setPhysicalAddress] = useState("")
  const [logoUrl, setLogoUrl] = useState("")
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    payrollBureauApi.getProfile()
      .then((p: any) => {
        setFirmName(p.firmName ?? "")
        setRegistrationNumber(p.registrationNumber ?? "")
        setSdlNumber(p.sdlNumber ?? "")
        setEmail(p.email ?? "")
        setPhone(p.phone ?? "")
        setPhysicalAddress(p.physicalAddress ?? "")
        setLogoUrl(p.logoUrl ?? "")
      })
      .catch(() => { /* no profile yet — start blank, matching upsertProfile()'s own create-on-first-save fallback */ })
      .finally(() => setLoading(false))
  }, [])

  const submit = async () => {
    if (!firmName.trim()) { setError("Firm name is required"); return }
    setSaving(true); setError("")
    try {
      await payrollBureauApi.upsertProfile({
        firmName, registrationNumber: registrationNumber || undefined, sdlNumber: sdlNumber || undefined,
        email: email || undefined, phone: phone || undefined,
        physicalAddress: physicalAddress || undefined, logoUrl: logoUrl || undefined,
      })
      onClose()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to save profile")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="Bureau Profile" onClose={onClose}>
      {loading ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>Loading…</div>
      ) : (
        <>
          <Field label="Firm name *"><input value={firmName} onChange={e => setFirmName(e.target.value)} style={inputStyle} /></Field>
          <Field label="Registration number (optional)"><input value={registrationNumber} onChange={e => setRegistrationNumber(e.target.value)} style={inputStyle} /></Field>
          <Field label="SDL number (optional)"><input value={sdlNumber} onChange={e => setSdlNumber(e.target.value)} style={inputStyle} /></Field>
          <div style={{ display: "flex", gap: 10 }}>
            <Field label="Email"><input type="email" value={email} onChange={e => setEmail(e.target.value)} style={inputStyle} /></Field>
            <Field label="Phone"><input value={phone} onChange={e => setPhone(e.target.value)} style={inputStyle} /></Field>
          </div>
          <Field label="Physical address (optional)">
            <textarea value={physicalAddress} onChange={e => setPhysicalAddress(e.target.value)}
              style={{ ...inputStyle, minHeight: 50, resize: "vertical" as const, fontFamily: "inherit" }} />
          </Field>
          <Field label="Logo address (optional)"><input value={logoUrl} onChange={e => setLogoUrl(e.target.value)} placeholder="https://" style={inputStyle} /></Field>
          {error && <ErrorBox text={error} />}
          <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Profile" />
        </>
      )}
    </Modal>
  )
}

const TABS = ["service", "inputs", "employees", "groups", "components", "payruns", "sars", "deadlines", "feenotes", "portal"]

export function PayrollBureauPage({ initialClientId, initialTab, onOpenClient }: { initialClientId?: string | null; initialTab?: string; onOpenClient?: (id: string | null) => void }) {
  const [clients, setClients] = useState<PayClient[]>([])
  const [clientsLoading, setClientsLoading] = useState(true)
  const [rows, setRows] = useState<Record<string, BureauClientRow>>({})
  const [selected, setSelected] = useState<PayClient | null>(null)
  const [showNewClient, setShowNewClient] = useState(false)
  const [showEditClient, setShowEditClient] = useState(false)
  const [showBureauProfile, setShowBureauProfile] = useState(false)
  const [archiving, setArchiving] = useState(false)
  const [tab, setTab] = useState<Tab>("employees")
  const [search, setSearch] = useState("")

  const refetchClients = () => {
    setClientsLoading(true)
    payrollBureauApi.getClients().then(res => setClients(res.content)).finally(() => setClientsLoading(false))
    // Employee counts, last run and health come from the dashboard; the list still works without them.
    payrollBureauApi.getDashboard().then(d => setRows(Object.fromEntries(d.clients.map(r => [r.clientId, r])))).catch(() => setRows({}))
  }

  useEffect(() => { refetchClients() }, [])

  // The open client follows the address (so the dashboard can link straight to one).
  useEffect(() => {
    if (!initialClientId) { setSelected(null); return }
    const found = clients.find(c => c.id === initialClientId)
    if (found) setSelected(found)
  }, [initialClientId, clients])
  useEffect(() => { if (initialTab && TABS.includes(initialTab)) setTab(initialTab as Tab) }, [initialTab, initialClientId])

  const visibleClients = clients.filter(c =>
    !search || c.tradingName.toLowerCase().includes(search.toLowerCase()))

  const openClient = (c: PayClient) => { setSelected(c); setTab("employees"); onOpenClient?.(c.id) }
  const closeClient = () => { setSelected(null); onOpenClient?.(null) }

  const toggleArchive = async () => {
    if (!selected) return
    setArchiving(true)
    try {
      if (selected.status === "OFFBOARDED") await payrollBureauApi.reactivateClient(selected.id)
      else await payrollBureauApi.offboardClient(selected.id)
      const res = await payrollBureauApi.getClients()
      setClients(res.content)
      setSelected(res.content.find(c => c.id === selected.id) ?? null)
    } finally { setArchiving(false) }
  }

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif" }}>
      {!selected ? (
        <div>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-end", gap: 16, flexWrap: "wrap" as const, marginBottom: 18 }}>
            <div>
              <h1 style={pageTitle}>Clients</h1>
              <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>Your payroll clients, their people and where each one stands.</p>
            </div>
            <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
              <input aria-label="Search clients" placeholder="Search clients…" value={search} onChange={e => setSearch(e.target.value)} style={{ ...inputStyle, width: 240 }} />
              <button onClick={() => setShowBureauProfile(true)} style={btnSecondary}>Bureau profile</button>
              <button onClick={() => setShowNewClient(true)} style={btnPrimary}>+ Add client</button>
            </div>
          </div>
          {clientsLoading ? <Empty text="Loading…" /> : visibleClients.length === 0 ? (
            <Empty text={clients.length === 0 ? "No clients yet. Add your first one." : `No clients match "${search}"`} />
          ) : (
            <Table headers={["Client", "Consultant", "Employees", "Pays", "Fee", "Last run", "Health", "Status", ""]}>
              {visibleClients.map(c => {
                const r = rows[c.id]
                return (
                  <tr key={c.id} style={{ ...rowStyle, opacity: c.status === "OFFBOARDED" ? 0.55 : 1 }}>
                    <td style={{ ...cellStyle, fontWeight: 700 }}>{c.tradingName}</td>
                    <td style={cellStyle}>{c.consultantName ?? <span style={{ color: FAINT }}>Unassigned</span>}</td>
                    <td style={cellStyle}>{r ? r.employees : "—"}</td>
                    <td style={cellStyle}>{c.payFrequency.charAt(0) + c.payFrequency.slice(1).toLowerCase()}</td>
                    <td style={cellStyle}>{fmtR(c.perEmployeeFee)}<span style={{ color: FAINT }}> / employee</span></td>
                    <td style={cellStyle}>{r?.lastPayDate ? <>{fmtD(r.lastPayDate)} {r.lastRunStatus && <StatusBadge status={r.lastRunStatus} />}</> : <span style={{ color: FAINT }}>No runs yet</span>}</td>
                    <td style={cellStyle}>{r && c.status !== "OFFBOARDED" ? <StatusBadge status={r.health} /> : <span style={{ color: FAINT }}>—</span>}</td>
                    <td style={cellStyle}><StatusBadge status={c.onboarding && c.status !== "OFFBOARDED" ? "ONBOARDING" : c.status} /></td>
                    <td style={cellStyle}><button onClick={() => openClient(c)} style={btnLink}>Open</button></td>
                  </tr>
                )
              })}
            </Table>
          )}
        </div>
      ) : (
        <div>
          <button onClick={closeClient} style={{ ...btnLink, padding: 0, marginBottom: 10 }}>← All clients</button>
          <div style={{ ...card, marginBottom: 18 }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", gap: 12 }}>
              <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
                {(selected as any).hasLogo && <LogoImage clientId={selected.id} maxHeight={40} />}
                <div>
                  <h1 style={{ ...pageTitle, fontSize: 20 }}>{selected.tradingName}</h1>
                  <div style={{ fontSize: 12.5, color: MUTED, marginTop: 4, display: "flex", gap: 14, flexWrap: "wrap" as const }}>
                    <span>PAYE {selected.payeReference ?? "—"}</span>
                    <span>UIF {selected.uifReference ?? "—"}</span>
                    <span>SDL {selected.sdlReference ?? "exempt"}</span>
                    <span>{selected.payFrequency.charAt(0) + selected.payFrequency.slice(1).toLowerCase()}{(selected as any).payDay ? `, pay day ${(selected as any).payDay}` : ""}</span>
                  </div>
                  <div style={{ fontSize: 12.5, color: MUTED, marginTop: 2 }}>
                    {[(selected as any).contactName, selected.contactEmail, (selected as any).contactPhone].filter(Boolean).join(" · ")}
                  </div>
                  {(selected as any).address && <div style={{ fontSize: 12.5, color: FAINT, marginTop: 2, whiteSpace: "pre-wrap" as const }}>{(selected as any).address}</div>}
                </div>
              </div>
              <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
                <StatusBadge status={selected.status} />
                <button onClick={() => setShowEditClient(true)} style={btnSecondary}>Edit</button>
                <button onClick={toggleArchive} disabled={archiving}
                  style={{ ...btnSecondary, color: selected.status === "OFFBOARDED" ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)",
                    borderColor: selected.status === "OFFBOARDED" ? "var(--hf-success-solid-strong)" : "var(--hf-danger)" }}>
                  {archiving ? "…" : selected.status === "OFFBOARDED" ? "Reactivate" : "Offboard"}
                </button>
              </div>
            </div>
          </div>

          <div style={{ display: "flex", gap: 4, borderBottom: `1px solid ${BORDER}`, marginBottom: 20, overflowX: "auto" as const }}>
            {([
              ["service", "Service"], ["inputs", "Inputs"], ["employees", "Employees"], ["groups", "Pay Groups"], ["components", "Pay Items"], ["payruns", "Pay Runs"], ["sars", "SARS"], ["deadlines", "Deadlines"],
              ["feenotes", "Invoices"], ["portal", "Portal Access"],
            ] as [Tab, string][]).map(([id, label]) => (
              <button key={id} onClick={() => setTab(id)} style={{
                padding: "9px 14px", background: "none", border: "none", whiteSpace: "nowrap" as const,
                borderBottom: tab === id ? `2px solid ${NAVY}` : "2px solid transparent",
                color: tab === id ? NAVY_TEXT : MUTED, fontWeight: tab === id ? 700 : 500, fontSize: 13, cursor: "pointer", marginBottom: -1,
              }}>{label}</button>
            ))}
          </div>

          {tab === "inputs" && <InputsTab client={selected} />}
          {tab === "service" && <ServiceTab client={selected} onChanged={refetchClients} />}
          {tab === "employees" && <EmployeesTab client={selected} />}
          {tab === "groups" && <PayGroupsTab client={selected} />}
          {tab === "components" && <ComponentsTab />}
          {tab === "payruns" && <PayRunsTab client={selected} />}
          {tab === "sars" && <SarsTab client={selected} />}
          {tab === "deadlines" && <DeadlinesTab client={selected} />}
          {tab === "feenotes" && <FeeNotesTab client={selected} />}
          {tab === "portal" && <PortalAccessTab client={selected} />}
        </div>
      )}

      {showNewClient && (
        <NewClientModal onClose={() => setShowNewClient(false)}
          onCreated={() => { setShowNewClient(false); refetchClients() }} />
      )}
      {showEditClient && selected && (
        <EditClientModal client={selected} onClose={() => setShowEditClient(false)}
          onSaved={updated => { setShowEditClient(false); setSelected(updated); refetchClients() }} />
      )}
      {showBureauProfile && (
        <BureauProfileModal onClose={() => setShowBureauProfile(false)} />
      )}
    </div>
  )
}

// ── Client form (shared state + fields between New/Edit) ─────────────────────

function useClientFormState(initial?: Partial<PayClient> & {
  registrationNumber?: string; sdlReference?: string; payFrequency?: string;
  payDay?: number; contactName?: string; contactPhone?: string; notes?: string; address?: string
}) {
  const [tradingName, setTradingName] = useState(initial?.tradingName ?? "")
  const [registrationNumber, setRegistrationNumber] = useState((initial as any)?.registrationNumber ?? "")
  const [payeReference, setPayeReference] = useState((initial as any)?.payeReference ?? "")
  const [uifReference, setUifReference] = useState((initial as any)?.uifReference ?? "")
  const [sdlReference, setSdlReference] = useState((initial as any)?.sdlReference ?? "")
  const [payFrequency, setPayFrequency] = useState((initial as any)?.payFrequency ?? "MONTHLY")
  const [payDay, setPayDay] = useState((initial as any)?.payDay ? String((initial as any).payDay) : "")
  const [contactName, setContactName] = useState((initial as any)?.contactName ?? "")
  const [contactEmail, setContactEmail] = useState((initial as any)?.contactEmail ?? "")
  const [contactPhone, setContactPhone] = useState((initial as any)?.contactPhone ?? "")
  const [notes, setNotes] = useState((initial as any)?.notes ?? "")
  const [address, setAddress] = useState((initial as any)?.address ?? "")
  const [errors, setErrors] = useState<FieldErrors>({})

  const validate = (): boolean => {
    const e: FieldErrors = {}
    const nameErr = required(tradingName, "Trading name"); if (nameErr) e.tradingName = nameErr
    const emailErr = required(contactEmail, "Contact email") || validateEmail(contactEmail)
    if (emailErr) e.contactEmail = emailErr
    const phoneErr = validatePhone(contactPhone); if (phoneErr) e.contactPhone = phoneErr
    const dayErr = validateDayOfMonth(payDay); if (dayErr) e.payDay = dayErr
    setErrors(e)
    return Object.keys(e).length === 0
  }

  const toPayload = () => ({
    tradingName, registrationNumber: registrationNumber || undefined,
    payeReference: payeReference || undefined, uifReference: uifReference || undefined,
    sdlReference: sdlReference || undefined, payFrequency, payDay: payDay ? Number(payDay) : undefined,
    contactName: contactName || undefined, contactEmail, contactPhone: contactPhone || undefined,
    notes: notes || undefined, address: address || undefined,
  })

  return { tradingName, setTradingName, registrationNumber, setRegistrationNumber,
    payeReference, setPayeReference, uifReference, setUifReference, sdlReference, setSdlReference,
    payFrequency, setPayFrequency, payDay, setPayDay, contactName, setContactName,
    contactEmail, setContactEmail, contactPhone, setContactPhone, notes, setNotes,
    address, setAddress,
    errors, validate, toPayload }
}

function ClientFormFields({ state }: { state: ReturnType<typeof useClientFormState> }) {
  return (
    <>
      <Field label="Trading name *">
        <input value={state.tradingName} onChange={e => state.setTradingName(e.target.value)}
          style={{ ...inputStyle, ...(state.errors.tradingName ? errorInputStyle : {}) }} />
        <FieldError text={state.errors.tradingName} />
      </Field>
      <Field label="Registration number (optional)">
        <input value={state.registrationNumber} onChange={e => state.setRegistrationNumber(e.target.value)} style={inputStyle} />
      </Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="PAYE reference (optional)"><input value={state.payeReference} onChange={e => state.setPayeReference(e.target.value)} style={inputStyle} /></Field>
        <Field label="UIF reference (optional)"><input value={state.uifReference} onChange={e => state.setUifReference(e.target.value)} style={inputStyle} /></Field>
      </div>
      <Field label="SDL reference (optional — leave blank if exempt)">
        <input value={state.sdlReference} onChange={e => state.setSdlReference(e.target.value)} style={inputStyle} />
      </Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Pay frequency">
          <select value={state.payFrequency} onChange={e => state.setPayFrequency(e.target.value)} style={inputStyle}>
            <option value="MONTHLY">Monthly</option>
            <option value="FORTNIGHTLY">Fortnightly</option>
            <option value="WEEKLY">Weekly</option>
          </select>
        </Field>
        <Field label="Pay day (day of month)">
          <input type="number" min={1} max={31} value={state.payDay} onChange={e => state.setPayDay(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.payDay ? errorInputStyle : {}) }} placeholder="e.g. 25" />
          <FieldError text={state.errors.payDay} />
        </Field>
      </div>
      <p style={{ fontSize: 11.5, fontWeight: 700, color: MUTED, marginTop: 4, marginBottom: 6, textTransform: "uppercase" as const, letterSpacing: "0.03em" }}>Contact Person</p>
      <Field label="Contact name (optional)"><input value={state.contactName} onChange={e => state.setContactName(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Contact email *">
          <input value={state.contactEmail} onChange={e => state.setContactEmail(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.contactEmail ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.contactEmail} />
        </Field>
        <Field label="Contact phone (optional)">
          <input value={state.contactPhone} onChange={e => state.setContactPhone(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.contactPhone ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.contactPhone} />
        </Field>
      </div>
      <Field label="Notes (optional)">
        <textarea value={state.notes} onChange={e => state.setNotes(e.target.value)}
          style={{ ...inputStyle, minHeight: 60, resize: "vertical" as const, fontFamily: "inherit" }} />
      </Field>
      <Field label="Address (optional — appears on payslips)">
        <textarea value={state.address} onChange={e => state.setAddress(e.target.value)}
          style={{ ...inputStyle, minHeight: 50, resize: "vertical" as const, fontFamily: "inherit" }} />
      </Field>
    </>
  )
}

function NewClientModal({ onClose, onCreated }: { onClose: () => void; onCreated: () => void }) {
  const state = useClientFormState()
  const [saving, setSaving] = useState(false)
  const [submitError, setSubmitError] = useState("")

  const submit = async () => {
    if (!state.validate()) return
    setSaving(true); setSubmitError("")
    try {
      await payrollBureauApi.createClient(state.toPayload() as any)
      onCreated()
    } catch (e: any) {
      setSubmitError(e.response?.data?.message ?? "Failed to create client")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="New Payroll Client" onClose={onClose}>
      <ClientFormFields state={state} />
      <p style={{ fontSize: 11.5, color: FAINT, marginTop: -4, marginBottom: 12 }}>
        Logo can be added once the client is created — see Edit after saving.
      </p>
      {submitError && <ErrorBox text={submitError} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Create Client" />
    </Modal>
  )
}

function EditClientModal({ client, onClose, onSaved }: { client: PayClient; onClose: () => void; onSaved: (c: PayClient) => void }) {
  const state = useClientFormState(client as any)
  const [saving, setSaving] = useState(false)
  const [submitError, setSubmitError] = useState("")
  const [uploadingLogo, setUploadingLogo] = useState(false)
  const [logoRefreshKey, setLogoRefreshKey] = useState(0)
  const [hasLogo, setHasLogo] = useState((client as any).hasLogo)

  const submit = async () => {
    if (!state.validate()) return
    setSaving(true); setSubmitError("")
    try {
      const updated = await payrollBureauApi.updateClient(client.id, state.toPayload() as any)
      onSaved(updated)
    } catch (e: any) {
      setSubmitError(e.response?.data?.message ?? "Failed to save client")
    } finally { setSaving(false) }
  }

  const handleLogoUpload = async (file: File) => {
    setUploadingLogo(true)
    try {
      await payrollBureauApi.attachLogo(client.id, file)
      setHasLogo(true)
      setLogoRefreshKey(k => k + 1) // forces LogoImage to refetch rather than show a stale cached blob
    } catch (e: any) {
      alert(e.response?.data?.message ?? "Failed to upload logo")
    } finally { setUploadingLogo(false) }
  }

  return (
    <Modal title="Edit Payroll Client" onClose={onClose}>
      <ClientFormFields state={state} />

      <div style={{ borderTop: `1px solid ${BORDER}`, paddingTop: 14, marginTop: 4, marginBottom: 14 }}>
        <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: MUTED, marginBottom: 8 }}>
          Logo (appears on payslips)
        </label>
        {hasLogo && (
          <div style={{ marginBottom: 8 }}>
            <LogoImage clientId={client.id} refreshKey={logoRefreshKey} />
          </div>
        )}
        <label style={{ ...btnSecondary, display: "inline-block", opacity: uploadingLogo ? 0.6 : 1 }}>
          {uploadingLogo ? "Uploading…" : hasLogo ? "Replace Logo" : "Upload Logo"}
          <input type="file" accept="image/*" style={{ display: "none" }} disabled={uploadingLogo}
            onChange={e => { const f = e.target.files?.[0]; if (f) handleLogoUpload(f) }} />
        </label>
      </div>

      {submitError && <ErrorBox text={submitError} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Changes" />
    </Modal>
  )
}

// ── Employees ────────────────────────────────────────────────────────────────

function EmployeesTab({ client }: { client: PayClient }) {
  const [employees, setEmployees] = useState<PayEmployee[]>([])
  const [loading, setLoading] = useState(true)
  const [showNew, setShowNew] = useState(false)
  const [showImport, setShowImport] = useState(false)
  const [editing, setEditing] = useState<PayEmployee | null>(null)
  const [docsFor, setDocsFor] = useState<PayEmployee | null>(null)
  const [itemsFor, setItemsFor] = useState<PayEmployee | null>(null)
  const [etiFor, setEtiFor] = useState<PayEmployee | null>(null)
  const [groups, setGroups] = useState<PayGroup[]>([])

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getEmployees(client.id).then(setEmployees).finally(() => setLoading(false))
    payrollBureauApi.getPayGroups(client.id).then(setGroups).catch(() => setGroups([]))
  }
  useEffect(refetch, [client.id])

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginBottom: 12 }}>
        <button onClick={() => setShowImport(v => !v)} style={btnSecondary}>Import</button>
        <button onClick={() => setShowNew(true)} style={btnPrimary}>+ Add Employee</button>
      </div>
      {showImport && <ImportEmployees client={client} onClose={() => setShowImport(false)} onImported={refetch} />}
      {loading ? <Empty text="Loading…" /> : employees.length === 0 ? <Empty text="No employees added yet." /> : (
        <Table headers={["Employee #", "Name", "Email", "Gross Salary", "Pay group", "Status", ""]}>
          {employees.map(e => (
            <tr key={e.id} style={rowStyle}>
              <td style={cellStyle}>{e.employeeNumber}</td>
              <td style={cellStyle}>{e.fullName}</td>
              <td style={cellStyle}>{(e as any).email || <span style={{ color: FAINT }}>—</span>}</td>
              <td style={cellStyle}>{fmtR(e.grossSalary)}</td>
              <td style={cellStyle}><PayGroupSelect clientId={client.id} employee={e} groups={groups} onChanged={refetch} /></td>
              <td style={cellStyle}><StatusBadge status={e.status} />{e.changePending && <span style={{ marginLeft: 6, fontSize: 11, fontWeight: 700, color: "var(--hf-warning-text, #92400e)" }}>Change awaiting approval</span>}</td>
              <td style={cellStyle}>
                <div style={{ display: "flex", gap: 2, whiteSpace: "nowrap" as const }}>
                  <button onClick={() => setEditing(e)} style={btnLink}>Edit</button>
                  <button onClick={() => setItemsFor(e)} style={btnLink}>Pay items</button>
                  <button onClick={() => setEtiFor(e)} style={btnLink}>ETI</button>
                  <button onClick={() => setDocsFor(e)} style={btnLink}>Documents</button>
                </div>
              </td>
            </tr>
          ))}
        </Table>
      )}
      <PendingChanges clientId={client.id} refreshKey={employees.length + employees.filter(e => e.changePending).length} onChanged={refetch} />
      {showNew && <NewEmployeeModal clientId={client.id} onClose={() => setShowNew(false)}
        onCreated={() => { setShowNew(false); refetch() }} />}
      {editing && <EditEmployeeModal clientId={client.id} employee={editing} onClose={() => setEditing(null)}
        onSaved={() => { setEditing(null); refetch() }} />}
      {docsFor && <EmployeeDocumentsModal employee={docsFor} onClose={() => setDocsFor(null)} />}
      {etiFor && <EmployeeEtiModal clientId={client.id} employee={etiFor} onClose={() => setEtiFor(null)} onSaved={() => { setEtiFor(null); refetch() }} />}
      {itemsFor && <EmployeeComponentsModal clientId={client.id} employee={itemsFor} onClose={() => setItemsFor(null)} />}
    </div>
  )
}

// Held salary and bank-detail changes. A different user with the approve permission decides each one.
const CHANGE_FIELDS: [string, keyof PayEmployeeChange, keyof PayEmployeeChange, boolean][] = [
  ["Gross salary", "prevGrossSalary", "newGrossSalary", true],
  ["Travel allowance", "prevTravelAllowance", "newTravelAllowance", true],
  ["Pension", "prevPension", "newPension", true],
  ["Medical aid", "prevMedicalAid", "newMedicalAid", true],
  ["Bank", "prevBankName", "newBankName", false],
  ["Account number", "prevBankAccount", "newBankAccount", false],
  ["Branch code", "prevBankBranch", "newBankBranch", false],
]
const sameValue = (a: unknown, b: unknown, money: boolean) =>
  money ? Number(a ?? 0) === Number(b ?? 0) : String(a ?? "").trim() === String(b ?? "").trim()

export function PendingChanges({ clientId, refreshKey, onChanged }: { clientId: string; refreshKey: number; onChanged: () => void }) {
  const [items, setItems] = useState<PayEmployeeChange[]>([])
  const [error, setError] = useState("")
  const [busy, setBusy] = useState<string | null>(null)

  const load = () => { payrollBureauApi.getEmployeeChanges(clientId).then(r => setItems(r.filter(c => c.status === "PENDING"))).catch(() => setItems([])) }
  useEffect(load, [clientId, refreshKey])

  const decide = async (id: string, action: "approve" | "reject" | "cancel") => {
    setBusy(id); setError("")
    try {
      await payrollBureauApi.decideEmployeeChange(id, action)
      load(); onChanged()
    } catch (e: unknown) {
      setError((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? "That did not work. Try again.")
    } finally { setBusy(null) }
  }

  if (items.length === 0) return null
  return (
    <div role="region" aria-label="Changes awaiting approval" style={{ marginTop: 16, border: `1px solid ${BORDER}`, borderRadius: 8, padding: 12 }}>
      <div style={{ fontWeight: 700, fontSize: 13, color: INK, marginBottom: 4 }}>Changes awaiting approval</div>
      <div style={{ fontSize: 12, color: MUTED, marginBottom: 8 }}>
        Pay and bank-detail changes take effect only after a different user approves them. Payroll keeps using the old details until then.
      </div>
      {items.map(c => (
        <div key={c.id} style={{ borderTop: `1px solid ${BORDER}`, padding: "8px 0" }}>
          <div style={{ fontWeight: 600, fontSize: 13, color: INK }}>{c.employeeName} <span style={{ fontWeight: 400, color: MUTED }}>asked {fmtD(c.requestedAt)}</span></div>
          <ul style={{ margin: "4px 0 8px 16px", padding: 0, fontSize: 12.5, color: INK }}>
            {CHANGE_FIELDS.filter(([, p, n, money]) => !sameValue(c[p], c[n], money)).map(([label, p, n, money]) => (
              <li key={label}>{label}: {money ? fmtR(c[p]) : String(c[p] || "none")} → <strong>{money ? fmtR(c[n]) : String(c[n] || "none")}</strong></li>
            ))}
          </ul>
          <div style={{ display: "flex", gap: 6 }}>
            <button disabled={busy === c.id} onClick={() => decide(c.id, "approve")} style={btnPrimarySmall}>Approve</button>
            <button disabled={busy === c.id} onClick={() => decide(c.id, "reject")} style={btnSecondary}>Reject</button>
            <button disabled={busy === c.id} onClick={() => decide(c.id, "cancel")} style={btnSecondary}>Cancel my request</button>
          </div>
        </div>
      ))}
      {error && <div role="alert" style={{ marginTop: 8, fontSize: 12.5, color: "var(--hf-danger-text, #b91c1c)" }}>{error}</div>}
    </div>
  )
}

function useEmployeeFormState(initial?: Partial<PayEmployee> & { email?: string; taxNumber?: string; phone?: string }) {
  const [firstName, setFirstName] = useState(initial?.firstName ?? "")
  const [lastName, setLastName] = useState(initial?.lastName ?? "")
  const [email, setEmail] = useState(initial?.email ?? "")
  const [idNumber, setIdNumber] = useState((initial as any)?.idNumber ?? "")
  const [taxNumber, setTaxNumber] = useState(initial?.taxNumber ?? "")
  const [phone, setPhone] = useState(initial?.phone ?? "")
  const [dateOfBirth, setDateOfBirth] = useState((initial as any)?.dateOfBirth ?? "")
  const [grossSalary, setGrossSalary] = useState(initial?.grossSalary ? String(initial.grossSalary) : "")
  const [travelAllowance, setTravelAllowance] = useState((initial as any)?.travelAllowance ? String((initial as any).travelAllowance) : "0")
  const [pensionContribution, setPensionContribution] = useState((initial as any)?.pensionContribution ? String((initial as any).pensionContribution) : "0")
  const [medicalAidContribution, setMedicalAidContribution] = useState((initial as any)?.medicalAidContribution ? String((initial as any).medicalAidContribution) : "0")
  const [bankName, setBankName] = useState((initial as any)?.bankName ?? "")
  const [bankAccountNumber, setBankAccountNumber] = useState((initial as any)?.bankAccountNumber ?? "")
  const [bankBranchCode, setBankBranchCode] = useState((initial as any)?.bankBranchCode ?? "")
  const [errors, setErrors] = useState<FieldErrors>({})

  const validate = (): boolean => {
    const e: FieldErrors = {}
    const firstErr = required(firstName, "First name"); if (firstErr) e.firstName = firstErr
    const lastErr = required(lastName, "Last name"); if (lastErr) e.lastName = lastErr
    const salaryErr = validatePositiveNumber(grossSalary, "Gross salary"); if (salaryErr) e.grossSalary = salaryErr
    const emailErr = validateEmail(email); if (emailErr) e.email = emailErr
    const phoneErr = validatePhone(phone); if (phoneErr) e.phone = phoneErr
    const idErr = validateSaId(idNumber); if (idErr) e.idNumber = idErr
    const taxErr = validateTaxNumber(taxNumber); if (taxErr) e.taxNumber = taxErr
    setErrors(e)
    return Object.keys(e).length === 0
  }

  const toPayload = () => ({
    firstName, lastName, email: email || undefined, idNumber: idNumber || undefined,
    taxNumber: taxNumber || undefined, phone: phone || undefined,
    dateOfBirth: dateOfBirth || undefined,
    grossSalary: Number(grossSalary), travelAllowance: Number(travelAllowance || 0),
    pensionContribution: Number(pensionContribution || 0), medicalAidContribution: Number(medicalAidContribution || 0),
    bankName: bankName || undefined, bankAccountNumber: bankAccountNumber || undefined, bankBranchCode: bankBranchCode || undefined,
  })

  return { firstName, setFirstName, lastName, setLastName, email, setEmail, idNumber, setIdNumber,
    taxNumber, setTaxNumber, phone, setPhone, dateOfBirth, setDateOfBirth,
    grossSalary, setGrossSalary, travelAllowance, setTravelAllowance,
    pensionContribution, setPensionContribution, medicalAidContribution, setMedicalAidContribution,
    bankName, setBankName, bankAccountNumber, setBankAccountNumber, bankBranchCode, setBankBranchCode,
    errors, validate, toPayload }
}

function EmployeeFormFields({ state }: { state: ReturnType<typeof useEmployeeFormState> }) {
  return (
    <>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="First name *">
          <input value={state.firstName} onChange={e => state.setFirstName(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.firstName ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.firstName} />
        </Field>
        <Field label="Last name *">
          <input value={state.lastName} onChange={e => state.setLastName(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.lastName ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.lastName} />
        </Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Email (optional — for digital payslips)">
          <input type="email" value={state.email} onChange={e => state.setEmail(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.email ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.email} />
        </Field>
        <Field label="Phone (optional)">
          <input value={state.phone} onChange={e => state.setPhone(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.phone ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.phone} />
        </Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="ID number">
          <input value={state.idNumber} onChange={e => state.setIdNumber(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.idNumber ? errorInputStyle : {}) }} placeholder="13 digits" />
          <FieldError text={state.errors.idNumber} />
        </Field>
        <Field label="Tax number">
          <input value={state.taxNumber} onChange={e => state.setTaxNumber(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.taxNumber ? errorInputStyle : {}) }} placeholder="10 digits" />
          <FieldError text={state.errors.taxNumber} />
        </Field>
      </div>
      <Field label="Date of birth"><input type="date" value={state.dateOfBirth} onChange={e => state.setDateOfBirth(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Gross salary (monthly) *">
          <input type="number" value={state.grossSalary} onChange={e => state.setGrossSalary(e.target.value)}
            style={{ ...inputStyle, ...(state.errors.grossSalary ? errorInputStyle : {}) }} />
          <FieldError text={state.errors.grossSalary} />
        </Field>
        <Field label="Travel allowance"><input type="number" value={state.travelAllowance} onChange={e => state.setTravelAllowance(e.target.value)} style={inputStyle} /></Field>
      </div>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Pension contribution"><input type="number" value={state.pensionContribution} onChange={e => state.setPensionContribution(e.target.value)} style={inputStyle} /></Field>
        <Field label="Medical aid contribution"><input type="number" value={state.medicalAidContribution} onChange={e => state.setMedicalAidContribution(e.target.value)} style={inputStyle} /></Field>
      </div>
      <p style={{ fontSize: 11.5, fontWeight: 700, color: MUTED, marginTop: 4, marginBottom: 6, textTransform: "uppercase" as const, letterSpacing: "0.03em" }}>Banking Details</p>
      <Field label="Bank name"><input value={state.bankName} onChange={e => state.setBankName(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Account number"><input value={state.bankAccountNumber} onChange={e => state.setBankAccountNumber(e.target.value)} style={inputStyle} /></Field>
        <Field label="Branch code"><input value={state.bankBranchCode} onChange={e => state.setBankBranchCode(e.target.value)} style={inputStyle} /></Field>
      </div>
    </>
  )
}

function NewEmployeeModal({ clientId, onClose, onCreated }: { clientId: string; onClose: () => void; onCreated: () => void }) {
  const state = useEmployeeFormState()
  const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10))
  const [saving, setSaving] = useState(false)
  const [submitError, setSubmitError] = useState("")

  const submit = async () => {
    if (!state.validate()) return
    setSaving(true); setSubmitError("")
    try {
      await payrollBureauApi.createEmployee(clientId, { ...state.toPayload(), startDate } as any)
      onCreated()
    } catch (e: any) {
      setSubmitError(e.response?.data?.message ?? "Failed to add employee")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="Add Employee" onClose={onClose}>
      <EmployeeFormFields state={state} />
      <Field label="Start date"><input type="date" value={startDate} onChange={e => setStartDate(e.target.value)} style={inputStyle} /></Field>
      {submitError && <ErrorBox text={submitError} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Add Employee" />
    </Modal>
  )
}

function EditEmployeeModal({ clientId, employee, onClose, onSaved }: { clientId: string; employee: PayEmployee; onClose: () => void; onSaved: () => void }) {
  const state = useEmployeeFormState(employee as any)
  const [saving, setSaving] = useState(false)
  const [submitError, setSubmitError] = useState("")

  const submit = async () => {
    if (!state.validate()) return
    setSaving(true); setSubmitError("")
    try {
      await payrollBureauApi.updateEmployee(clientId, employee.id, state.toPayload() as any)
      onSaved()
    } catch (e: any) {
      setSubmitError(e.response?.data?.message ?? "Failed to save employee")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Edit Employee — ${employee.fullName}`} onClose={onClose}>
      <EmployeeFormFields state={state} />
      {submitError && <ErrorBox text={submitError} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Save Changes" />
    </Modal>
  )
}

function EmployeeDocumentsModal({ employee, onClose }: { employee: PayEmployee; onClose: () => void }) {
  const [docs, setDocs] = useState<any[]>([])
  const [loading, setLoading] = useState(true)
  const [docType, setDocType] = useState("ID_DOCUMENT")
  const [uploading, setUploading] = useState(false)
  const [error, setError] = useState("")
  const [downloadingId, setDownloadingId] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getEmployeeDocuments(employee.id).then(setDocs).finally(() => setLoading(false))
  }
  useEffect(refetch, [employee.id])

  const handleUpload = async (file: File) => {
    setUploading(true); setError("")
    try {
      await payrollBureauApi.uploadDocument(employee.id, file, docType)
      refetch()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to upload document")
    } finally { setUploading(false) }
  }

  const handleDownload = async (documentId: string, fileName: string) => {
    setDownloadingId(documentId)
    try {
      const blob = await payrollBureauApi.downloadDocument(documentId)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url; a.download = fileName
      document.body.appendChild(a); a.click(); a.remove()
      window.URL.revokeObjectURL(url)
    } catch {
      alert("Failed to download document")
    } finally { setDownloadingId(null) }
  }

  return (
    <Modal title={`Documents — ${employee.fullName}`} onClose={onClose}>
      {loading ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>Loading…</div>
      ) : docs.length === 0 ? (
        <div style={{ color: FAINT, fontSize: 13, padding: "12px 0" }}>No documents on file yet.</div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 6, marginBottom: 16 }}>
          {docs.map((d: any) => (
            <div key={d.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center",
              padding: "8px 10px", background: CANVAS, borderRadius: 6 }}>
              <div>
                <div style={{ fontSize: 12.5, fontWeight: 600, color: INK }}>{d.fileName}</div>
                <div style={{ fontSize: 11, color: FAINT }}>{d.docType?.replace(/_/g, " ")} · {fmtD(d.uploadedAt)}</div>
              </div>
              <button onClick={() => handleDownload(d.id, d.fileName)} disabled={downloadingId === d.id}
                style={{ ...btnSecondary, padding: "4px 10px", fontSize: 11 }}>
                {downloadingId === d.id ? "…" : "Download"}
              </button>
            </div>
          ))}
        </div>
      )}
      <div style={{ borderTop: `1px solid ${BORDER}`, paddingTop: 14 }}>
        <Field label="Document type">
          <select value={docType} onChange={e => setDocType(e.target.value)} style={inputStyle}>
            <option value="ID_DOCUMENT">ID document</option>
            <option value="TAX_CERTIFICATE">Tax certificate</option>
            <option value="EMPLOYMENT_CONTRACT">Employment contract</option>
            <option value="BANKING_DETAILS">Banking details</option>
            <option value="OTHER">Other</option>
          </select>
        </Field>
        {error && <ErrorBox text={error} />}
        <label style={{ ...btnPrimary, display: "inline-block", opacity: uploading ? 0.6 : 1 }}>
          {uploading ? "Uploading…" : "Upload File"}
          <input type="file" style={{ display: "none" }} disabled={uploading}
            onChange={e => { const f = e.target.files?.[0]; if (f) handleUpload(f) }} />
        </label>
      </div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}>
        <button onClick={onClose} style={btnSecondary}>Close</button>
      </div>
    </Modal>
  )
}

// ── Pay Runs ─────────────────────────────────────────────────────────────────

function PayRunsTab({ client }: { client: PayClient }) {
  const [payRuns, setPayRuns] = useState<PayRun[]>([])
  const [loading, setLoading] = useState(true)
  const [showNew, setShowNew] = useState(false)
  const [expandedRun, setExpandedRun] = useState<string | null>(null)
  const [payslips, setPayslips] = useState<Payslip[]>([])
  const [processingId, setProcessingId] = useState<string | null>(null)
  const [generatingFeeNoteFor, setGeneratingFeeNoteFor] = useState<PayRun | null>(null)
  const [emailingRunId, setEmailingRunId] = useState<string | null>(null)
  const [emailResult, setEmailResult] = useState<EmailResult | null>(null)
  const [review, setReview] = useState<PayRunReview | null>(null)
  const [explained, setExplained] = useState<ExceptionItem[]>([])
  const [itemsRun, setItemsRun] = useState<PayRun | null>(null)
  const [itemsEmployees, setItemsEmployees] = useState<PayEmployee[]>([])
  const [runGroups, setRunGroups] = useState<PayGroup[]>([])
  const [approvalRequired, setApprovalRequired] = useState(!!client.clientApprovalRequired)
  const toggleApproval = async (required: boolean) => {
    try { await payrollBureauApi.setClientApproval(client.id, required); setApprovalRequired(required) }
    catch (e: unknown) { alert((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? "Failed to change client approval") }
  }
  useEffect(() => { payrollBureauApi.getPayGroups(client.id).then(setRunGroups).catch(() => setRunGroups([])) }, [client.id])
  const openItems = async (run: PayRun) => {
    try { setItemsEmployees(await payrollBureauApi.getEmployees(client.id)); setItemsRun(run) }
    catch { alert("Failed to load the employees") }
  }
  const handleReview = async (id: string) => {
    try {
      const r = await payrollBureauApi.getPayRunReview(id)
      // The reasons given for warnings, so the reviewer can see them. A failure here must not hide the checks.
      setExplained(await payrollBureauApi.getRunExceptions(id).then(x => x.filter(e => e.status === "EXPLAINED")).catch(() => []))
      setReview(r)
    }
    catch { alert("Failed to load the checks for this pay run") }
  }
  const [downloadingId, setDownloadingId] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getPayRuns(client.id).then(res => setPayRuns(res.content)).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleProcess = async (id: string) => {
    setProcessingId(id)
    try {
      await payrollBureauApi.processPayRun(id)
      refetch()
    } catch (e: any) {
      alert(e.response?.data?.message ?? "Failed to process pay run")
    } finally { setProcessingId(null) }
  }

  // Run lifecycle: calculate -> approve (a different user) -> finalise; a finalised run is only ever reversed.
  const runStep = async (id: string, step: () => Promise<unknown>, failure: string) => {
    setProcessingId(id)
    try {
      await step()
      refetch()
    } catch (e: unknown) {
      alert((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? failure)
    } finally { setProcessingId(null) }
  }
  const saveBlob = (blob: Blob, name: string) => {
    const url = window.URL.createObjectURL(blob)
    const a = document.createElement("a")
    a.href = url; a.download = name
    document.body.appendChild(a); a.click(); a.remove()
    window.URL.revokeObjectURL(url)
  }
  const failure = (e: unknown, fallback: string) =>
    alert((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback)
  // Download the run's bank file, making the first one if there is none. A replacement is made only on purpose, with a reason.
  const handleBankFile = async (run: PayRun, replace: boolean) => {
    setProcessingId(run.id)
    try {
      const files = await payrollBureauApi.getBankFiles(run.id)
      let file = files.find(f => f.status === "ACTIVE")
      if (replace || !file) {
        let reason: string | undefined
        if (file) {
          const answer = window.prompt("Why is a new bank file needed? The earlier file will be marked replaced.")
          if (!answer || !answer.trim()) return
          reason = answer.trim()
        }
        file = await payrollBureauApi.createBankFile(run.id, reason)
        if (file.excluded.length > 0) alert("Left out of the bank file:\n" + file.excluded.join("\n"))
      }
      saveBlob(await payrollBureauApi.downloadBankFile(run.id, file.id), `${run.payRunNumber}-bank-${file.fileNumber}.csv`)
    } catch (e: unknown) { failure(e, "Failed to make the bank file") }
    finally { setProcessingId(null) }
  }
  const handleJournal = async (run: PayRun) => {
    try { saveBlob(await payrollBureauApi.downloadJournal(run.id), `${run.payRunNumber}-journal.csv`) }
    catch (e: unknown) { failure(e, "Failed to make the journal") }
  }
  const handleReverse = (id: string) => {
    const reason = window.prompt("Why is this pay run being reversed? The run and its payslips stay on record.")
    if (!reason || !reason.trim()) return
    runStep(id, () => payrollBureauApi.reversePayRun(id, reason.trim()), "Failed to reverse pay run")
  }

  const handleExpand = async (run: PayRun) => {
    if (expandedRun === run.id) { setExpandedRun(null); return }
    setExpandedRun(run.id)
    if (run.status !== "DRAFT") {
      setPayslips(await payrollBureauApi.getPayslips(run.id))
    }
  }

  const handleEmailAll = async (runId: string) => {
    setEmailingRunId(runId)
    try {
      const result = await payrollBureauApi.emailPayslips(runId)
      setEmailResult(result)
    } catch (e: any) {
      alert(e.response?.data?.message ?? "Failed to send payslips")
    } finally { setEmailingRunId(null) }
  }

  const handleDownloadPdf = async (runId: string, payslipId: string, employeeName: string) => {
    setDownloadingId(payslipId)
    try {
      const blob = await payrollBureauApi.downloadPayslipPdf(runId, payslipId)
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url; a.download = `Payslip - ${employeeName}.pdf`
      document.body.appendChild(a); a.click(); a.remove()
      window.URL.revokeObjectURL(url)
    } catch {
      alert("Failed to download payslip")
    } finally { setDownloadingId(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
        <label style={{ fontSize: 12.5, color: MUTED, display: "flex", gap: 6, alignItems: "center" }}>
          <input type="checkbox" checked={approvalRequired} onChange={e => toggleApproval(e.target.checked)} />
          This client approves its pay runs in the client portal before they are finalised
        </label>
        <button onClick={() => setShowNew(true)} style={btnPrimary}>+ New Pay Run</button>
      </div>
      <PayeMethodToggle clientId={client.id} initial={client.payeMethod} />
      {loading ? <Empty text="Loading…" /> : payRuns.length === 0 ? <Empty text="No pay runs yet." /> : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {payRuns.map(r => (
            <div key={r.id} style={{ background: "var(--hf-surface)", border: `1px solid ${BORDER}`, borderRadius: 8 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: "12px 16px", cursor: "pointer" }}
                onClick={() => handleExpand(r)}>
                <div>
                  <div style={{ fontWeight: 700, fontSize: 13.5, color: INK }}>
                    {r.payRunNumber} — {fmtD(r.periodStart)} to {fmtD(r.periodEnd)}
                    {r.payGroupId && <span style={{ fontWeight: 500, color: MUTED }}> · {runGroups.find(g => g.id === r.payGroupId)?.name ?? "Pay group"}</span>}
                  </div>
                  <div style={{ fontSize: 11.5, color: FAINT, marginTop: 2 }}>
                    Pay date {fmtD(r.payDate)}{r.status !== "DRAFT" && ` · ${r.employeeCount} employees · Net ${fmtR(r.totalNet)}`}
                    {r.status === "REVERSED" && r.reversalReason && ` · Reversed: ${r.reversalReason}`}
                    {r.status === "AWAITING_CLIENT" && " · Waiting for the client to approve"}
                    {r.status === "DRAFT" && r.clientDeclineReason && ` · Declined by the client: ${r.clientDeclineReason}`}
                  </div>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
                  <StatusBadge status={r.status} />
                  {r.status === "REVERSED" && (
                    <button onClick={e => { e.stopPropagation(); handleJournal(r) }} style={btnSecondary}>Reversal journal</button>
                  )}
                  {r.status !== "REVERSED" && (
                    <button onClick={e => { e.stopPropagation(); handleReview(r.id) }} style={btnSecondary}>
                      {r.status === "DRAFT" ? "Check" : "Compare"}
                    </button>
                  )}
                  {r.status === "DRAFT" && (
                    <button onClick={e => { e.stopPropagation(); openItems(r) }} style={btnSecondary}>Items</button>
                  )}
                  {r.status === "DRAFT" && (
                    <button onClick={e => { e.stopPropagation(); handleProcess(r.id) }} disabled={processingId === r.id}
                      style={btnPrimarySmall}>{processingId === r.id ? "Calculating…" : "Calculate"}</button>
                  )}
                  {(r.status === "CALCULATED" || r.status === "APPROVED" || r.status === "AWAITING_CLIENT" || r.status === "CLIENT_APPROVED") && (
                    <button onClick={e => { e.stopPropagation(); runStep(r.id, () => payrollBureauApi.reopenPayRun(r.id), "Failed to reopen pay run") }}
                      disabled={processingId === r.id} style={btnSecondary}>Reopen</button>
                  )}
                  {r.status === "CALCULATED" && (
                    <button onClick={e => { e.stopPropagation(); runStep(r.id, () => payrollBureauApi.approvePayRun(r.id), "Failed to approve pay run") }}
                      disabled={processingId === r.id} style={btnPrimarySmall}>Approve</button>
                  )}
                  {r.status === "APPROVED" && approvalRequired && (
                    <button onClick={e => { e.stopPropagation(); runStep(r.id, () => payrollBureauApi.sendPayRunToClient(r.id), "Failed to send the pay run to the client") }}
                      disabled={processingId === r.id} style={btnPrimarySmall}>Send to client</button>
                  )}
                  {(r.status === "CLIENT_APPROVED" || (r.status === "APPROVED" && !approvalRequired)) && (
                    <button onClick={e => { e.stopPropagation(); runStep(r.id, () => payrollBureauApi.finalisePayRun(r.id), "Failed to finalise pay run") }}
                      disabled={processingId === r.id} style={btnPrimarySmall}>Finalise</button>
                  )}
                  {r.status === "FINALISED" && (
                    <>
                      <button onClick={e => { e.stopPropagation(); handleEmailAll(r.id) }} disabled={emailingRunId === r.id}
                        style={btnPrimarySmall}>{emailingRunId === r.id ? "Sending…" : "Email All Payslips"}</button>
                      <button onClick={e => { e.stopPropagation(); setGeneratingFeeNoteFor(r) }} style={btnPrimarySmall}>
                        Generate Invoice
                      </button>
                      <button onClick={e => { e.stopPropagation(); handleBankFile(r, false) }} disabled={processingId === r.id}
                        style={btnSecondary}>Bank file</button>
                      <button onClick={e => { e.stopPropagation(); handleBankFile(r, true) }} disabled={processingId === r.id}
                        style={btnSecondary}>Replace bank file</button>
                      <button onClick={e => { e.stopPropagation(); handleJournal(r) }} style={btnSecondary}>Journal</button>
                      <button onClick={e => { e.stopPropagation(); handleReverse(r.id) }} disabled={processingId === r.id}
                        style={btnSecondary}>Reverse</button>
                    </>
                  )}
                </div>
              </div>
              {expandedRun === r.id && r.status !== "DRAFT" && (
                <div style={{ borderTop: `1px solid ${BORDER}`, padding: 12 }}>
                  <Table headers={["Employee", "Gross", "PAYE", "UIF", "Net Pay", ""]}>
                    {payslips.map(p => (
                      <tr key={p.id} style={rowStyle}>
                        <td style={cellStyle}>{p.employeeName}</td>
                        <td style={cellStyle}>{fmtR(p.grossSalary)}</td>
                        <td style={cellStyle}>{fmtR(p.payeAmount)}</td>
                        <td style={cellStyle}>{fmtR(p.uifEmployee)}</td>
                        <td style={cellStyle}><strong>{fmtR(p.netPay)}</strong></td>
                        <td style={cellStyle}>
                          <button onClick={() => handleDownloadPdf(r.id, p.id, p.employeeName)} disabled={downloadingId === p.id}
                            style={{ ...btnSecondary, padding: "4px 10px", fontSize: 11 }}>
                            {downloadingId === p.id ? "…" : "Download / Print"}
                          </button>
                        </td>
                      </tr>
                    ))}
                  </Table>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      {showNew && <NewPayRunModal clientId={client.id} onClose={() => setShowNew(false)}
        onCreated={() => { setShowNew(false); refetch() }} />}
      {generatingFeeNoteFor && (
        <GenerateFeeNoteModal client={client} payRun={generatingFeeNoteFor}
          onClose={() => setGeneratingFeeNoteFor(null)}
          onGenerated={() => setGeneratingFeeNoteFor(null)} />
      )}
      {itemsRun && <RunItemsModal run={itemsRun} employees={itemsEmployees} onClose={() => setItemsRun(null)} />}
      {review && (
        <Modal title={review.status === "DRAFT" ? "Checks before calculating" : `Compared with ${review.previousRunNumber ?? "the previous run"}`}
          onClose={() => setReview(null)}>
          {review.findings.length === 0 ? (
            <p style={{ fontSize: 13.5, color: INK }}>
              {review.status === "DRAFT" ? "Nothing to fix or look at." : review.previousRunNumber ? "No differences worth flagging." : "There is no earlier run to compare with."}
            </p>
          ) : (
            <ul style={{ margin: 0, paddingLeft: 18, fontSize: 13, color: INK, display: "flex", flexDirection: "column", gap: 6 }}>
              {review.findings.map((f, i) => (
                <li key={i}>
                  <strong style={{ color: f.severity === "BLOCK" ? "var(--hf-danger-text, #b91c1c)" : "var(--hf-warning-text)" }}>
                    {f.severity === "BLOCK" ? "Must fix: " : "Look at: "}
                  </strong>{f.message}
                </li>
              ))}
            </ul>
          )}
          {explained.length > 0 && (
            <div style={{ marginTop: 14 }}>
              <div style={{ fontSize: 12, fontWeight: 700, color: MUTED, textTransform: "uppercase" as const }}>Explained by the consultant</div>
              <ul style={{ margin: "6px 0 0", paddingLeft: 18, fontSize: 13, color: INK, display: "flex", flexDirection: "column", gap: 6 }}>
                {explained.map(e => (
                  <li key={e.id}>{e.message}<div style={{ fontSize: 12, color: MUTED }}>{e.explainedByName ? `${e.explainedByName}: ` : ""}{e.note}</div></li>
                ))}
              </ul>
            </div>
          )}
        </Modal>
      )}
      {emailResult && (
        <Modal title="Payslips Sent" onClose={() => setEmailResult(null)}>
          <p style={{ fontSize: 13.5, color: INK, marginBottom: 10 }}>
            <strong>{emailResult.sent}</strong> payslip{emailResult.sent !== 1 ? "s" : ""} emailed successfully.
            {(emailResult.alreadySent ?? 0) > 0 && <> {emailResult.alreadySent} had already been sent and {emailResult.alreadySent === 1 ? "was" : "were"} not sent again.</>}
          </p>
          {(emailResult.failed ?? 0) > 0 && (
            <div role="alert" style={{ background: "var(--hf-danger-soft, #fef2f2)", border: "1px solid var(--hf-danger-border, #fecaca)", borderRadius: 6, padding: 12, marginBottom: 10, fontSize: 12.5, color: "var(--hf-danger-text, #b91c1c)" }}>
              <strong>{emailResult.failed}</strong> payslip{emailResult.failed !== 1 ? "s" : ""} could not be sent
              ({(emailResult.failedEmployeeNames ?? []).join(", ")}). Click "Email all" again to retry only those.
            </div>
          )}
          {emailResult.skippedNoEmail > 0 && (
            <div style={{ background: "var(--hf-warning-soft)", border: "1px solid var(--hf-warning-border)", borderRadius: 6, padding: 12, fontSize: 12.5, color: "var(--hf-warning-text-deep)" }}>
              <strong>{emailResult.skippedNoEmail}</strong> employee{emailResult.skippedNoEmail !== 1 ? "s have" : " has"} no email on file
              and {emailResult.skippedNoEmail !== 1 ? "were" : "was"} skipped — use "Download / Print" for{" "}
              {emailResult.skippedEmployeeNames.join(", ")}.
            </div>
          )}
          <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 14 }}>
            <button onClick={() => setEmailResult(null)} style={btnPrimary}>Close</button>
          </div>
        </Modal>
      )}
    </div>
  )
}

function GenerateFeeNoteModal({ client, payRun, onClose, onGenerated }: { client: PayClient; payRun: PayRun; onClose: () => void; onGenerated: () => void }) {
  const vat = useInvoiceVat({ lines: ["Payroll fee"], supplies: ["PAYROLL"] })
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  const submit = async () => {
    setSaving(true); setError("")
    try {
      const today = new Date().toISOString().slice(0, 10)
      const due = new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10)
      await payrollBureauApi.generateFeeNote(client.id, {
        payRunId: payRun.id, invoiceDate: today, dueDate: due, includeVat: true, ...(vat.body.lowerVat ? { lowerVat: vat.body.lowerVat.map(l => ({ ...l, line: null })) } : {}),   // the run and the fixed charges alike
      })
      onGenerated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to generate invoice")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Generate Invoice — ${payRun.payRunNumber}`} onClose={onClose}>
      <p style={{ fontSize: 13, color: MUTED, marginBottom: 14 }}>
        Generates your bureau fee invoice for this processed pay run ({payRun.employeeCount} employees). See it in the Invoices tab once created.
      </p>
      {vat.view}
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={vat.problem ? () => setError(vat.problem ?? "") : submit} saving={saving} submitLabel="Generate" />
    </Modal>
  )
}

function NewPayRunModal({ clientId, onClose, onCreated }: { clientId: string; onClose: () => void; onCreated: () => void }) {
  const today = new Date()
  const firstOfMonth = new Date(today.getFullYear(), today.getMonth(), 1).toISOString().slice(0, 10)
  const lastOfMonth = new Date(today.getFullYear(), today.getMonth() + 1, 0).toISOString().slice(0, 10)
  const [periodStart, setPeriodStart] = useState(firstOfMonth)
  const [periodEnd, setPeriodEnd] = useState(lastOfMonth)
  const [payDate, setPayDate] = useState(lastOfMonth)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const [groups, setGroups] = useState<PayGroup[]>([])
  const [groupId, setGroupId] = useState("")
  useEffect(() => { payrollBureauApi.getPayGroups(clientId).then(setGroups).catch(() => setGroups([])) }, [clientId])

  const submit = async () => {
    setSaving(true); setError("")
    try {
      await payrollBureauApi.createPayRun(clientId, { periodStart, periodEnd, payDate, payGroupId: groupId || undefined })
      onCreated()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to create pay run")
    } finally { setSaving(false) }
  }

  return (
    <Modal title="New Pay Run" onClose={onClose}>
      <GroupPeriodPicker groups={groups} value={groupId} onPick={(id, p) => {
        setGroupId(id)
        if (p) { setPeriodStart(p.start); setPeriodEnd(p.end); setPayDate(p.payDate) }
      }} />
      <Field label="Period start"><input type="date" value={periodStart} onChange={e => setPeriodStart(e.target.value)} style={inputStyle} /></Field>
      <Field label="Period end"><input type="date" value={periodEnd} min={periodStart} onChange={e => setPeriodEnd(e.target.value)} style={inputStyle} /></Field>
      <Field label="Pay date"><input type="date" value={payDate} onChange={e => setPayDate(e.target.value)} style={inputStyle} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Create Pay Run" />
    </Modal>
  )
}

// ── Deadlines ────────────────────────────────────────────────────────────────

function DeadlinesTab({ client }: { client: PayClient }) {
  const [deadlines, setDeadlines] = useState<PayDeadline[]>([])
  const [loading, setLoading] = useState(true)
  const [generating, setGenerating] = useState(false)
  const [filingId, setFilingId] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getDeadlines(client.id).then(setDeadlines).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleGenerate = async () => {
    setGenerating(true)
    try {
      await payrollBureauApi.generateDeadlines(client.id, new Date().getFullYear())
      refetch()
    } finally { setGenerating(false) }
  }

  const handleMarkFiled = async (id: string) => {
    setFilingId(id)
    try { await payrollBureauApi.markDeadlineFiled(id); refetch() }
    finally { setFilingId(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginBottom: 12 }}>
        <button onClick={handleGenerate} disabled={generating} style={btnPrimary}>
          {generating ? "Generating…" : `Generate ${new Date().getFullYear()} Deadlines`}
        </button>
      </div>
      {loading ? <Empty text="Loading…" /> : deadlines.length === 0 ? <Empty text="No deadlines generated yet." /> : (
        <Table headers={["Type", "Period", "Due Date", "Status", ""]}>
          {deadlines.map(d => (
            <tr key={d.id} style={rowStyle}>
              <td style={cellStyle}>{d.deadlineType === "EMP501_INTERIM" ? "EMP501 interim" : d.deadlineType}</td>
              <td style={cellStyle}>{d.periodMonth ? `${d.periodYear}/${String(d.periodMonth).padStart(2, "0")}` : d.periodYear}</td>
              <td style={cellStyle}>{fmtD(d.adjustedDueDate)}</td>
              <td style={cellStyle}><StatusBadge status={d.status} /></td>
              <td style={cellStyle}>
                {d.status === "PENDING" && (
                  <button onClick={() => handleMarkFiled(d.id)} disabled={filingId === d.id} style={btnSecondary}>
                    {filingId === d.id ? "…" : "Mark Filed"}
                  </button>
                )}
              </td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

// ── Fee Notes ────────────────────────────────────────────────────────────────

function FeeNotesTab({ client }: { client: PayClient }) {
  const [feeNotes, setFeeNotes] = useState<PayFeeNote[]>([])
  const [loading, setLoading] = useState(true)
  const [payingNote, setPayingNote] = useState<PayFeeNote | null>(null)
  const [cancellingNote, setCancellingNote] = useState<PayFeeNote | null>(null)

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getFeeNotes(client.id).then(res => setFeeNotes(res.content)).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleSend = async (id: string) => {
    await payrollBureauApi.sendFeeNote(id)
    refetch()
  }

  return (
    <div>
      <PricingSection client={client} />
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>
        Generate invoices from the Pay Runs tab once a run is processed.
      </p>
      {loading ? <Empty text="Loading…" /> : feeNotes.length === 0 ? <Empty text="No invoices yet." /> : (
        <Table headers={["Invoice #", "Date", "Total", "Balance", "Status", ""]}>
          {feeNotes.map(f => (
            <tr key={f.id} style={rowStyle}>
              <td style={cellStyle}>{f.invoiceNumber}</td>
              <td style={cellStyle}>{fmtD(f.invoiceDate)}</td>
              <td style={cellStyle}>{fmtR(f.total)}<VatNote invoice={f} /></td>
              <td style={cellStyle}>{fmtR(f.balance)}</td>
              <td style={cellStyle}><StatusBadge status={f.status} /></td>
              <td style={cellStyle}>
                <div style={{ display: "flex", gap: 6 }}>
                  {f.status === "DRAFT" && <button onClick={() => handleSend(f.id)} style={btnSecondary}>Send</button>}
                  {f.status !== "CANCELLED" && f.amountPaid === 0 && (
                    <button onClick={() => setCancellingNote(f)} style={btnSecondary}>Cancel</button>
                  )}
                  {f.status !== "DRAFT" && f.status !== "CANCELLED" && f.balance > 0 && (
                    <button onClick={() => setPayingNote(f)} style={btnSecondary}>Record Payment</button>
                  )}
                </div>
              </td>
            </tr>
          ))}
        </Table>
      )}
      {cancellingNote && (
        <CancelFeeNoteModal feeNote={cancellingNote} onClose={() => setCancellingNote(null)}
          onCancelled={() => { setCancellingNote(null); refetch() }} />
      )}
      {payingNote && (
        <RecordPaymentModal feeNote={payingNote} onClose={() => setPayingNote(null)}
          onRecorded={() => { setPayingNote(null); refetch() }} />
      )}
    </div>
  )
}

function RecordPaymentModal({ feeNote, onClose, onRecorded }: { feeNote: PayFeeNote; onClose: () => void; onRecorded: () => void }) {
  const [amount, setAmount] = useState(String(feeNote.balance))
  const [paidDate, setPaidDate] = useState(new Date().toISOString().slice(0, 10))
  const [method, setMethod] = useState("EFT")
  const [reference, setReference] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const [accounts, setAccounts] = useState<BankAccountOption[]>([])
  const [bankAccountId, setBankAccountId] = useState("")
  // One key for each opening of this window: pressing twice is one payment.
  const [key] = useState(() => crypto.randomUUID())
  useEffect(() => {
    fetchBankAccounts().then(all => {
      const open = all.filter(b => b.active !== false)
      setAccounts(open)
      if (open.length === 1) setBankAccountId(open[0].id)
    }).catch(() => setError("Could not load the bank accounts"))
  }, [])

  const submit = async () => {
    if (!amount || Number(amount) <= 0) { setError("Enter a payment amount"); return }
    if (accounts.length > 0 && !bankAccountId) { setError("Choose the bank account that received the money"); return }
    setSaving(true); setError("")
    try {
      await payrollBureauApi.recordPayment(feeNote.id, {
        amount: Number(amount), paidDate, method: method || undefined, reference: reference || undefined,
        bankAccountId: bankAccountId || undefined, idempotencyKey: key,
      })
      onRecorded()
    } catch (e: any) {
      setError(e.response?.data?.message ?? "Failed to record payment")
    } finally { setSaving(false) }
  }

  return (
    <Modal title={`Record Payment — ${feeNote.invoiceNumber}`} onClose={onClose}>
      <p style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>Outstanding balance: {fmtR(feeNote.balance)}</p>
      <Field label="Amount"><input type="number" value={amount} onChange={e => setAmount(e.target.value)} style={inputStyle} /></Field>
      <div style={{ display: "flex", gap: 10 }}>
        <Field label="Date paid"><input type="date" value={paidDate} onChange={e => setPaidDate(e.target.value)} style={inputStyle} /></Field>
        <Field label="Method">
          <select value={method} onChange={e => setMethod(e.target.value)} style={inputStyle}>
            <option value="EFT">EFT</option>
            <option value="CARD">Card</option>
            <option value="CASH">Cash</option>
            <option value="OTHER">Other</option>
          </select>
        </Field>
      </div>
      {accounts.length > 0 && (
        <Field label="Bank account that received it">
          <select aria-label="Bank account that received it" value={bankAccountId} onChange={e => setBankAccountId(e.target.value)} style={inputStyle}>
            <option value="">Choose…</option>
            {accounts.map(b => <option key={b.id} value={b.id}>{b.bankName}, {b.accountName}</option>)}
          </select>
        </Field>
      )}
      <Field label="Reference (optional)"><input value={reference} onChange={e => setReference(e.target.value)} style={inputStyle} /></Field>
      {error && <ErrorBox text={error} />}
      <ModalActions onClose={onClose} onSubmit={submit} saving={saving} submitLabel="Record Payment" />
    </Modal>
  )
}

// ── Portal Access ────────────────────────────────────────────────────────────

function PortalAccessTab({ client }: { client: PayClient }) {
  const [grants, setGrants] = useState<PortalAccessGrant[]>([])
  const [loading, setLoading] = useState(true)
  const [email, setEmail] = useState("")
  const [inviting, setInviting] = useState(false)
  const [revokingId, setRevokingId] = useState<string | null>(null)

  const refetch = () => {
    setLoading(true)
    payrollBureauApi.getPortalAccessGrants(client.id).then(setGrants).finally(() => setLoading(false))
  }
  useEffect(refetch, [client.id])

  const handleInvite = async () => {
    if (!email) return
    setInviting(true)
    try {
      await payrollBureauApi.invitePortalUser(client.id, email)
      setEmail("")
      refetch()
    } catch (e: any) {
      alert(e.response?.data?.message ?? "Failed to send invite")
    } finally { setInviting(false) }
  }

  const handleRevoke = async (grantId: string) => {
    if (!confirm("Revoke this client's portal access?")) return
    setRevokingId(grantId)
    try { await payrollBureauApi.revokePortalAccess(client.id, grantId); refetch() }
    finally { setRevokingId(null) }
  }

  return (
    <div>
      <div style={{ display: "flex", gap: 8, marginBottom: 16 }}>
        <input placeholder="client@example.com" value={email} onChange={e => setEmail(e.target.value)}
          style={{ ...inputStyle, flex: 1 }} />
        <button onClick={handleInvite} disabled={inviting} style={btnPrimary}>
          {inviting ? "Sending…" : "Invite to Portal"}
        </button>
      </div>
      {loading ? <Empty text="Loading…" /> : grants.length === 0 ? <Empty text="No portal invites sent yet." /> : (
        <Table headers={["Email", "Status", "Invited", ""]}>
          {grants.map(g => (
            <tr key={g.id} style={rowStyle}>
              <td style={cellStyle}>{g.inviteEmail}</td>
              <td style={cellStyle}><StatusBadge status={g.status} /></td>
              <td style={cellStyle}>{fmtD(g.invitedAt)}</td>
              <td style={cellStyle}>
                {g.status !== "REVOKED" && (
                  <button onClick={() => handleRevoke(g.id)} disabled={revokingId === g.id}
                    style={{ ...btnSecondary, color: "var(--hf-danger-text)", borderColor: "var(--hf-danger)" }}>
                    {revokingId === g.id ? "…" : "Revoke"}
                  </button>
                )}
              </td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}

