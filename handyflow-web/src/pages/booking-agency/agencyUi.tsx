// Shared building blocks of the booking agency screens. Styles live in bookingAgency.css (everything under .ba).
import { useEffect, useRef, useState, type ReactNode } from "react"
import { AlertTriangle, Info, Loader2, X } from "lucide-react"

export const fmtD = (d: string | null | undefined) => (d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "-")
export const fmtDT = (d: string | null | undefined) => (d ? new Date(d).toLocaleString("en-ZA", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "-")

export function errorText(e: unknown, fallback: string): string {
  const msg = (e as { response?: { data?: { message?: string } } })?.response?.data?.message
  return msg ?? fallback
}

// ── Buttons ───────────────────────────────────────────────────────────────────

type ButtonProps = React.ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: "primary" | "secondary" | "ghost" | "danger"
  size?: "md" | "sm"
  icon?: boolean
  busy?: boolean
}

export function Button({ variant = "secondary", size = "md", icon, busy, className, children, disabled, type = "button", ...rest }: ButtonProps) {
  const cls = ["ba-btn", `ba-btn-${variant}`, size === "sm" ? "ba-btn-sm" : "", icon ? "ba-btn-icon" : "", className ?? ""].filter(Boolean).join(" ")
  return (
    <button type={type} className={cls} disabled={disabled || busy} {...rest}>
      {busy ? <Loader2 size={14} className="ba-spin" /> : null}
      {children}
    </button>
  )
}

// ── Status ────────────────────────────────────────────────────────────────────

const TONES: Record<string, [string, string]> = {
  ACTIVE: ["success", "Active"], CONFIRMED: ["info", "Confirmed"], COMPLETED: ["success", "Completed"], INACTIVE: ["neutral", "Inactive"],
  CANCELLED: ["neutral", "Cancelled"], NO_SHOW: ["danger", "No-show"], PENDING: ["warning", "Pending"], REVOKED: ["danger", "Revoked"],
  DRAFT: ["neutral", "Draft"], SENT: ["info", "Sent"], PARTIAL: ["warning", "Part paid"], PAID: ["success", "Paid"], OVERDUE: ["danger", "Overdue"], VOID: ["neutral", "Void"], CREDITED: ["neutral", "Credited"],
}

export function StatusBadge({ status }: { status: string }) {
  const [tone, label] = TONES[status] ?? ["neutral", status]
  return <span className={`ba-badge ba-tone-${tone}`}>{label}</span>
}

export function Badge({ tone = "neutral", children }: { tone?: "info" | "success" | "danger" | "warning" | "neutral"; children: ReactNode }) {
  return <span className={`ba-badge ba-tone-${tone}`}>{children}</span>
}

// ── Messages and states ──────────────────────────────────────────────────────

export function Alert({ tone = "danger", children }: { tone?: "danger" | "warning" | "info"; children: ReactNode }) {
  return (
    <div className={`ba-alert ba-alert-${tone}`} role={tone === "danger" ? "alert" : "status"}>
      {tone === "info" ? <Info size={16} style={{ flex: "none", marginTop: 1 }} /> : <AlertTriangle size={16} style={{ flex: "none", marginTop: 1 }} />}
      <div>{children}</div>
    </div>
  )
}

export function EmptyState({ icon, title, text, action }: { icon?: ReactNode; title: string; text?: string; action?: ReactNode }) {
  return (
    <div className="ba-empty">
      {icon}
      <div className="ba-empty-title">{title}</div>
      {text && <div style={{ maxWidth: 420 }}>{text}</div>}
      {action}
    </div>
  )
}

export function Skeleton({ rows = 4, height = 48 }: { rows?: number; height?: number }) {
  return (
    <div className="ba-stack" aria-busy="true" aria-label="Loading">
      {Array.from({ length: rows }, (_, i) => <div key={i} className="ba-skel" style={{ height }} />)}
    </div>
  )
}

export function Field({ label, hint, children, grow = true }: { label: string; hint?: string; children: ReactNode; grow?: boolean }) {
  return (
    <label className="ba-field" style={grow ? undefined : { flex: "none" }}>
      <span className="ba-label">{label}</span>
      {children}
      {hint && <span className="ba-hint">{hint}</span>}
    </label>
  )
}

