// src/api/queryKeys.ts — the one place for the names under which the module list is kept. Everything about modules starts with 'modules', so one call after a
// change refreshes the menu, the dashboard, the guard and the marketplace together: qc.invalidateQueries({ queryKey: moduleKeys.all }).
// What clears it: a change in Billing (useRefreshBilling), signing in as somebody else (App.tsx clears everything), and time: five minutes, access one minute.
export const moduleKeys = {
  all: ['modules'] as const,
  /** What this company has: GET /billing/modules/mine */
  mine: ['modules', 'mine'] as const,
  /** Everything there is: GET /billing/modules */
  catalogue: ['modules', 'catalogue'] as const,
  /** What may be opened now: GET /me/access */
  access: ['modules', 'access'] as const,
}
/** The companies of the signed-in person. Cleared by linking or unlinking one, and like everything else when somebody else signs in. */
export const companiesKey = ['my-companies'] as const
export const subscriptionKey = ['subscription'] as const
