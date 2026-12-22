// src/pages/hr/uifDeclaration.logic.ts
//
// The UIF declaration file in the Department's comma-delimited layout. The server builds it; a person checks it and submits it themselves.
export const uifDeclarationUrl = (emp201Id: string, live: boolean, fileNumber: number) => `/api/v1/hr/emp201/${emp201Id}/uif-declaration?live=${live}&fileNumber=${fileNumber}`
export const uifDeclarationCheckUrl = (emp201Id: string, fileNumber: number) => `/api/v1/hr/emp201/${emp201Id}/uif-declaration/check?fileNumber=${fileNumber}`
export const UIF_DECLARATION_NOTE =
  "This file follows the layout in the Department of Employment and Labour's published electronic declaration specification (version E03). That page is old: " +
  "confirm with the Department or uFiling that the layout is still accepted before you rely on it. Nothing is sent from here. Make a TEST file first and check it, " +
  "then upload the LIVE file yourself. The remuneration subject to UIF is worked out from the UIF taken on the payslips. The file holds ID numbers: keep it safe."
export const UIF_DECLARATION_FAILED = "The UIF declaration could not be made. It needs the company's UIF details below and finalised pay runs behind the EMP201."

export interface UifDeclarationSettings { set: boolean; uifReference: string | null; payeNumber: string | null; contactPerson: string | null; contactPhone: string | null; contactEmail: string | null }
export interface UifDeclarationCheck { filename: string; employees: number; totalRemuneration: number; totalSubjectToUif: number; totalUif: number; agreesWithEmp201: boolean; problems: string[] }

export const canSetUifDeclaration = (permissions: string[]) => permissions.includes("PAYROLL_CONFIGURATION_ADMIN")
export const validFileNumber = (n: number) => Number.isInteger(n) && n >= 1 && n <= 999

export function uifSettingsProblem(ref: string, paye: string, person: string, phone: string, email: string, reason: string): string | null {
  if (!/^\d{1,9}$/.test(ref.replace(/[\s/]/g, ""))) return "Enter the UIF reference number as the Department gave it, for example 1234567/8."
  if (paye.trim() !== "" && !/^7\d{9}$/.test(paye.trim())) return "A PAYE number is 10 digits starting with 7. Leave it blank if the company is not registered with SARS."
  if (person.trim() === "" || person.trim().length > 30) return "Give the contact person's name (at most 30 characters)."
  if (phone.trim() === "" || phone.trim().length > 16) return "Give the contact telephone number (at most 16 characters)."
  if (email.trim() !== "" && (email.trim().length > 50 || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim()))) return "Enter a valid e-mail address, or leave it blank."
  return reason.trim().length < 5 ? "Give a reason for the change, so it can be explained later." : null
}

export const uifSettingsBody = (ref: string, paye: string, person: string, phone: string, email: string, reason: string) =>
  ({ uifReference: ref.trim(), payeNumber: paye.trim() === "" ? null : paye.trim(), contactPerson: person.trim(), contactPhone: phone.trim(), contactEmail: email.trim() === "" ? null : email.trim(), reason: reason.trim() })
