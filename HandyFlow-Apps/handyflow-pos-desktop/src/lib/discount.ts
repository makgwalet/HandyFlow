/** A line discount in percent. Price control (when the business turns it on) caps what a cashier may give; a supervisor may go above the cap. */
export interface PriceControl { enforce: boolean; maxWithoutOverride: number | null }

export function discountProblem(pct: number, control: PriceControl, canOverride: boolean): string | null {
  if (!Number.isFinite(pct) || pct < 0 || pct > 100) return 'A discount must be between 0 and 100 percent'
  if (control.enforce && !canOverride && control.maxWithoutOverride != null && pct > control.maxWithoutOverride) {
    return `A discount above ${control.maxWithoutOverride}% needs a supervisor`
  }
  return null
}

export const DISCOUNT_PRESETS = [0, 5, 10, 15, 20] as const
