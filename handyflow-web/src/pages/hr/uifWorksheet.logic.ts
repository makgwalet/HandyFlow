// src/pages/hr/uifWorksheet.logic.ts
//
// The UIF worksheet: a CSV per EMP201 month with each person's earnings and UIF, to key into the UIF declaration. The server builds it.
export const uifWorksheetUrl = (emp201Id: string) => `/api/v1/hr/emp201/${emp201Id}/uif-worksheet`
export const uifWorksheetFile = (period: string) => `UIF-worksheet-${period}.csv`
export const UIF_WORKSHEET_HINT =
  "One line per person for the month, from the finalised pay runs, with a check column for people without an ID or passport on record or with no UIF taken. " +
  "It is a worksheet to capture the UIF declaration from, not the file the Department's system takes. It contains ID numbers: keep it safe."
export const UIF_WORKSHEET_FAILED = "The UIF worksheet could not be downloaded. It is available once the pay runs behind the EMP201 are finalised."
