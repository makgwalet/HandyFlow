// src/pages/cs-portal/CsPortalTenders.tsx
// The tenders the practice is preparing for the client. The authorised representative approves or rejects each one before it is submitted on their behalf.
// Everyone else at the client can see where each stands. The practice cannot approve for the client.
import { useCallback, useEffect, useState } from "react"
import { csPortalApi, type CsPortalTender } from "../../api/csPortal.api"
import { color, space } from "../accountant-portal/portal-theme"
import { Chip, Title, btn, day, empty, errText, money, panel, sub, td } from "../fm-portal/portalKit"
import { rejectProblem, tenderApproval } from "./csPortalRules"

export function CsPortalTenders({ clientId }: { clientId: string }) {
  const [tenders, setTenders] = useState<CsPortalTender[] | null>(null)
  const [open, setOpen] = useState<{ id: string; action: "approve" | "reject" } | null>(null)
  const [note, setNote] = useState("")
  const [error, setError] = useState("")
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    csPortalApi.tenders(clientId).then(setTenders).catch(e => { setTenders([]); setError(errText(e, "Could not load your tenders")) })
  }, [clientId])
  useEffect(() => { load() }, [load])

  async function submit(t: CsPortalTender) {
    if (!open) return
    setError("")
    if (open.action === "reject") { const p = rejectProblem(note); if (p) { setError(p); return } }
    setBusy(true)
    try { await csPortalApi.decideTender(t.id, open.action, note); setOpen(null); setNote(""); load() } catch (e) { setError(errText(e, "Could not save your decision")) } finally { setBusy(false) }
  }

  return (
    <>
      <Title text="Tenders" note="Tenders your practice is preparing for you. Your authorised representative approves each one before it is submitted on your behalf." />
      {error && <div role="alert" style={{ marginBottom: space(3), padding: space(3), background: color.redBg, color: color.redText, borderRadius: 8, fontSize: 13 }}>{error}</div>}
      {tenders === null && <div style={empty}>Loading…</div>}
      {tenders?.length === 0 && !error && <div style={panel}><div style={empty}>No tenders are being prepared for you right now.</div></div>}
      {tenders?.map(t => {
        const [label, tone] = tenderApproval(t.approvalState)
        return (
          <div key={t.id} style={{ ...panel, marginBottom: space(4) }}>
            <div style={{ ...td, display: "flex", gap: space(3), alignItems: "center", flexWrap: "wrap" }}>
              <strong>{t.tenderNumber}</strong><span>{t.name}</span><Chip tone={tone}>{label}</Chip>
              <span style={{ ...sub, marginLeft: "auto" }}>{t.closingDate ? `Closes ${day(t.closingDate)}` : ""}</span>
            </div>
            <div style={td}>
              {t.tenderAuthority && <div>For {t.tenderAuthority}</div>}
              <div style={sub}>Price including VAT: {t.priceInclVat != null ? money(t.priceInclVat) : "not priced yet"} · {t.requirementsTotal - t.requirementsOpen} of {t.requirementsTotal} requirements settled · {t.personnelCount} key {t.personnelCount === 1 ? "person" : "people"}</div>
              {t.approvalState === "APPROVED" && t.decidedByName && <div style={sub}>Approved by {t.decidedByName}{t.decidedAt ? ` on ${day(t.decidedAt)}` : ""}</div>}
              {t.note && <div style={sub}>Note: {t.note}</div>}
              {!t.canDecide && t.approvalState !== "APPROVED" && t.cannotDecideBecause && <div style={sub}>{t.cannotDecideBecause}</div>}
            </div>
            {t.canDecide && (
              <div style={td}>
                {open?.id === t.id ? (
                  <div>
                    <label style={{ fontSize: 12 }}>{open.action === "reject" ? "What should the practice change? (required)" : "Note (optional)"}<br />
                      <textarea aria-label={open.action === "reject" ? "Rejection reason" : "Approval note"} value={note} onChange={e => setNote(e.target.value)} rows={2}
                        style={{ width: "100%", padding: "8px 10px", border: `1px solid ${color.border}`, borderRadius: 8, fontFamily: "inherit", boxSizing: "border-box" }} /></label>
                    <div style={{ display: "flex", gap: space(2), marginTop: space(2) }}>
                      <button style={btn(open.action === "approve")} disabled={busy} onClick={() => submit(t)}>{open.action === "reject" ? "Confirm rejection" : "Confirm approval"}</button>
                      <button style={btn()} onClick={() => { setOpen(null); setError("") }}>Cancel</button>
                    </div>
                  </div>
                ) : (
                  <div style={{ display: "flex", gap: space(2) }}>
                    {t.approvalState !== "APPROVED" && <button style={btn(true)} onClick={() => { setOpen({ id: t.id, action: "approve" }); setNote(""); setError("") }}>Approve</button>}
                    <button style={btn()} onClick={() => { setOpen({ id: t.id, action: "reject" }); setNote(""); setError("") }}>Reject</button>
                  </div>
                )}
              </div>
            )}
          </div>
        )
      })}
    </>
  )
}
