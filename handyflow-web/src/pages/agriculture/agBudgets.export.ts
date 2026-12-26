// src/pages/agriculture/agBudgets.export.ts
//
// A budget as a printable page (Print / PDF) and as a CSV file. Both carry the approval details and the notes about the actuals, so a copy passed
// to an accountant or a bank carries its own warnings. Every value that came from a user (farm, budget and enterprise names, notes) is HTML-escaped in
// the printout and formula-guarded in the CSV by toCsv. Money in the CSV is a plain number to two places so a spreadsheet can add it up.
import { CATEGORY_LABEL, STATE_LABEL, STATUS_LABEL, coversText, percentText, type BudgetDetail, type EnterpriseResult } from "./agBudgets.logic"
import { fmtMoney } from "./constants"

export interface ExportContext { farm: string; generatedOn: string }

export const WARNING = "Planned and actual figures are gross: revenue (ex-VAT, net of credit notes) and direct production costs only. Overheads, finance costs, depreciation and tax are not included. Not net profit."

const num = (n: number | null | undefined) => (n == null ? null : Number(n.toFixed(2)))

/** The approval line: who wrote the lines, who approved, and when. A draft says it is not approved. */
export function approvalText(d: BudgetDetail): string {
  const s = d.summary
  if (s.status === "DRAFT") return `Draft, not approved${s.preparedByName ? ` (lines by ${s.preparedByName})` : ""}`
  const who = s.approvedByName ? ` by ${s.approvedByName}` : ""
  const when = s.approvedAt ? ` on ${s.approvedAt.slice(0, 10)}` : ""
  return `${STATUS_LABEL[s.status]}${s.status === "SUPERSEDED" ? ", replaced by a newer approved budget" : ""}${who}${when}`
}

function blocks(d: BudgetDetail): EnterpriseResult[] { return [...d.enterprises, d.total] }

export function budgetCsvRows(d: BudgetDetail, ctx: ExportContext): (string | number | null)[][] {
  const s = d.summary
  const rows: (string | number | null)[][] = [
    ["Budget versus actual"], ["Farm", ctx.farm], ["Budget", s.name], ["Covers", coversText(s)], ["Revision", s.revision], ["Status", approvalText(d)],
    ["Generated", ctx.generatedOn], [WARNING], [],
    ["Enterprise", "Category", "Budget", "Actual", "Difference (actual minus budget)", "Used %", "State"],
  ]
  for (const e of blocks(d)) {
    for (const c of e.categories) rows.push([e.enterpriseName, CATEGORY_LABEL[c.category], num(c.budget), num(c.actual), c.budget == null ? null : num(c.difference), c.percent, STATE_LABEL[c.state]])
    rows.push([e.enterpriseName, "Direct costs", num(e.budgetCost), num(e.actualCost), num(e.actualCost - e.budgetCost), null, ""])
    rows.push([e.enterpriseName, "Gross margin", num(e.budgetMargin), num(e.actualMargin), num(e.actualMargin - e.budgetMargin), null, ""])
  }
  if (d.notes) rows.push([], ["Budget notes", d.notes])
  if (d.notesAboutActuals.length) rows.push([], ["Notes about the actuals"], ...d.notesAboutActuals.map(n => [n]))
  return rows
}

/** A safe file name: letters, digits and dashes only, so a farm or budget name cannot break the path. */
export function budgetFileName(farm: string, budget: string, revision: number, generatedOn: string): string {
  const slug = (x: string, fallback: string) => x.normalize("NFKD").replace(/[^A-Za-z0-9]+/g, "-").replace(/^-+|-+$/g, "").toLowerCase() || fallback
  return `budget-${slug(farm, "farm")}-${slug(budget, "budget")}-r${revision}-${generatedOn}.csv`
}

/** Escapes text for HTML (including inside attribute values). */
export function esc(v: string | number | null | undefined): string {
  return String(v ?? "").replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;")
}

const money = (n: number | null | undefined) => (n == null ? "—" : esc(fmtMoney(n)))

const STYLE = `
  @page { size: A4; margin: 14mm; }
  * { box-sizing: border-box; }
  body { font: 12px/1.45 -apple-system, "Segoe UI", Roboto, Arial, sans-serif; color: #111; margin: 0; }
  h1 { font-size: 20px; margin: 0 0 2px; } h2 { font-size: 13px; margin: 18px 0 6px; }
  .meta { color: #444; margin: 0 0 4px; }
  table { width: 100%; border-collapse: collapse; } th { text-align: left; font-size: 10px; text-transform: uppercase; letter-spacing: .4px; color: #555; border-bottom: 1.5px solid #111; padding: 5px 6px; }
  td { padding: 5px 6px; border-bottom: 1px solid #ccc; vertical-align: top; } td.n, th.n { text-align: right; }
  tr.sum td { font-weight: 600; } tr { break-inside: avoid; } .flag { font-weight: 700; }
  ul { margin: 4px 0 0; padding-left: 18px; } li { margin: 2px 0; } .small { color: #444; font-size: 11px; }
  footer { margin-top: 18px; padding-top: 6px; border-top: 1px solid #999; color: #555; font-size: 10.5px; }
`

function block(e: EnterpriseResult): string {
  const cats = e.categories.map(c => {
    const flag = c.state === "OVER" || c.state === "BELOW_PLAN"
    return `<tr><td>${esc(CATEGORY_LABEL[c.category])}</td><td class="n">${money(c.budget)}</td><td class="n">${money(c.actual)}</td><td class="n">${c.budget == null ? "—" : money(c.difference)}</td><td class="n">${esc(percentText(c.percent))}</td><td${flag ? ' class="flag"' : ""}>${esc(STATE_LABEL[c.state])}</td></tr>`
  }).join("")
  return `<h2>${esc(e.enterpriseName)}</h2>
<table><thead><tr><th>Category</th><th class="n">Budget</th><th class="n">Actual</th><th class="n">Difference</th><th class="n">Used</th><th>State</th></tr></thead><tbody>${cats}
<tr class="sum"><td>Direct costs</td><td class="n">${money(e.budgetCost)}</td><td class="n">${money(e.actualCost)}</td><td class="n">${money(e.actualCost - e.budgetCost)}</td><td></td><td></td></tr>
<tr class="sum"><td>Gross margin</td><td class="n">${money(e.budgetMargin)}</td><td class="n">${money(e.actualMargin)}</td><td class="n">${money(e.actualMargin - e.budgetMargin)}</td><td></td><td></td></tr></tbody></table>`
}

/** The whole printable document for one budget. A state is always written as words, so a black-and-white printout reads correctly. */
export function budgetPrintHtml(d: BudgetDetail, ctx: ExportContext): string {
  const s = d.summary
  return `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>${esc(`Budget - ${s.name}`)}</title><style>${STYLE}</style></head>
<body>
<h1>Budget versus actual</h1>
<p class="meta"><b>${esc(s.name)}</b> · ${esc(ctx.farm)} · ${esc(coversText(s))} · revision ${esc(s.revision)}</p>
<p class="meta">${esc(approvalText(d))} · Generated ${esc(ctx.generatedOn)}</p>
${d.notes ? `<p class="small">${esc(d.notes)}</p>` : ""}
${blocks(d).map(block).join("")}
${d.notesAboutActuals.length ? `<h2>Notes about the actuals</h2><ul>${d.notesAboutActuals.map(n => `<li>${esc(n)}</li>`).join("")}</ul>` : ""}
<footer>${esc(WARNING)}</footer>
</body></html>`
}

