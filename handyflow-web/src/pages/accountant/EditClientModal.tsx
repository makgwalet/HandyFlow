import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { X } from "lucide-react"
import { apiClient } from "../../api/client"
import { VAT_CATEGORIES, MONTHS, formFromClient, editProblems, changedFields, tcsProblem, type ClientEditForm } from "./vatCategories"

const lbl: React.CSSProperties = { display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4 }
const inp: React.CSSProperties = { width: "100%", padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", boxSizing: "border-box" }

export default function EditClientModal({ client, onClose }: { client: any; onClose: () => void }) {
  const qc = useQueryClient()
  const orig = formFromClient(client)
  const [form, setForm] = useState<ClientEditForm>(orig)
  const [pin, setPin] = useState<string>(client.tcsPin ?? "")
  const [expiry, setExpiry] = useState<string>(client.tcsPinExpiry ?? "")
  const [error, setError] = useState("")
  const f = (k: keyof ClientEditForm, v: any) => setForm(p => ({ ...p, [k]: v }))

  const problems = editProblems(form)
  const changed = changedFields(orig, form)
  const pinChanged = pin !== (client.tcsPin ?? "") || expiry !== (client.tcsPinExpiry ?? "")
  const pinProblem = pinChanged ? tcsProblem(pin, expiry) : null
  const calendarChanges = "vatCategory" in changed || "yearEndMonth" in changed || "payeRegistered" in changed || "provisionalTaxpayer" in changed
  const nothing = Object.keys(changed).length === 0 && !pinChanged

  const save = useMutation({
    mutationFn: async () => {
      if (Object.keys(changed).length) await apiClient.put(`/api/v1/accountant/clients/${client.id}`, changed)
      if (pinChanged) await apiClient.put(`/api/v1/accountant/clients/${client.id}/tcs-pin`, { pin: pin.trim() || null, expiry: expiry || null })
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["acc-clients"] })
      qc.invalidateQueries({ queryKey: ["acc-deadlines"] })
      onClose()
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Could not save the changes"),
  })

  const field = (label: string, k: keyof ClientEditForm, type = "text", ph = "") => (
    <div>
      <label style={lbl} htmlFor={`ec-${k}`}>{label}</label>
      <input id={`ec-${k}`} type={type} value={String(form[k])} placeholder={ph} onChange={e => f(k, e.target.value)} style={inp} />
    </div>
  )

  return (
    <div role="dialog" aria-modal="true" aria-label="Edit client"
      onKeyDown={e => { if (e.key === "Escape") onClose() }}
      style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.45)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 60 }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 12, width: 720, maxWidth: "94vw", maxHeight: "90vh", overflow: "auto", padding: 22 }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
          <h3 style={{ margin: 0, fontSize: 16 }}>Edit {client.tradingName}</h3>
          <button aria-label="Close" onClick={onClose} style={{ background: "none", border: "none", cursor: "pointer" }}><X size={18} /></button>
        </div>

        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
          {field("Trading name *", "tradingName")}
          {field("Registered name", "registeredName")}
          {field("Registration number", "registrationNumber")}
          {field("Tax reference number", "taxReferenceNumber", "text", "10 digits")}
          {field("VAT number", "vatNumber", "text", "4123456789")}
          <div>
            <label style={lbl} htmlFor="ec-vatCategory">VAT category</label>
            <select id="ec-vatCategory" value={form.vatCategory} onChange={e => f("vatCategory", e.target.value)} style={inp}>
              <option value="">Not VAT registered</option>
              {VAT_CATEGORIES.map(c => <option key={c.value} value={c.value}>{c.label}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl} htmlFor="ec-ye">Financial year-end</label>
            <select id="ec-ye" value={form.yearEndMonth} onChange={e => f("yearEndMonth", Number(e.target.value))} style={inp}>
              {MONTHS.map((m, i) => <option key={m} value={i + 1}>{m}</option>)}
            </select>
          </div>
          <div>
            <label style={lbl} htmlFor="ec-risk">Risk rating</label>
            <select id="ec-risk" value={form.riskRating} onChange={e => f("riskRating", e.target.value)} style={inp}>
              <option value="LOW">Low</option><option value="MEDIUM">Medium</option><option value="HIGH">High</option>
            </select>
          </div>
          {field("Contact email", "contactEmail", "email")}
          {field("Contact phone", "contactPhone")}
          {field("Street", "addressStreet")}
          {field("Suburb", "addressSuburb")}
          {field("City", "addressCity")}
          {field("Province", "addressProvince")}
          {field("Postal code", "addressPostalCode")}
        </div>

        <div style={{ marginTop: 16, paddingTop: 12, borderTop: "1px solid var(--hf-border)" }}>
          <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 8 }}>Returns this client files</div>
          <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 6 }}>
            <input type="checkbox" checked={form.payeRegistered} onChange={e => f("payeRegistered", e.target.checked)} />
            Has employees (monthly EMP201, interim and annual EMP501)
          </label>
          <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
            <input type="checkbox" checked={form.provisionalTaxpayer} onChange={e => f("provisionalTaxpayer", e.target.checked)} />
            Provisional taxpayer (IRP6 first, second and optional third payment)
          </label>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>VAT follows the VAT category above. Company income tax (ITR14) follows the entity type.</div>
        </div>

        <div style={{ marginTop: 16, paddingTop: 12, borderTop: "1px solid var(--hf-border)" }}>
          <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 8 }}>SARS TCS PIN</div>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12 }}>
            <div>
              <label style={lbl} htmlFor="ec-pin">TCS PIN</label>
              <input id="ec-pin" value={pin} maxLength={20} onChange={e => setPin(e.target.value)} style={inp} />
            </div>
            <div>
              <label style={lbl} htmlFor="ec-pinexp">PIN expiry date</label>
              <input id="ec-pinexp" type="date" value={expiry} onChange={e => setExpiry(e.target.value)} style={inp} />
            </div>
          </div>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Reminders go out 30, 7 and 1 day before expiry. Clear both fields to remove the PIN.</div>
        </div>

        {calendarChanges && (
          <div role="note" style={{ marginTop: 12, padding: "8px 12px", background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)", borderRadius: 7, fontSize: 12 }}>
            Changing the VAT category or year-end rebuilds this year's SARS calendar. Open dates that no longer apply are removed; filed dates are kept.
          </div>
        )}
        {(problems.length > 0 || pinProblem) && (
          <ul role="alert" style={{ margin: "12px 0 0", paddingLeft: 18, color: "var(--hf-danger-text)", fontSize: 12 }}>
            {problems.map(p => <li key={p}>{p}</li>)}
            {pinProblem && <li>{pinProblem}</li>}
          </ul>
        )}
        {error && <div role="alert" style={{ marginTop: 10, color: "var(--hf-danger-text)", fontSize: 13 }}>{error}</div>}

        <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 16 }}>
          <button onClick={onClose} style={{ padding: "8px 14px", border: "1px solid var(--hf-border)", background: "var(--hf-surface)", borderRadius: 7, cursor: "pointer" }}>Cancel</button>
          <button onClick={() => { setError(""); save.mutate() }}
            disabled={nothing || problems.length > 0 || !!pinProblem || save.isPending}
            style={{ padding: "8px 16px", background: "var(--hf-accent)", color: "#fff", border: "none", borderRadius: 7, fontWeight: 600, cursor: "pointer", opacity: nothing || problems.length || pinProblem ? 0.5 : 1 }}>
            {save.isPending ? "Saving…" : "Save changes"}
          </button>
        </div>
      </div>
    </div>
  )
}
