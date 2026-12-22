// src/pages/hr/trainingReport.logic.ts
//
// The training report worksheet: who took part in training in a period, by level, gender and race, with hours and the cost recorded in Training.
import type { EquityRow } from "./equity.logic"
import { periodProblem } from "./equityWorksheets.logic"

export interface TrainingLine { employeeNumber: string; name: string; level: string; courseCode: string; courseTitle: string; on: string; hours: number | null; cost: number | null; status: string }
export interface TrainingLevelTotal { level: string; label: string; people: number; events: number; hours: number; cost: number }
export interface TrainingCourseTotal { courseCode: string; courseTitle: string; people: number; hours: number; cost: number }
export interface TrainingWorksheet {
  from: string; to: string; columns: string[]; peopleGrid: EquityRow[]; eventsGrid: EquityRow[]; levels: TrainingLevelTotal[]; courses: TrainingCourseTotal[]
  people: number; events: number; totalHours: number; totalCost: number; lines: TrainingLine[]; notes: string[]
}

export const trainingUrl = (from: string, to: string) => `/api/v1/hr/training-report?from=${from}&to=${to}`
export const trainingCsvUrl = (from: string, to: string) => `/api/v1/hr/training-report/file.csv?from=${from}&to=${to}`
export const trainingFile = (from: string, to: string) => `Training-report-${from}-to-${to}.csv`
export { periodProblem as trainingPeriodProblem }

/** Same right as the equity profile: the sensitive-records right and the reports (or manage) right. */
export const canSeeTraining = (permissions: string[]) =>
  permissions.includes("HR_SENSITIVE_READ") && (permissions.includes("HR_REPORT_READ") || permissions.includes("HR_MANAGE"))

export const rand = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
export const hoursText = (n: number | null) => (n == null ? "none recorded" : `${Number(n).toLocaleString("en-ZA", { maximumFractionDigits: 2 })} h`)
export const STATUS_TEXT: Record<string, string> = { COMPLETED: "Completed", ATTENDED: "Attended", FAILED: "Did not pass" }
