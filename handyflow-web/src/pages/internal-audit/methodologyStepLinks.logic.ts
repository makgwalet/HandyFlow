// Pointers from a methodology requirement to the programme steps of the engagement that carry it out. A pointer only; the result is still recorded by a person.

export interface StepLinkRow { itemId: string; stepId: string; controlCode: string; area: string; status: string; linkedBy: string; linkedAt: string }
export interface StepOption { id: string; controlCode: string; area: string; status: string }

export const stepsFor = (rows: StepLinkRow[] | undefined, itemId: string) => (rows ?? []).filter(r => r.itemId === itemId)

const status = (s: string) => s.replace(/_/g, " ").toLowerCase()
export const stepText = (r: { controlCode: string; area: string; status: string }) => `${r.controlCode} ${r.area} (${status(r.status)})`

/** Steps that can still be linked to the requirement: not already linked. */
export const linkableSteps = (steps: StepOption[], rows: StepLinkRow[] | undefined, itemId: string): StepOption[] => {
  const have = new Set(stepsFor(rows, itemId).map(r => r.stepId))
  return steps.filter(s => !have.has(s.id)).sort((a, b) => a.controlCode.localeCompare(b.controlCode))
}

export const stepCountText = (n: number) => (n === 0 ? "No programme steps linked" : n === 1 ? "1 programme step linked" : `${n} programme steps linked`)
