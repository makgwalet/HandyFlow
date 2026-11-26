// The employee import template. The column names must match the server's EmployeeImportRules.TEMPLATE_HEADERS.
export const TEMPLATE_HEADERS = ["First name", "Surname", "ID number", "Date of birth", "Tax number", "Email", "Phone", "Gross salary", "Travel allowance",
  "Pension contribution", "Medical aid contribution", "Bank name", "Account number", "Branch code", "Start date", "Pay group"]
const TEMPLATE_SAMPLE = ["Sipho", "Dlamini", "8001015009087", "1980-01-01", "1234567890", "sipho@example.co.za", "0821234567", "18000", "0", "0", "0", "FNB", "62001234567", "250655", "2026-12-01", ""]

const BOM = String.fromCharCode(0xfeff)
export const templateCsv = () => `${BOM}${TEMPLATE_HEADERS.join(",")}\r\n${TEMPLATE_SAMPLE.join(",")}\r\n`
