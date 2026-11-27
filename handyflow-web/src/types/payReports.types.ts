export type ReportColumnType = "text" | "date" | "money" | "number" | "days"
export interface ReportColumn { key: string; label: string; type: ReportColumnType }
export interface ReportInfo { key: string; title: string; description: string; dateRange: boolean; clientFilter: boolean }
export interface Report {
  key: string; title: string; subtitle?: string | null; columns: ReportColumn[]; rows: (string | number | null)[][]
  totals?: (string | number | null)[] | null; notes: string[]; generatedAt: string
}
export interface ReportParams { from?: string; to?: string; clientId?: string }
