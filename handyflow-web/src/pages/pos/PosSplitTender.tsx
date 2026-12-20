// Split payment on the web till (POS-3b): the sale is paid in two or more parts. The parts must add up to the total.

import { LEG_METHODS, legsRemaining, newLeg, splitProblem, type Leg } from "./posCart"

const money = (n: number) => "R" + n.toFixed(2)
const box: React.CSSProperties = { padding: "4px 6px", border: "1px solid var(--hf-border)", borderRadius: 4, fontSize: 12, background: "var(--hf-surface)" }

export default function PosSplitTender({ total, legs, onLegs }: { total: number; legs: Leg[]; onLegs: (l: Leg[]) => void }) {
  const set = (i: number, patch: Partial<Leg>) => onLegs(legs.map((l, n) => (n === i ? { ...l, ...patch } : l)))
  const left = legsRemaining(total, legs)
  const problem = splitProblem(total, legs)
  return (
    <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
      {legs.map((l, i) => (
        <div key={i} style={{ display: "grid", gridTemplateColumns: "84px 1fr auto", gap: 4, alignItems: "center" }}>
          <select aria-label={`Part ${i + 1} method`} value={l.method} onChange={(e) => set(i, { method: e.target.value })} style={box}>
            {LEG_METHODS.map((m) => <option key={m} value={m}>{m}</option>)}
          </select>
          <input aria-label={`Part ${i + 1} amount`} type="number" min="0" step="0.01" value={l.amount} placeholder="Amount"
            onChange={(e) => set(i, { amount: e.target.value })} style={box} />
          <button type="button" aria-label={`Remove part ${i + 1}`} disabled={legs.length <= 2} onClick={() => onLegs(legs.filter((_, n) => n !== i))}>×</button>
          {l.method === "CASH" && (
            <input aria-label={`Part ${i + 1} handed over`} type="number" min="0" step="0.01" value={l.tendered} placeholder="Handed over (optional)"
              onChange={(e) => set(i, { tendered: e.target.value })} style={{ ...box, gridColumn: "2 / 4" }} />
          )}
          {(l.method === "EFT" || l.method === "CARD") && (
            <input aria-label={`Part ${i + 1} reference`} value={l.ref} placeholder={l.method === "EFT" ? "EFT reference" : "Card authorisation (optional)"}
              onChange={(e) => set(i, { ref: e.target.value })} style={{ ...box, gridColumn: "2 / 4" }} />
          )}
        </div>
      ))}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 12 }}>
        <button type="button" disabled={legs.length >= 4} onClick={() => onLegs([...legs, newLeg("CARD", left > 0 ? left.toFixed(2) : "")])}>Add a part</button>
        <span style={{ fontWeight: 700, color: left === 0 ? "#2e7d32" : "#b00020" }}>
          {left === 0 ? "Fully paid" : left > 0 ? `${money(left)} to pay` : `${money(-left)} too much`}
        </span>
      </div>
      {problem && legs.some((l) => l.amount !== "") && <div style={{ fontSize: 11, opacity: 0.7 }}>{problem}</div>}
    </div>
  )
}
