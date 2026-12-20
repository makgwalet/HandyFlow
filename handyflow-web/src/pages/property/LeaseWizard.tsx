// New lease in four steps: unit, tenant, terms, check. Records the tenant's consent once the lease exists.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { detailApi } from "../../api/propertyDetail.api"
import { toast, errorMessage } from "../../store/toast.store"
import { money, parseAmount } from "./format"
import { checkLease, validSaId } from "./leaseRules"
import { Btn, Banner, Field, Modal, inp } from "./ui"

const STEPS = ["Unit", "Tenant", "Terms", "Check"]
const unwrapList = (r: any) => { const p = r.data?.data ?? r.data; const x = p?.content ?? p ?? []; return Array.isArray(x) ? x : [] }

export default function LeaseWizard({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const qc = useQueryClient()
  const [step, setStep] = useState(0)
  const [f, setF] = useState({ unitId: "", name: "", idNumber: "", email: "", phone: "", start: "", end: "", rent: "", deposit: "0", day: "1", esc: "0", notes: "", consent: true })
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) => setF({ ...f, [k]: e.target.value })
  const units = useQuery<any[]>({ queryKey: ["units-all"], queryFn: async () => unwrapList(await apiClient.get("/api/v1/property/units?size=200")) })
  const vacant = (units.data ?? []).filter(u => u.status === "VACANT")
  const unit = vacant.find(u => u.id === f.unitId)

  const rent = parseAmount(f.rent), dep = parseAmount(f.deposit), esc = parseAmount(f.esc), day = Number(f.day)
  const check = checkLease({ startDate: f.start, endDate: f.end, monthlyRent: rent, depositAmount: dep, paymentDay: Number.isFinite(day) ? day : null, escalationRate: esc, idNumber: f.idNumber.trim(), email: f.email.trim() })

  const create = useMutation({
    mutationFn: async () => {
      const r = await apiClient.post(`/api/v1/property/units/${f.unitId}/leases`, {
        lesseeName: f.name.trim(), lesseeIdNumber: f.idNumber.trim() || null, lesseeEmail: f.email.trim() || null, lesseePhone: f.phone.trim() || null,
        startDate: f.start, endDate: f.end || null, monthlyRent: rent, depositAmount: dep ?? 0, paymentDay: day || 1, escalationRate: esc ?? 0, notes: f.notes.trim() || null })
      const id = ((r.data as any)?.data ?? r.data)?.id as string | undefined
      let consentFailed = false
      if (id && f.consent) { try { await detailApi.setConsent(id, "PROCESSING", true, "LEASE_SIGNING") } catch { consentFailed = true } }
      return consentFailed
    },
    onSuccess: failed => {
      toast.success(failed ? "Lease created. The consent could not be recorded: add it on the lease page." : "Lease created.")
      qc.invalidateQueries({ queryKey: ["leases"] }); qc.invalidateQueries({ queryKey: ["units-all"] }); qc.invalidateQueries({ queryKey: ["properties"] }); onDone()
    },
    onError: e => toast.error(errorMessage(e, "Could not create the lease.")),
  })

  const canNext = step === 0 ? !!f.unitId : step === 1 ? f.name.trim().length > 1 && !check.errors.some(e => e.includes("email")) : step === 2 ? check.errors.filter(e => !e.includes("email")).length === 0 && !!f.start && !!f.rent : check.errors.length === 0
  return (
    <Modal title={`New lease · step ${step + 1} of 4 · ${STEPS[step]}`} onClose={onClose}>
      <div style={{ display: "flex", gap: 4, marginBottom: 14 }}>{STEPS.map((s, i) => <div key={s} style={{ flex: 1, height: 4, borderRadius: 4, background: i <= step ? "var(--hf-primary)" : "var(--hf-border)" }} />)}</div>
      {step === 0 && <>
        <Field label="Which unit?">
          <select style={inp} value={f.unitId} onChange={e => { const u = vacant.find(x => x.id === e.target.value); setF({ ...f, unitId: e.target.value, rent: u?.baseRent ? String(u.baseRent) : f.rent, deposit: u?.depositAmount ? String(u.depositAmount) : f.deposit }) }}>
            <option value="">Choose a vacant unit</option>{vacant.map(u => <option key={u.id} value={u.id}>Unit {u.unitNumber} · {money(u.baseRent)} a month</option>)}</select></Field>
        {!units.isLoading && vacant.length === 0 && <Banner tone="warn">There are no vacant units. Add a unit to a property first.</Banner>}
        {unit && <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The rent and deposit on the unit are filled in for the next steps. You can change them.</p>}
      </>}
      {step === 1 && <>
        <Field label="Full name"><input style={inp} autoFocus value={f.name} onChange={set("name")} /></Field>
        <Field label="SA ID or passport number" hint={f.idNumber && /^\d{13}$/.test(f.idNumber) ? (validSaId(f.idNumber) ? "ID number looks right." : "This ID number does not pass the check. Check for typing mistakes.") : undefined}><input style={inp} value={f.idNumber} onChange={set("idNumber")} /></Field>
        <Field label="Email"><input style={inp} type="email" value={f.email} onChange={set("email")} /></Field>
        <Field label="Phone"><input style={inp} value={f.phone} onChange={set("phone")} /></Field>
        <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 13 }}><input type="checkbox" checked={f.consent} onChange={e => setF({ ...f, consent: e.target.checked })} />
          <span>The tenant agrees we keep and use their details to run the lease (POPIA). This is recorded on the lease.</span></label>
      </>}
      {step === 2 && <>
        <div style={{ display: "flex", gap: 10 }}>
          <Field label="Start date"><input style={inp} type="date" value={f.start} onChange={set("start")} /></Field>
          <Field label="End date" hint="Leave empty for month to month"><input style={inp} type="date" min={f.start} value={f.end} onChange={set("end")} /></Field>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          <Field label="Rent a month (R)"><input style={inp} inputMode="decimal" value={f.rent} onChange={set("rent")} /></Field>
          <Field label="Deposit (R)"><input style={inp} inputMode="decimal" value={f.deposit} onChange={set("deposit")} /></Field>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          <Field label="Rent due on day"><input style={inp} inputMode="numeric" value={f.day} onChange={set("day")} /></Field>
          <Field label="Yearly increase (%)"><input style={inp} inputMode="decimal" value={f.esc} onChange={set("esc")} /></Field>
        </div>
        <Field label="Notes"><textarea style={inp} rows={2} value={f.notes} onChange={set("notes")} /></Field>
        {check.errors.filter(e => !e.includes("email")).map(e => <Banner key={e} tone="bad">{e}</Banner>)}
      </>}
      {step === 3 && <>
        <dl style={{ display: "grid", gridTemplateColumns: "auto 1fr", gap: "4px 14px", fontSize: 13, margin: "0 0 12px" }}>
          <dt>Unit</dt><dd style={{ margin: 0 }}>{unit ? `Unit ${unit.unitNumber}` : "—"}</dd>
          <dt>Tenant</dt><dd style={{ margin: 0 }}>{f.name}{f.email ? ` · ${f.email}` : ""}</dd>
          <dt>Term</dt><dd style={{ margin: 0 }}>{f.start} to {f.end || "month to month"}</dd>
          <dt>Rent</dt><dd style={{ margin: 0 }}>{money(rent)} a month, due on day {f.day}{esc ? `, up ${esc}% a year` : ""}</dd>
          <dt>Deposit</dt><dd style={{ margin: 0 }}>{money(dep ?? 0)}</dd>
          <dt>Consent</dt><dd style={{ margin: 0 }}>{f.consent ? "Recorded when the lease is created" : "Not recorded"}</dd>
        </dl>
        {check.errors.map(e => <Banner key={e} tone="bad">{e}</Banner>)}
        {check.warnings.map(w => <Banner key={w} tone="warn">{w}</Banner>)}
        <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>The deposit must be kept in an interest-bearing account (Rental Housing Act). The tenant account and rent charges start from the start date.</p>
      </>}
      <div style={{ display: "flex", justifyContent: "space-between", marginTop: 16 }}>
        <Btn kind="ghost" onClick={step === 0 ? onClose : () => setStep(step - 1)}>{step === 0 ? "Cancel" : "Back"}</Btn>
        {step < 3 ? <Btn disabled={!canNext} onClick={() => setStep(step + 1)}>Next</Btn> : <Btn disabled={!canNext || create.isPending} onClick={() => create.mutate()}>Create lease</Btn>}
      </div>
    </Modal>
  )
}
