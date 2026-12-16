// "Which till is this?" Shown when several tills are on and this browser has not chosen one (or the choice is stale).
import type { Till } from "./PosTillsPanel"

export default function PosTillPicker({ tills, onChoose, onCancel }: { tills: Till[]; onChoose: (id: string) => void; onCancel?: () => void }) {
  const active = tills.filter((t) => t.active)
  return (
    <div role="dialog" aria-label="Choose till" style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 60 }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 360, maxHeight: "80vh", overflowY: "auto" }}>
        <h3 style={{ margin: "0 0 6px" }}>Which till is this?</h3>
        <p style={{ fontSize: 12, opacity: 0.7, margin: "0 0 14px" }}>This browser will remember it. You can change it later.</p>
        {active.length === 0 && <p style={{ fontSize: 13 }}>No tills are set up. Ask an administrator to add one in POS Settings.</p>}
        {active.map((t) => (
          <button key={t.id} type="button" onClick={() => onChoose(t.id)}
            style={{ display: "block", width: "100%", textAlign: "left", padding: "10px 12px", marginBottom: 8, borderRadius: 8, border: "1px solid var(--hf-border, #ddd)", background: "transparent", cursor: "pointer" }}>
            <strong>{t.name}</strong> <span style={{ opacity: 0.6 }}>{t.code}</span>
          </button>
        ))}
        {onCancel && <button type="button" onClick={onCancel} style={{ marginTop: 4 }}>Cancel</button>}
      </div>
    </div>
  )
}
