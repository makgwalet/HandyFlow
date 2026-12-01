// src/pages/compliancetender/PreferencePointsCard.tsx
//
// A calculator for the 80/20 and 90/10 preference point systems. It stores nothing; the answer is the server's. The tender's estimated value is filled in
// to start with. The tender document always wins: check which system and which goals it applies.
import { useState } from "react"
import { Calculator } from "lucide-react"
import { useCalculatePreference, type PreferencePoints } from "./preference.api"
import { BBBEE_LEVELS, fmtPoints, preferenceBody, preferenceProblem, type PreferenceDraft } from "./preference.logic"

const apiMessage = (e: unknown): string => {
  const r = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
  return r ?? (e instanceof Error ? e.message : "Something went wrong.")
}
const input: React.CSSProperties = { padding: "7px 9px", borderRadius: 8, border: "1px solid var(--hf-border)", fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", fontFamily: "inherit" }
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer", color: "var(--hf-text)" }

export default function PreferencePointsCard({ estimatedValue }: { estimatedValue: number | null }) {
  const calc = useCalculatePreference()
  const [draft, setDraft] = useState<PreferenceDraft>({
    estimatedValue: estimatedValue != null ? String(estimatedValue) : "", ourPrice: "", lowestPrice: "", basis: "bbbee", level: "1", goalPoints: "",
  })
  const [result, setResult] = useState<PreferencePoints | null>(null)
  const [error, setError] = useState("")
  const problem = preferenceProblem(draft)
  const set = (patch: Partial<PreferenceDraft>) => { setDraft({ ...draft, ...patch }); setResult(null) }

  async function run() {
    setError("")
    try { setResult(await calc.mutateAsync(preferenceBody(draft))) } catch (e) { setError(apiMessage(e)) }
  }

  return (
    <section aria-label="Preference points" style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 20, marginBottom: 16 }}>
      <h3 style={{ fontSize: 14, fontWeight: 800, color: "var(--hf-text)", margin: "0 0 4px", display: "flex", alignItems: "center", gap: 8 }}><Calculator size={15} aria-hidden="true" /> Preference points</h3>
      <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)", margin: "0 0 12px" }}>
        See what a bid scores under 80/20 (up to R50 million) or 90/10 (above). Nothing is saved. The tender document decides which system and goals apply.
      </p>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "flex-end" }}>
        <label style={{ fontSize: 12 }}>Tender value (incl. VAT)<br />
          <input aria-label="Tender value" inputMode="decimal" value={draft.estimatedValue} onChange={e => set({ estimatedValue: e.target.value })} style={input} /></label>
        <label style={{ fontSize: 12 }}>Our price (incl. VAT)<br />
          <input aria-label="Our price" inputMode="decimal" value={draft.ourPrice} onChange={e => set({ ourPrice: e.target.value })} style={input} /></label>
        <label style={{ fontSize: 12 }}>Lowest price (if known)<br />
          <input aria-label="Lowest price" inputMode="decimal" value={draft.lowestPrice} onChange={e => set({ lowestPrice: e.target.value })} style={input} /></label>
        <label style={{ fontSize: 12 }}>Preference points by<br />
          <select aria-label="Preference basis" value={draft.basis} onChange={e => set({ basis: e.target.value as PreferenceDraft["basis"] })} style={input}>
            <option value="bbbee">B-BBEE level</option><option value="goals">Specific goals</option>
          </select></label>
        {draft.basis === "bbbee" ? (
          <label style={{ fontSize: 12 }}>Level<br />
            <select aria-label="B-BBEE level" value={draft.level} onChange={e => set({ level: e.target.value })} style={input}>
              {BBBEE_LEVELS.map(l => <option key={l.value} value={l.value}>{l.label}</option>)}
            </select></label>
        ) : (
          <label style={{ fontSize: 12 }}>Points from the tender document<br />
            <input aria-label="Specific goal points" inputMode="decimal" value={draft.goalPoints} onChange={e => set({ goalPoints: e.target.value })} style={{ ...input, width: 90 }} /></label>
        )}
        <button type="button" disabled={!!problem || calc.isPending} title={problem ?? undefined} onClick={run} style={{ ...btn, opacity: problem ? 0.55 : 1 }}>Calculate</button>
      </div>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", margin: "10px 0 0" }}>{error}</p>}
      {result && !result.applies && <p role="status" style={{ fontSize: 13, color: "var(--hf-text-secondary)", margin: "10px 0 0" }}>{result.note}</p>}
      {result?.applies && (
        <div role="status" style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginTop: 12 }}>
          <div><strong style={{ color: "var(--hf-text)" }}>{result.system}</strong> system</div>
          <div>Price: {fmtPoints(result.pricePoints)} of {result.maxPricePoints}</div>
          <div>Preference: {fmtPoints(result.preferencePoints)} of {result.maxPreferencePoints}</div>
          <div style={{ color: "var(--hf-text)", fontWeight: 800, marginTop: 4 }}>Total: {fmtPoints(result.totalPoints)} of 100</div>
          {result.note && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 4 }}>{result.note}</div>}
        </div>
      )}
    </section>
  )
}
