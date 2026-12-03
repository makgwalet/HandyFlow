// src/pages/accountant/ui.tsx
// Shared look for the Accountant screens: one card, one field, one set of buttons, one table style, and the small pieces
// every screen needs (a labelled field, a notice that screen readers announce, loading and empty states).
// Hover, focus rings, disabled states and narrow-screen rules live in styles/accountant.css under ".hf-acc".
import type { CSSProperties, ReactNode } from "react"

export const card: CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
export const inp: CSSProperties = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)", width: "100%", boxSizing: "border-box" }
/** For compact toolbars where the field sits next to buttons and should not stretch. */
export const inpAuto: CSSProperties = { ...inp, width: "auto" }
export const lbl: CSSProperties = { display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 3 }
const base: CSSProperties = { padding: "6px 12px", borderRadius: 8, cursor: "pointer", fontSize: 12, fontWeight: 600, border: "1px solid var(--hf-border)" }
/** Quiet by default. */
export const btn: CSSProperties = { ...base, background: "var(--hf-surface)", color: "var(--hf-text)" }
/** The one main action on a screen or block. */
export const btnPrimary: CSSProperties = { ...base, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", borderColor: "var(--hf-primary)" }
/** Reject, remove, close: anything that is hard to take back. */
export const btnDanger: CSSProperties = { ...base, background: "var(--hf-surface)", color: "var(--hf-danger-text)", borderColor: "var(--hf-danger-text)" }
export const th: CSSProperties = { textAlign: "left", fontSize: 11, fontWeight: 700, padding: "8px 10px", borderBottom: "1px solid var(--hf-border)", color: "var(--hf-text-muted)", whiteSpace: "nowrap" }
export const td: CSSProperties = { fontSize: 13, padding: "8px 10px", borderBottom: "1px solid var(--hf-border)", verticalAlign: "top" }
/** Numbers line up on the right. */
export const thNum: CSSProperties = { ...th, textAlign: "right" }
export const tdNum: CSSProperties = { ...td, textAlign: "right", fontVariantNumeric: "tabular-nums" }
export const muted: CSSProperties = { fontSize: 12, color: "var(--hf-text-muted)" }

/** A label that is really tied to its control, because the control sits inside it. */
export function Field({ label, hint, children, span }: { label: string; hint?: string; children: ReactNode; span?: boolean }) {
  return (
    <label className={span ? "hf-acc-span" : undefined} style={{ display: "block", minWidth: 0 }}>
      <span style={lbl}>{label}</span>
      {children}
      {hint && <span style={{ ...muted, display: "block", marginTop: 3 }}>{hint}</span>}
    </label>
  )
}

const NOTICE: Record<string, { color: string; bg: string }> = {
  bad: { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
  warn: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
  info: { color: "var(--hf-text-secondary)", bg: "var(--hf-surface-sunken)" },
}

/** A message that screen readers announce when it appears. Errors interrupt; the rest are polite. */
export function Notice({ tone = "info", children }: { tone?: "bad" | "warn" | "info"; children: ReactNode }) {
  const t = NOTICE[tone]
  return <div role={tone === "bad" ? "alert" : "status"} style={{ background: t.bg, color: t.color, borderRadius: 8, padding: "8px 12px", fontSize: 12.5, margin: "8px 0" }}>{children}</div>
}

/** Wide tables scroll sideways inside their card instead of breaking the page. */
export function TableWrap({ children }: { children: ReactNode }) {
  return <div style={{ overflowX: "auto" }}>{children}</div>
}

export function Loading({ what }: { what: string }) {
  return <div style={card} role="status" aria-live="polite"><span style={muted}>Loading {what}…</span></div>
}

export function Actions({ children }: { children: ReactNode }) {
  return <div className="hf-acc-actions">{children}</div>
}
