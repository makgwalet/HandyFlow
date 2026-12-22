// Words and checks for the HR data protection page. The server does the work; this only shows what is left and avoids a pointless click.

export interface ColumnStatus { column: string; plain: number; editable: boolean }
export interface Status { columns: ColumnStatus[]; employeesWithoutHash: number }
export interface Result { before: ColumnStatus[]; encrypted: number; cleared: number; hashed: number; changeRequests: number; more: boolean }

const TABLE_LABEL: Record<string, string> = {
  hr_employees: 'Employees', hr_pay_run_payments: 'Bank payment lines', hr_employee_relatives: 'Relatives and next of kin',
  hr_tax_certificates: 'Issued tax certificates', hr_employee_drafts: 'Unfinished registrations',
}
const COLUMN_LABEL: Record<string, string> = {
  id_number: 'ID number', tax_number: 'Tax number', passport_number: 'Passport number', bank_account_number: 'Bank account', race: 'Race',
  disability: 'Disability', account_number: 'Account number', phone: 'Phone', email: 'Email', address: 'Address', notes: 'Notes', payload: 'Form as typed',
}

/** "Employees: ID number" from "hr_employees.id_number". */
export function columnLabel(column: string): string {
  const [table, col] = column.split('.')
  return `${TABLE_LABEL[table] ?? table}: ${COLUMN_LABEL[col] ?? col}`
}

/** Values still in plain text that a run can encrypt. Issued tax certificates are never edited, so they do not count. */
export function leftToEncrypt(s: Status | undefined | null): number {
  if (!s || !Array.isArray(s.columns)) return 0
  return s.columns.filter(c => c.editable).reduce((n, c) => n + c.plain, 0) + (s.employeesWithoutHash ?? 0)
}

/** Plain-text values on issued tax certificates. They stay as issued. */
export function issuedCertificatesInPlainText(s: Status | undefined | null): number {
  if (!s || !Array.isArray(s.columns)) return 0
  return s.columns.filter(c => !c.editable).reduce((n, c) => n + c.plain, 0)
}

export function resultLine(r: Result): string {
  const parts = [`${r.encrypted} encrypted`, `${r.cleared} blank cleared`, `${r.hashed} ID numbers hashed`, `${r.changeRequests} bank change requests sealed`]
  return parts.join(', ') + (r.more ? '. More is left: run it again.' : '. Nothing is left to encrypt.')
}
