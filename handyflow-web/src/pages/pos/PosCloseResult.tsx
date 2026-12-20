// What the count came to, shown AFTER the shift is closed (POS-3a, audit F2: the count is blind).

export interface CloseResult { sessionNumber?: string; closingFloat?: number | null; expectedCash?: number | null; cashVariance?: number | null }

const money = (n: number | null | undefined) => "R" + Number(n ?? 0).toFixed(2)

export default function PosCloseResult({ result, onClose }: { result: CloseResult; onClose: () => void }) {
  const v = Number(result.cashVariance ?? 0)
  return (
    <div role="dialog" aria-label="Shift closed" style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
      <div style={{ background: "var(--hf-surface, #fff)", padding: 18, borderRadius: 10, width: 340 }}>
        <div style={{ fontWeight: 700, marginBottom: 8 }}>Shift {result.sessionNumber} closed</div>
        <div style={{ display: "flex", justifyContent: "space-between" }}><span>You counted</span><span>{money(result.closingFloat)}</span></div>
        <div style={{ display: "flex", justifyContent: "space-between" }}><span>Expected</span><span>{money(result.expectedCash)}</span></div>
        <div style={{ marginTop: 8, fontWeight: 700, color: v === 0 ? "inherit" : v > 0 ? "#2e7d32" : "#b00020" }}>
          {v === 0 ? "Exact" : v > 0 ? `Over by ${money(v)}` : `Short by ${money(-v)}`}
        </div>
        <div style={{ textAlign: "right", marginTop: 12 }}><button type="button" onClick={onClose}>OK</button></div>
      </div>
    </div>
  )
}
