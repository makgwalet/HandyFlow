import { useState, type ReactNode } from "react"
import { percent, useCompanyVat, type LowerVat } from "./companyVat"

const field = { padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-text)", background: "var(--hf-surface)" } as const

/**
 * @param day       the invoice date; today when left out
 * @param lines     what can be lowered, in the server's order. One name: the whole invoice
 * @param supplies  the server's names of what is sold, to say when a tax adviser still has to decide
 */
export function useInvoiceVat({ day, lines, supplies = [] }: { day?: string; lines: string[]; supplies?: string[] }): { on: boolean; rate: number; problem: string | null; body: { lowerVat?: LowerVat[] }; view: ReactNode } {
  const vat = useCompanyVat(day)
  const [picked, setPicked] = useState<Record<number, { type: string; reason: string }>>({})
  const charges = vat.on && vat.registered, waiting = charges && supplies.some(s => vat.open.includes(s))
  const lowered = charges && !waiting ? lines.map((_, i) => ({ line: i + 1, ...picked[i] })).filter(l => l.type === "ZERO_RATED" || l.type === "EXEMPT") as LowerVat[] : []
  const problem = lowered.some(l => (l.reason ?? "").trim().length < 5) ? "Say why the line is zero-rated or exempt (at least 5 characters)." : null
  const set = (i: number, k: "type" | "reason", v: string) => setPicked(p => ({ ...p, [i]: { type: p[i]?.type ?? "", reason: p[i]?.reason ?? "", [k]: v } }))
  const view = !vat.on ? null : (
    <div style={{ fontSize: 13, color: "var(--hf-text)", margin: "10px 0" }}>
      {!vat.registered ? <div>No VAT: the company is not registered for VAT.</div>
        : waiting ? <div>No change to VAT here yet: a tax adviser still has to say how it works for this kind of invoice.</div>
          : lines.map((name, i) => {
            const p = picked[i], low = p?.type === "ZERO_RATED" || p?.type === "EXEMPT", of = lines.length > 1 ? `VAT on ${name}` : "VAT"
            return (
              <div key={i} style={{ display: "flex", gap: 8, alignItems: "center", flexWrap: "wrap", marginBottom: 6 }}>
                <label>{of}{" "}
                  <select aria-label={of} value={p?.type ?? ""} onChange={e => set(i, "type", e.target.value)} style={field}>
                    <option value="">{percent(vat.ratePercent)} added</option><option value="ZERO_RATED">Zero-rated</option><option value="EXEMPT">Exempt</option>
                  </select></label>
                {low && <input aria-label={`Reason, ${of}`} placeholder="Reason" maxLength={300} value={p.reason} onChange={e => set(i, "reason", e.target.value)} style={{ ...field, flex: 1, minWidth: 160 }} />}
              </div>)
          })}
      {problem && <div role="status" style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{problem}</div>}
    </div>
  )
  return { on: vat.on, rate: charges ? vat.ratePercent : 0, problem, body: lowered.length > 0 && !problem ? { lowerVat: lowered.map(l => ({ line: l.line, type: l.type, reason: l.reason.trim() })) } : {}, view }
}
