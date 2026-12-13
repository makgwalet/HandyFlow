// src/pages/projects/capacity.ts
// Display helpers for the capacity heat map. The server works the percentages out; this only picks colours and text.
export type CapLevel = 'NONE' | 'LOW' | 'OK' | 'FULL' | 'OVER'

export const LEVEL_STYLE: Record<CapLevel, { bg: string; color: string; label: string }> = {
  NONE: { bg: 'var(--hf-surface-sunken)', color: 'var(--hf-text-faint)', label: 'Free' },
  LOW:  { bg: 'var(--hf-info-soft-strong)', color: 'var(--hf-info-text)', label: 'Up to 50%' },
  OK:   { bg: 'var(--hf-success-soft-strong)', color: 'var(--hf-success-text-strong)', label: '51 to 80%' },
  FULL: { bg: 'var(--hf-warning-soft-strong)', color: 'var(--hf-warning-text-deep)', label: '81 to 100%' },
  OVER: { bg: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', label: 'Over-booked' },
}

/** "14 Dec": the Monday a week column starts on. */
export function weekLabel(isoDate: string): string {
  const d = new Date(`${isoDate}T00:00:00`)
  return d.toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })
}

/** Text for a cell's tooltip: the total and each project's share. */
export function cellTitle(pct: number, shares: { projectLabel: string; pct: number }[]): string {
  if (pct <= 0) return 'Not booked'
  return `${pct}% booked: ` + shares.map(s => `${s.projectLabel} ${s.pct}%`).join(', ')
}
