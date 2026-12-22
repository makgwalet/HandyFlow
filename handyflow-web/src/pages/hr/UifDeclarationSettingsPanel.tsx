// "UIF declaration details": the company's UIF reference number and contact, used in the monthly UIF declaration file.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { canSetUifDeclaration, uifSettingsBody, uifSettingsProblem, type UifDeclarationSettings } from "./uifDeclaration.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function UifDeclarationSettingsPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetUifDeclaration(permissions)
  const q = useQuery<UifDeclarationSettings | undefined>({ queryKey: ["hr-uif-declaration-settings"], retry: false, queryFn: async () => unwrap<UifDeclarationSettings>(await apiClient.get("/api/v1/hr/uif-declaration/settings")) })
  const [ref, setRef] = useState(""), [paye, setPaye] = useState(""), [person, setPerson] = useState(""), [phone, setPhone] = useState(""), [email, setEmail] = useState(""), [why, setWhy] = useState("")
  const [error, setError] = useState(""), [saved, setSaved] = useState("")
  const s = q.data
  useEffect(() => { if (s) { setRef(s.uifReference ?? ""); setPaye(s.payeNumber ?? ""); setPerson(s.contactPerson ?? ""); setPhone(s.contactPhone ?? ""); setEmail(s.contactEmail ?? "") } }, [s])
  const save = useMutation({
    mutationFn: async () => apiClient.put("/api/v1/hr/uif-declaration/settings", uifSettingsBody(ref, paye, person, phone, email, why)),
    onSuccess: () => { setWhy(""); setError(""); setSaved("Saved."); qc.invalidateQueries({ queryKey: ["hr-uif-declaration-settings"] }) },
    onError: e => { setSaved(""); setError(errText(e, "The details could not be saved.")) },
  })
  if (q.isError || !s) return null // no right to see them: show nothing
  const problem = uifSettingsProblem(ref, paye, person, phone, email, why)
  const input = (id: string, label: string, value: string, set: (v: string) => void, width: number) => (
    <div><label htmlFor={id} style={{ display: "block", fontSize: 12, marginBottom: 3 }}>{label}</label>
      <input id={id} value={value} style={{ ...field, width }} onChange={e => { setSaved(""); set(e.target.value) }} /></div>)

  return (
    <section aria-label="UIF declaration details" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>UIF declaration details</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>
        {s.set ? "Used in the monthly UIF declaration file." : "Not set yet. The UIF declaration file cannot be made until the company's UIF reference number and a contact are entered."}
      </div>
      {mayEdit ? (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end" }}>
          {input("ud-ref", "UIF reference number", ref, setRef, 120)}
          {input("ud-paye", "PAYE number (optional)", paye, setPaye, 120)}
          {input("ud-person", "Contact person", person, setPerson, 150)}
          {input("ud-phone", "Contact telephone", phone, setPhone, 120)}
          {input("ud-email", "Contact e-mail (optional)", email, setEmail, 180)}
          {input("ud-why", "Reason", why, setWhy, 180)}
          <button type="button" aria-label="Save UIF declaration details" disabled={!!problem || save.isPending} onClick={() => save.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
        </div>
      ) : <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{s.set ? `UIF reference ${s.uifReference}. ` : ""}Only someone who configures payroll can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
