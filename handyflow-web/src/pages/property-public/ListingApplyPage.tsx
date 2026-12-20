// The public page behind a listing's apply link (PR-28). No sign-in.
import { useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery, useMutation } from "@tanstack/react-query"
import { applicationsApi } from "../../api/propertyApplications.api"
import { errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"

const box: React.CSSProperties = { display: "block", width: "100%", padding: 8, margin: "4px 0 12px", boxSizing: "border-box" }

export default function ListingApplyPage() {
  const { token = "" } = useParams()
  const q = useQuery({ queryKey: ["public-listing", token], queryFn: () => applicationsApi.publicListing(token), retry: false })
  const [f, setF] = useState({ name: "", email: "", phone: "", idNumber: "", employer: "", income: "", consent: false })
  const [err, setErr] = useState<string | null>(null)
  const send = useMutation({
    mutationFn: () => applicationsApi.apply(token, { name: f.name, email: f.email, phone: f.phone, idNumber: f.idNumber, employer: f.employer, monthlyIncome: f.income ? Number(f.income) : null, consent: f.consent }),
    onError: e => setErr(errorMessage(e, "We could not send your application. Please try again.")),
  })
  const set = (k: string, v: string | boolean) => setF(p => ({ ...p, [k]: v }))
  if (q.isLoading) return <p style={{ padding: 24 }}>Loading…</p>
  if (q.isError || !q.data) return <p style={{ padding: 24 }}>This listing could not be found.</p>
  const l = q.data
  return (
    <div style={{ maxWidth: 520, margin: "32px auto", padding: 16 }}>
      <h2>{l.title}</h2>
      <p>{l.property} · {money(l.monthlyRent)} a month{l.availableFrom ? ` · available ${day(l.availableFrom)}` : ""}</p>
      {l.description && <p>{l.description}</p>}
      {!l.open ? <p><strong>This place is no longer taking applications.</strong></p> : send.isSuccess ? <p><strong>Thank you. We have your application and will contact you.</strong></p> : (
        <form onSubmit={e => { e.preventDefault(); setErr(null); send.mutate() }}>
          <label>Full name<input aria-label="Your name" style={box} value={f.name} onChange={e => set("name", e.target.value)} /></label>
          <label>Email<input aria-label="Your email" type="email" style={box} value={f.email} onChange={e => set("email", e.target.value)} /></label>
          <label>Phone<input aria-label="Your phone" style={box} value={f.phone} onChange={e => set("phone", e.target.value)} /></label>
          <label>ID number<input aria-label="Your ID number" style={box} value={f.idNumber} onChange={e => set("idNumber", e.target.value)} /></label>
          <label>Employer<input aria-label="Your employer" style={box} value={f.employer} onChange={e => set("employer", e.target.value)} /></label>
          <label>Monthly income (before tax)<input aria-label="Your income" inputMode="decimal" style={box} value={f.income} onChange={e => set("income", e.target.value)} /></label>
          <label style={{ display: "block", marginBottom: 12 }}><input type="checkbox" aria-label="I agree to a credit check" checked={f.consent} onChange={e => set("consent", e.target.checked)} />{" "}
            I agree that a credit and reference check may be done on me for this application, and that my details are kept for this purpose only.</label>
          {err && <p role="alert" style={{ color: "crimson" }}>{err}</p>}
          <button type="submit" disabled={send.isPending || f.name.trim().length < 2 || !f.email.includes("@")}>Send application</button>
        </form>)}
    </div>
  )
}
