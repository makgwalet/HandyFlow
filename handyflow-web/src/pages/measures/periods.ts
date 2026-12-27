// src/pages/measures/periods.ts — the periods that the server knows (Periods.java), in the order of the list.
import type { Period } from './measures.api'

export const PERIODS: Period[] = [
  ['TODAY', 'Today'], ['THIS_WEEK', 'This week'], ['LAST_WEEK', 'Last week'], ['THIS_MONTH', 'This month'], ['LAST_MONTH', 'Last month'], ['THIS_QUARTER', 'This quarter'],
  ['LAST_QUARTER', 'Last quarter'], ['THIS_YEAR', 'This year'], ['LAST_YEAR', 'Last year'], ['LAST_30_DAYS', 'Last 30 days'],
].map(([key, label]) => ({ key, label }))
