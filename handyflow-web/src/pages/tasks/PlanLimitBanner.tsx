// src/pages/tasks/PlanLimitBanner.tsx
//
// Shows how close the company is to its Tasks plan limit. Silent unless a limit is set, switched on, and close or reached.
import { usePlanLimit } from './tasks.api'
import { planLimitMessage } from './tasks.employee.logic'

export function PlanLimitBanner() {
  const q = usePlanLimit()
  const m = planLimitMessage(q.data)
  if (!m) return null
  return (
    <div role="status" style={{ padding: '8px 12px', marginBottom: 12, borderRadius: 10, fontSize: 13, color: 'var(--hf-text)',
      border: `1px solid ${m.tone === 'warn' ? 'var(--hf-warning, #d97706)' : 'var(--hf-border)'}` }}>{m.text}</div>
  )
}
