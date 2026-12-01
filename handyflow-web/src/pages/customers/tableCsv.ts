/** Writing a table the screen already holds as a CSV file, in the browser. Pure except `saveCsv`. */

/** One cell: a cell that starts like a formula is defused (Excel would run it), then quoted when it holds a comma, quote or line break. */
export function csvCell(value: string | number | null | undefined): string {
  let t = value == null ? '' : String(value)
  if (/^[=+\-@\t\r]/.test(t)) t = "'" + t
  return /[",\r\n]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t
}

/** The table as CSV text: a header line, then one line per row, lines ending in CRLF as Excel expects. */
export function tableCsv(headers: string[], rows: (string | number | null | undefined)[][]): string {
  return [headers, ...rows].map(r => r.map(csvCell).join(',')).join('\r\n') + '\r\n'
}

/** A file name made of letters, digits and hyphens. */
export function csvFileName(base: string, today: string): string {
  const slug = base.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '')
  return `${slug || 'export'}-${today}.csv`
}

/** Hands the text to the browser as a download. UTF-8 with a byte-order mark so Excel reads accents. */
export function saveCsv(text: string, filename: string): void {
  const href = URL.createObjectURL(new Blob(['﻿' + text], { type: 'text/csv;charset=utf-8;' }))
  const a = document.createElement('a')
  a.href = href; a.download = filename
  document.body.appendChild(a); a.click(); document.body.removeChild(a)
  URL.revokeObjectURL(href)
}
