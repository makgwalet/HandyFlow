/** The address and file name for an opportunity export. Kept apart so it can be tested without the screen. */
export function opportunityExportPlan(openOnly: boolean, now: Date): { url: string; filename: string } {
  const day = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return {
    url: openOnly ? '/api/v1/crm/opportunities/export/csv?openOnly=true' : '/api/v1/crm/opportunities/export/csv',
    filename: `${openOnly ? 'opportunities-open-' : 'opportunities-'}${day}.csv`,
  }
}
