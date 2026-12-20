// The contractor's job page, opened from the emailed link (PR-30). No sign-in.
import { useState } from "react"
import { useParams } from "react-router-dom"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { contractorPortalApi } from "../../api/propertyContractorPortal.api"
import { errorMessage } from "../../store/toast.store"
import { money, day } from "../property/format"

const box: React.CSSProperties = { display: "block", width: "100%", padding: 8, margin: "4px 0 12px", boxSizing: "border-box" }

export default function ContractorJobPage() {
  const { token = "" } = useParams()
  const qc = useQueryClient()
  const q = useQuery({ queryKey: ["contractor-job", token], queryFn: () => contractorPortalApi.open(token), retry: false })
  const [amt, setAmt] = useState(""), [vat, setVat] = useState(""), [note, setNote] = useState(""), [inv, setInv] = useState(""), [reason, setReason] = useState("")
  const [err, setErr] = useState<string | null>(null), [msg, setMsg] = useState<string | null>(null)
  const ok = (m: string) => () => { setErr(null); setMsg(m); qc.invalidateQueries({ queryKey: ["contractor-job", token] }) }
  const bad = (e: unknown) => { setMsg(null); setErr(errorMessage(e, "That did not work. Please try again.")) }
  const num = (s: string) => Number(s.replace(/\s/g, "").replace(",", "."))
  const quote = useMutation({ mutationFn: () => contractorPortalApi.quote(token, { amountExcl: num(amt), vat: num(vat || "0"), note }), onSuccess: ok("Your quote was sent. We will contact you."), onError: bad })
  const decline = useMutation({ mutationFn: () => contractorPortalApi.decline(token, reason), onSuccess: ok("You have declined this job. Thank you."), onError: bad })
  const claim = useMutation({ mutationFn: () => contractorPortalApi.claim(token, { amountExcl: num(amt), vat: num(vat || "0"), invoiceRef: inv, note }), onSuccess: ok("Your claim was sent. We will confirm it and pay according to your agreement."), onError: bad })
  if (q.isLoading) return <p style={{ padding: 24 }}>Loading…</p>
  if (q.isError || !q.data) return <p style={{ padding: 24 }}>{errorMessage(q.error, "This link is not valid or has expired.")}</p>
  const v = q.data
  const amountOk = Number.isFinite(num(amt)) && num(amt) > 0 && Number.isFinite(num(vat || "0"))
  return (
    <div style={{ maxWidth: 520, margin: "32px auto", padding: 16 }}>
      <h2>{v.title}{v.urgent ? " (urgent)" : ""}</h2>
      <p>{v.property} / {v.unit}<br />For {v.contractor}</p>
      {v.description && <p>{v.description}</p>}
      {v.note && <p><em>Note from the manager: {v.note}</em></p>}
      {v.quoteExcl != null && <p>Your quote: {money(v.quoteExcl + (v.quoteVat ?? 0))} with VAT.</p>}
      {v.claimedAt && <p>You claimed completion on {day(v.claimedAt)}: {money((v.claimExcl ?? 0) + (v.claimVat ?? 0))}, invoice {v.claimInvoiceRef}. We are checking it.</p>}
      {msg && <p role="status" style={{ color: "green" }}>{msg}</p>}
      {err && <p role="alert" style={{ color: "crimson" }}>{err}</p>}
      {(v.canQuote || v.canClaim) && (
        <div>
          <h3>{v.canClaim ? "Claim completion" : "Send your quote"}</h3>
          <label>Amount before VAT<input aria-label="Amount before VAT" inputMode="decimal" style={box} value={amt} onChange={e => setAmt(e.target.value)} /></label>
          <label>VAT<input aria-label="VAT" inputMode="decimal" style={box} value={vat} onChange={e => setVat(e.target.value)} /></label>
          {v.canClaim && <label>Your invoice number<input aria-label="Invoice number" style={box} value={inv} onChange={e => setInv(e.target.value)} /></label>}
          <label>Note<input aria-label="Note" style={box} value={note} onChange={e => setNote(e.target.value)} /></label>
          {v.canClaim
            ? <button disabled={!amountOk || inv.trim() === "" || claim.isPending} onClick={() => claim.mutate()}>Send claim</button>
            : <button disabled={!amountOk || quote.isPending} onClick={() => quote.mutate()}>Send quote</button>}
        </div>)}
      {v.canDecline && (
        <div style={{ marginTop: 24 }}>
          <label>Cannot do this job? Tell us why<input aria-label="Reason" style={box} value={reason} onChange={e => setReason(e.target.value)} /></label>
          <button disabled={decline.isPending} onClick={() => decline.mutate()}>Decline the job</button>
        </div>)}
    </div>
  )
}
