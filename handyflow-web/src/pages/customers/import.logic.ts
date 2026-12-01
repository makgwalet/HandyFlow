/** What the import screen accepts. Kept apart so it can be tested without the screen. */
export const IMPORT_FILE_PROBLEM = 'Only .csv and .xlsx files are supported'

export function importFileAllowed(name: string | null | undefined): boolean {
  if (!name) return false
  const n = name.toLowerCase()
  return n.endsWith('.csv') || n.endsWith('.xlsx')
}

export interface ImportRowError { row: number; name: string; reason: string }

/** One cell of the report. Quoted when needed, and a cell that starts like a formula is made harmless so Excel does not run it. */
export function reportCell(value: string | number | null | undefined): string {
  let t = value == null ? '' : String(value)
  if (/^[=+\-@\t\r]/.test(t)) t = "'" + t
  return /[",\r\n]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t
}

/** The skipped rows as CSV text (with a header), so they can be fixed in a spreadsheet and imported again. */
export function errorReportCsv(errors: ImportRowError[]): string {
  const lines = ['Row,Name,Reason skipped']
  for (const e of errors) lines.push([reportCell(e.row), reportCell(e.name), reportCell(e.reason)].join(','))
  return lines.join('\r\n')
}

export const ERROR_REPORT_FILE = 'customers_import_skipped_rows.csv'

/** Quotes a cell when it needs it. No formula guard: the template is ours, and a phone number must keep its +. */
function quoteIfNeeded(t: string): string {
  return /[",\r\n]/.test(t) ? '"' + t.replace(/"/g, '""') + '"' : t
}

/** The columns the importer reads, in the order the template shows them. Header matching ignores letter case. */
export const TEMPLATE_COLUMNS = ['name', 'email', 'phone', 'customerType', 'leadSource', 'tags', 'taxNumber', 'notes', 'street', 'suburb', 'city', 'province', 'postalCode']

/** The downloadable template: a header and three example rows (a customer, a customer with tags, a lead with a source). Tags are separated by ; or |. */
export function templateCsv(): string {
  const rows = [
    ['Tau Mining (Pty) Ltd', 'accounts@taumining.co.za', '+27112345678', 'CUSTOMER', '', 'mining;key account', '4820156789', 'Key account', '45 Mine Road', 'Carletonville', 'Merafong', 'Gauteng', '2499'],
    ['Cape Harvest Wines CC', 'orders@capeharvest.co.za', '+27218873344', 'CUSTOMER', 'REFERRAL', 'wine', '', 'Seasonal orders', '12 Winery Road', 'Franschhoek', 'Franschhoek', 'Western Cape', '7690'],
    ['New Lead Corp', '', '082 000 1111', 'LEAD', 'WEBSITE', '', '', '', '', '', 'Durban', 'KwaZulu-Natal', '4001'],
  ]
  return [TEMPLATE_COLUMNS.join(','), ...rows.map(r => r.map(quoteIfNeeded).join(','))].join('\r\n')
}
