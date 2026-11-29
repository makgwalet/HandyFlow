// Search box, date range and pager shared by the journal and bank-line lists (audit finding 1.9).
import type { ReactNode } from "react"
import { ChevronLeft, ChevronRight, Search, X } from "lucide-react"
import { lastPage, pageSummary, rangeProblem } from "./listFilters.logic"

const field: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12,
  background: "var(--hf-surface)", color: "var(--hf-text)" }

interface FilterBarProps {
  q: string; from: string; to: string
  searchPlaceholder: string
  onChange: (patch: { q?: string; from?: string; to?: string }) => void
  onClear: () => void
  active: boolean
  children?: ReactNode
}

export function FilterBar({ q, from, to, searchPlaceholder, onChange, onClear, active, children }: FilterBarProps) {
  const problem = rangeProblem(from, to)
  return (
    <div style={{ marginBottom: 14 }}>
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <div style={{ position: "relative", flex: "1 1 220px", maxWidth: 340 }}>
          <Search size={13} aria-hidden="true" style={{ position: "absolute", left: 10, top: 10, color: "var(--hf-text-faint)" }} />
          <input aria-label="Search" value={q} onChange={e => onChange({ q: e.target.value })} placeholder={searchPlaceholder}
            style={{ ...field, width: "100%", boxSizing: "border-box", paddingLeft: 28 }} />
        </div>
        <label style={{ fontSize: 12, color: "var(--hf-text-secondary)", display: "flex", alignItems: "center", gap: 6 }}>From
          <input type="date" aria-label="From date" value={from} max={to || undefined} onChange={e => onChange({ from: e.target.value })} style={field} />
        </label>
        <label style={{ fontSize: 12, color: "var(--hf-text-secondary)", display: "flex", alignItems: "center", gap: 6 }}>To
          <input type="date" aria-label="To date" value={to} min={from || undefined} onChange={e => onChange({ to: e.target.value })} style={field} />
        </label>
        {children}
        {active && (
          <button onClick={onClear} style={{ display: "inline-flex", alignItems: "center", gap: 4, border: "none", background: "transparent",
            cursor: "pointer", fontSize: 12, fontWeight: 600, color: "var(--hf-primary-text)" }}>
            <X size={12} aria-hidden="true" />Clear filters
          </button>
        )}
      </div>
      {problem && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</div>}
    </div>
  )
}

interface PagerProps { page: number; size: number; total: number; onPage: (page: number) => void }

export function Pager({ page, size, total, onPage }: PagerProps) {
  const last = lastPage(size, total)
  const btn = (disabled: boolean): React.CSSProperties => ({ display: "inline-flex", alignItems: "center", padding: "5px 10px",
    border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text-secondary)",
    cursor: disabled ? "default" : "pointer", opacity: disabled ? 0.5 : 1, fontSize: 12 })
  return (
    <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 8, padding: "10px 4px", fontSize: 12, color: "var(--hf-text-muted)" }}>
      <span data-testid="page-summary">{pageSummary(page, size, total)}</span>
      <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}>
        <button aria-label="Previous page" disabled={page <= 0} onClick={() => onPage(page - 1)} style={btn(page <= 0)}><ChevronLeft size={13} aria-hidden="true" /></button>
        <span>Page {page + 1} of {last + 1}</span>
        <button aria-label="Next page" disabled={page >= last} onClick={() => onPage(page + 1)} style={btn(page >= last)}><ChevronRight size={13} aria-hidden="true" /></button>
      </span>
    </div>
  )
}