export function Chip({ pressed, onClick, children, count }: { pressed: boolean; onClick: () => void; children: ReactNode; count?: number }) {
  return (
    <button type="button" className="ba-chip" aria-pressed={pressed} onClick={onClick}>
      {children}
      {count !== undefined && <span className="ba-chip-count">{count}</span>}
    </button>
  )
}

// ── Drawer and dialog ────────────────────────────────────────────────────────

interface SheetProps {
  title: string
  subtitle?: ReactNode
  onClose: () => void
  children: ReactNode
  footer?: ReactNode
  variant?: "drawer" | "dialog"
  wide?: boolean
}

/** A panel that slides in from the right (drawer) or sits in the middle (dialog). Esc and the backdrop close it; Tab stays inside; focus goes back where it was. */
export function Sheet({ title, subtitle, onClose, children, footer, variant = "drawer", wide }: SheetProps) {
  const ref = useRef<HTMLDivElement>(null)
  const titleId = useRef(`ba-sheet-${Math.random().toString(36).slice(2, 8)}`).current

  useEffect(() => {
    const before = document.activeElement as HTMLElement | null
    const node = ref.current
    const first = node?.querySelector<HTMLElement>("input:not([type=hidden]), select, textarea")
    ;(first ?? node)?.focus()
    const prevOverflow = document.body.style.overflow
    document.body.style.overflow = "hidden"
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") { e.stopPropagation(); onClose(); return }
      if (e.key !== "Tab" || !node) return
      const items = Array.from(node.querySelectorAll<HTMLElement>("button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), textarea:not(:disabled), [tabindex]:not([tabindex='-1'])"))
      if (items.length === 0) return
      const a = items[0]
      const z = items[items.length - 1]
      if (e.shiftKey && document.activeElement === a) { e.preventDefault(); z.focus() }
      else if (!e.shiftKey && document.activeElement === z) { e.preventDefault(); a.focus() }
    }
    document.addEventListener("keydown", onKey)
    return () => { document.removeEventListener("keydown", onKey); document.body.style.overflow = prevOverflow; before?.focus?.() }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const panelClass = variant === "drawer" ? `ba-drawer${wide ? " ba-drawer-wide" : ""}` : `ba-dialog${wide ? " ba-dialog-wide" : ""}`
  return (
    <div className={`ba ba-overlay${variant === "dialog" ? " ba-overlay-center" : ""}`} onMouseDown={e => { if (e.target === e.currentTarget) onClose() }}>
      <div className={panelClass} role="dialog" aria-modal="true" aria-labelledby={titleId} ref={ref} tabIndex={-1}>
        <div className="ba-sheet-head">
          <div style={{ flex: 1, minWidth: 0 }}>
            <h2 className="ba-h2" id={titleId}>{title}</h2>
            {subtitle && <div className="ba-sub">{subtitle}</div>}
          </div>
          <Button variant="ghost" size="sm" icon onClick={onClose} aria-label="Close"><X size={16} /></Button>
        </div>
        <div className="ba-sheet-body">{children}</div>
        {footer && <div className="ba-sheet-foot">{footer}</div>}
      </div>
    </div>
  )
}

// ── Toast and popovers ───────────────────────────────────────────────────────

/** A short message at the bottom of the screen that goes away by itself. */
export function useToast(): [ReactNode, (message: string) => void] {
  const [message, setMessage] = useState("")
  const timer = useRef<number | undefined>(undefined)
  const show = (m: string) => {
    setMessage(m)
    window.clearTimeout(timer.current)
    timer.current = window.setTimeout(() => setMessage(""), 3500)
  }
  useEffect(() => () => window.clearTimeout(timer.current), [])
  return [message ? <div className="ba ba-toast" role="status">{message}</div> : null, show]
}

/** Calls close when the user clicks outside the element or presses Esc. */
export function useDismiss(open: boolean, close: () => void) {
  const ref = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!open) return
    const onDown = (e: MouseEvent) => { if (ref.current && !ref.current.contains(e.target as Node)) close() }
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") close() }
    document.addEventListener("mousedown", onDown)
    document.addEventListener("keydown", onKey)
    return () => { document.removeEventListener("mousedown", onDown); document.removeEventListener("keydown", onKey) }
  }, [open, close])
  return ref
}
