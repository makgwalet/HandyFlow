import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

/** Each CSV button finds its table by label when clicked. If a label is renamed on one side only, the button silently does nothing; this catches that. */
const PANELS: Record<string, string[]> = {
  'ForecastPanel.tsx': ['Forecast by month'],
  'FunnelReport.tsx': ['Funnel by stage', 'Lost reasons', 'Lead sources'],
  'TeamPanel.tsx': ['Team performance'],
  'GroupsPanel.tsx': ['Company groups'],
  'OpportunitiesPanel.tsx': ['Opportunities'],
}

describe('every CSV button points at a table that carries the same label', () => {
  for (const [file, labels] of Object.entries(PANELS)) {
    const src = readFileSync(join(__dirname, file), 'utf8')
    for (const label of labels) {
      it(`${file}: ${label}`, () => {
        expect(src).toContain(`<TableExportButton tableLabel="${label}"`)
        expect(src).toContain(`<table aria-label="${label}"`)
      })
    }
  }
})
