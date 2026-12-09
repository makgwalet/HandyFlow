// Chart setup: read a pasted or uploaded list of accounts for the server to check. The server maps type words and decides what is added; nothing is changed here.
import { detectDelimiter, splitLine } from "./opening.logic"

export type ChartRow = { code: string; name: string; type: string; subtype: string | null }
export type ChartParsed = { rows: ChartRow[]; problems: string[] }
export type ChartItem = { code: string; name: string; type: string; subtype: string }
export type ChartCheck = { toAdd: ChartItem[]; alreadyThere: string[]; problems: string[] }
export type Template = { id: string; name: string; accounts: number }

/**
 * With a heading row the columns are found by name (code or account no, name or description, type or category, subtype);
 * without one they are code, name, type and an optional subtype, in that order.
 */
export function parseChartImport(text: string): ChartParsed {
  const lines = (text ?? "").split(/\r?\n/).map((l, i) => ({ l, n: i + 1 })).filter(x => x.l.trim() !== "")
  if (lines.length === 0) return { rows: [], problems: ["Paste or upload the list of accounts first."] }
  const delim = detectDelimiter(lines[0].l)
  const cells = lines.map(x => ({ n: x.n, c: splitLine(x.l, delim) }))
  const h = cells[0].c.map(c => c.toLowerCase())
  const looksLikeHead = h.some(c => /^(account\s*)?(code|no|number|#)$/.test(c)) && h.some(c => /name|description|account$/.test(c))
  let iCode = 0, iName = 1, iType = 2, iSub = 3
  if (looksLikeHead) {
    const find = (re: RegExp, not: number[] = []) => h.findIndex((x, i) => re.test(x) && !not.includes(i))
    iCode = find(/^(account\s*)?(code|no|number|#)$/)
    iType = find(/type|categor|class|group/)
    iSub = find(/sub\s*type|sub\s*categor|sub\s*group/)
    if (iType === iSub) iType = find(/type|categor|class|group/, [iSub])
    iName = find(/name|description|^account$/, [iCode])
    if (iName < 0) iName = iCode === 0 ? 1 : 0
  }
  const body = looksLikeHead ? cells.slice(1) : cells
  const problems: string[] = []
  const rows: ChartRow[] = []
  for (const r of body) {
    const code = (r.c[iCode] ?? "").trim(), name = (r.c[iName] ?? "").trim(), type = iType >= 0 ? (r.c[iType] ?? "").trim() : ""
    if (code === "" && name === "") continue
    if (code === "" || name === "") { problems.push(`Line ${r.n}: needs both an account code and a name.`); continue }
    const sub = iSub >= 0 ? (r.c[iSub] ?? "").trim() : ""
    rows.push({ code, name, type, subtype: sub === "" ? null : sub })
  }
  if (rows.length === 0 && problems.length === 0) problems.push("No accounts were found.")
  return { rows, problems }
}

export const chartReady = (c: ChartCheck | null | undefined) => !!c && c.problems.length === 0 && c.toAdd.length > 0

export const addedMessage = (added: number, already: number) =>
  `Added ${added} ${added === 1 ? "account" : "accounts"}.` + (already > 0 ? ` ${already} ${already === 1 ? "was" : "were"} already on the chart and left as they are.` : "")
