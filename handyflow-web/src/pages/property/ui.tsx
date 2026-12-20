// Small shared pieces for the Property screens (PR-6). Plain inline styles with the app's CSS variables, like the existing tabs.
import type { CSSProperties, ReactNode } from "react"
import { X } from "lucide-react"

export const inp: CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", background: "var(--hf-surface)" }
export const lbl: CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
export const th: CSSProperties = { textAlign: "left", padding: "8px 10px", fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em", borderBottom: "1px solid var(--hf-border)", whiteSpace: "nowrap" }
export const td: CSSProperties = { padding: "9px 10px", fontSize: 13, borderBottom: "1px solid var(--hf-border)", verticalAlign: "top" }
export const num: CSSProperties = { textAlign: "right", fontVariantNumeric: "tabular-nums", whiteSpace: "nowrap" }

export function Btn({ children, onClick, kind = "primary", disabled, title, type = "button" }: {
  children: ReactNode; onClick?: () => void; kind?: "primary" | "ghost" | "danger"; disabled?: boolean; title?: string; type?: "button" | "submit"
}) {
  const base: CSSProperties = { padding: "8px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: disabled ? "not-allowed" : "pointer", opacity: disabled ? 0.55 : 1, minHeight: 36 }
  const style: CSSProperties = kind === "primary" ? { ...base, background: "var(--hf-primary)", color: "#fff", border: "1px solid var(--hf-primary)" }
    : kind === "danger" ? { ...base, background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)" }
    : { ...base, background: "var(--hf-surface)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }
  return <button type={type} title={title} disabled={disabled} onClick={onClick} style={style}>{children}</button>
}

export function Tile({ label, value, tone, sub }: { label: string; value: string; tone?: "bad" | "ok" | "warn"; sub?: string }) {
  const color = tone === "bad" ? "var(--hf-danger-text)" : tone === "ok" ? "var(--hf-success-text-strong)" : tone === "warn" ? "var(--hf-warning-text)" : "var(--hf-text)"
  return (
    <div style={{ flex: "1 1 150px", padding: "12px 14px", border: "1px solid var(--hf-border)", borderRadius: 10, background: "var(--hf-surface)" }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{label}</div>
      <div style={{ fontSize: 20, fontWeight: 800, color, marginTop: 4 }}>{value}</div>
      {sub && <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 2 }}>{sub}</div>}
    </div>
  )
}

export function Pill({ children, tone }: { children: ReactNode; tone?: "bad" | "ok" | "warn" | "info" }) {
  const map = { bad: ["--hf-danger-soft", "--hf-danger-text"], ok: ["--hf-success-soft-strong", "--hf-success-text-strong"], warn: ["--hf-warning-soft", "--hf-warning-text"], info: ["--hf-info-soft", "--hf-info-text"] } as const
  const [bg, fg] = tone ? map[tone] : ["--hf-surface-sunken", "--hf-text-muted"]
  return <span style={{ display: "inline-block", padding: "2px 8px", borderRadius: 99, fontSize: 11, fontWeight: 700, background: `var(${bg})`, color: `var(${fg})` }}>{children}</span>
}

export function Banner({ tone, children }: { tone: "bad" | "warn" | "info" | "ok"; children: ReactNode }) {
  const map = { bad: ["--hf-danger-soft", "--hf-danger-border", "--hf-danger-text"], warn: ["--hf-warning-soft", "--hf-warning-border", "--hf-warning-text"], info: ["--hf-info-soft", "--hf-info-border", "--hf-info-text"], ok: ["--hf-success-soft-strong", "--hf-success-border", "--hf-success-text-strong"] } as const
  const [bg, bd, fg] = map[tone]
  return <div role={tone === "bad" ? "alert" : "status"} style={{ padding: "10px 14px", borderRadius: 9, background: `var(${bg})`, border: `1px solid var(${bd})`, color: `var(${fg})`, fontSize: 13, marginBottom: 12 }}>{children}</div>
}

export function Empty({ children }: { children: ReactNode }) {
  return <div style={{ padding: "28px 12px", textAlign: "center", color: "var(--hf-text-faint)", fontSize: 14 }}>{children}</div>
}

export function Field({ label, children, hint }: { label: string; children: ReactNode; hint?: string }) {
  return <label style={{ display: "block", marginBottom: 12 }}><span style={lbl}>{label}</span>{children}{hint && <span style={{ display: "block", fontSize: 12, color: "var(--hf-text-muted)", marginTop: 3 }}>{hint}</span>}</label>
}

export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div role="dialog" aria-modal="true" aria-label={title} style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.45)", zIndex: 1000, display: "flex", alignItems: "center", justifyContent: "center", padding: 12 }}
      onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 14, width: "100%", maxWidth: 520, maxHeight: "92vh", overflow: "auto", padding: 20 }}>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 14 }}>
          <h3 style={{ margin: 0, fontSize: 17 }}>{title}</h3>
          <button aria-label="Close" onClick={onClose} style={{ border: "none", background: "none", cursor: "pointer", padding: 6 }}><X size={18} /></button>
        </div>
        {children}
      </div>
    </div>
  )
}

/** A table that scrolls sideways on a phone instead of squashing. */
export function Table({ children }: { children: ReactNode }) {
  return <div style={{ overflowX: "auto" }}><table style={{ width: "100%", borderCollapse: "collapse" }}>{children}</table></div>
}
