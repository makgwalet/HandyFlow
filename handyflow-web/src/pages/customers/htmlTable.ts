/** Reads a table that is on the screen into header and rows of plain text, so what the person sees is what the file holds. */
export function tableRows(table: HTMLTableElement): { headers: string[]; rows: string[][] } {
  const text = (c: Element) => (c.textContent ?? '').replace(/\s+/g, ' ').trim()
  const all = Array.from(table.rows)
  const headRow = all.find(r => r.parentElement?.tagName === 'THEAD') ?? all.find(r => Array.from(r.cells).every(c => c.tagName === 'TH')) ?? null
  const headers = headRow ? Array.from(headRow.cells).map(text) : []
  const rows = all.filter(r => r !== headRow).map(r => Array.from(r.cells).map(text))
  return { headers, rows }
}

/** The first table on the page with this aria-label, or null. */
export function findTable(label: string, root: ParentNode = document): HTMLTableElement | null {
  for (const t of Array.from(root.querySelectorAll('table'))) if (t.getAttribute('aria-label') === label) return t
  return null
}
