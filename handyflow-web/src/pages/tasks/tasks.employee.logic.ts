// src/pages/tasks/tasks.employee.logic.ts
//
// Plain rules for the employee link and plan-limit screens (patch 0959 endpoints), kept apart so they can be tested without React.
import type { PlanLimit } from './tasks.api'

/** The text of the plan-limit banner, or null when nothing should be shown. Nothing shows with no limit, switched off, or comfortably under. */
export function planLimitMessage(p: PlanLimit | undefined): { tone: 'info' | 'warn'; text: string } | null {
  if (!p || p.enforcement === 'OFF' || p.userLimit == null || p.status === 'NO_LIMIT' || p.status === 'OK') return null
  const counted = `${p.used} of ${p.userLimit} people`
  if (p.status === 'NEAR') return { tone: 'info', text: `${counted} have open tasks. You are close to your plan's limit.` }
  if (p.status === 'AT_LIMIT') {
    return { tone: 'warn', text: p.enforcement === 'ENFORCE'
      ? `${counted} have open tasks. You are at your plan's limit, so tasks cannot be given to anyone new until someone's open tasks are finished or moved.`
      : `${counted} have open tasks. You are at your plan's limit.` }
  }
  return { tone: 'warn', text: `${counted} have open tasks. You are over your plan's limit.` }
}

const LEFT_LABEL: Record<string, string> = { SUSPENDED: 'Suspended', TERMINATED: 'Left the company', REMOVED: 'Removed' }
export function employeeStatusLabel(status: string): string { return LEFT_LABEL[status] ?? status }
