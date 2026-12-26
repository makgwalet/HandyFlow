// src/pages/agriculture/AgBudgetsTab.tsx
//
// Season budgets of one farm next to what actually happened. A budget is for one season; its lines are money planned per enterprise and
// category. The actuals are the Profitability figures for that season's crop cycles, worked out by the server each time (never stored).
// A draft is edited in the table; approving (by a different person from the one who wrote the lines) locks it; revising copies it to a new draft.
import type React from "react"
import { useState } from "react"
import { Download, Plus, Printer } from "lucide-react"
import { useAuthStore } from "../../store/auth.store"
import { agConfirm } from "./agConfirm"
import { budgetApi, useBudget, useBudgetAction, useBudgets } from "./agBudgets.api"
import {
  CATEGORIES, CATEGORY_LABEL, STATE_LABEL, STATUS_LABEL, budgetActions, budgetRightsOf, gridFromLines, gridProblem, key, linesFromGrid,
  newBudgetProblem, percentText, sortBudgets, stateTone, amountProblem, coversText, type BudgetAction, type BudgetKind, type EnterpriseResult,
} from "./agBudgets.logic"
import { budgetCsvRows, budgetFileName, budgetPrintHtml } from "./agBudgets.export"
import { downloadCsv, useEnterprises, useSeasons } from "./agCrops.api"
import { todayISO, toCsv } from "./agCrops.logic"
import { openPrintWindow } from "./agProfitability.print"
import { Empty, Warn } from "./agCropsUi"
import { Field, QueryError } from "./agUi"
import { btnDanger, btnGhost, btnPrimary, card, fmtMoney, grid as gridStyle, inp, panel, td, theadStyle } from "./constants"

/** One colour per budget status, like the chips on job cards and areas. The word is always written, so colour is never the only signal. */
const STATUS_CHIP: Record<string, [string, string]> = {
  DRAFT: ["var(--hf-warning-soft)", "var(--hf-warning-text)"],
  APPROVED: ["var(--hf-success-soft-strong)", "var(--hf-success-text-strong)"],
  SUPERSEDED: ["var(--hf-surface-sunken)", "var(--hf-text-muted)"],
}
const chip = (status: string): React.CSSProperties => {
  const [bg, fg] = STATUS_CHIP[status] ?? STATUS_CHIP.SUPERSEDED
  return { display: "inline-block", padding: "2px 9px", borderRadius: 999, fontSize: 11, fontWeight: 700, background: bg, color: fg, whiteSpace: "nowrap" }
}

/** A headline figure: what was budgeted, what happened, and the difference in words. */
export function Tile({ label, budget, actual, higherIsBetter }: { label: string; budget: number; actual: number; higherIsBetter: boolean }) {
  const diff = actual - budget
  const worse = higherIsBetter ? diff < 0 : diff > 0
  return (
    <div style={{ flex: "1 1 220px", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "10px 14px", background: "var(--hf-surface-muted)" }}>
      <div style={{ fontSize: 11, textTransform: "uppercase", letterSpacing: 0.4, color: "var(--hf-text-faint)" }}>{label}</div>
      <div style={{ fontSize: 20, fontWeight: 800, marginTop: 2 }}>{fmtMoney(actual)}</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>
        Budget {fmtMoney(budget)} ·{" "}
        <span style={{ fontWeight: diff === 0 ? 400 : 700, color: worse ? TONE.bad : undefined }}>
          {diff === 0 ? "on budget" : `${fmtMoney(Math.abs(diff))} ${diff > 0 ? "above" : "below"} budget`}
        </span>
      </div>
    </div>
  )
}

const TONE: Record<"bad" | "muted" | "ok", string> = { bad: "var(--hf-danger-text, #b42318)", muted: "var(--hf-text-faint)", ok: "var(--hf-text-muted)" }

function NewBudget({ farmId, onDone }: { farmId: string; onDone: (id: string) => void }) {
  const seasons = useSeasons(farmId)
  const [f, setF] = useState({ kind: "SEASON" as BudgetKind, seasonId: "", periodStart: "", periodEnd: "", name: "", notes: "" })
  const problem = newBudgetProblem(f)
  const create = useBudgetAction(farmId, null, () => budgetApi.create(farmId, {
    ...(f.kind === "SEASON" ? { seasonId: f.seasonId } : { periodStart: f.periodStart, periodEnd: f.periodEnd }), name: f.name.trim(), notes: f.notes.trim() || undefined,
  }))
  return (
    <div style={panel}>
      <div style={gridStyle}>
        <Field label="Budget for *" hint={f.kind === "PERIOD" ? "Livestock: feed, health, purchases and costs and sales aimed at animals, groups or enterprises, dated inside the range." : "Crops: the crop cycles of one season."}>
          <select style={inp} value={f.kind} onChange={e => setF({ ...f, kind: e.target.value as BudgetKind })}>
            <option value="SEASON">A season (crops)</option><option value="PERIOD">A date range (livestock)</option>
          </select>
        </Field>
        {f.kind === "SEASON" ? (
          <Field label="Season *">
            <select style={inp} value={f.seasonId} onChange={e => setF({ ...f, seasonId: e.target.value })}>
              <option value="">Pick a season</option>{(seasons.data ?? []).map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>
          </Field>
        ) : (
          <>
            <Field label="From *"><input type="date" style={inp} value={f.periodStart} onChange={e => setF({ ...f, periodStart: e.target.value })} /></Field>
            <Field label="To *"><input type="date" style={inp} value={f.periodEnd} onChange={e => setF({ ...f, periodEnd: e.target.value })} /></Field>
          </>
        )}
        <Field label="Name *"><input style={inp} value={f.name} maxLength={200} onChange={e => setF({ ...f, name: e.target.value })} /></Field>
      </div>
      <div style={{ marginTop: 10 }}><Field label="Notes"><textarea style={{ ...inp, minHeight: 50, resize: "vertical" }} maxLength={1000} value={f.notes} onChange={e => setF({ ...f, notes: e.target.value })} /></Field></div>
      {problem && f.name !== "" && <Warn tone="danger">{problem}</Warn>}
      <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
        <button type="button" style={{ ...btnPrimary, opacity: !problem && !create.isPending ? 1 : 0.5 }} disabled={!!problem || create.isPending}
          onClick={() => create.mutate(undefined, { onSuccess: r => onDone(((r as { data?: { summary?: { id?: string } } })?.data?.summary?.id) ?? "") })}>{create.isPending ? "Saving…" : "Start budget"}</button>
        <button type="button" style={btnGhost} onClick={() => onDone("")}>Cancel</button>
      </div>
    </div>
  )
}

function EnterpriseTable({ e, editable, cells, setCell }: {
  e: EnterpriseResult; editable: boolean; cells: Record<string, string>; setCell: (k: string, v: string) => void
}) {
  return (
    <div style={{ marginTop: 12 }}>
      <h4 style={{ fontSize: 14, fontWeight: 700, margin: "0 0 6px", paddingBottom: 4, borderBottom: "2px solid var(--hf-border)" }}>{e.enterpriseName}</h4>
      <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
        <thead><tr style={theadStyle}>{["Category", "Budget", "Actual", "Difference", "Used", "State"].map((h, i) => <th key={i} style={{ ...td, textAlign: i === 0 || i === 5 ? "left" : "right" }}>{h}</th>)}</tr></thead>
        <tbody>
          {e.categories.map(c => {
            const k = key(e.enterpriseId, c.category)
            const typed = cells[k]
            const bad = editable && typed !== undefined && amountProblem(typed)
            return (
              <tr key={c.category} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
                <td style={td}>{CATEGORY_LABEL[c.category]}</td>
                <td style={{ ...td, textAlign: "right" }}>
                  {editable
                    ? <input aria-label={`${e.enterpriseName} ${CATEGORY_LABEL[c.category]} budget`} inputMode="decimal" style={{ ...inp, width: 120, textAlign: "right", borderColor: bad ? "var(--hf-danger-text, #b42318)" : undefined }}
                        value={typed ?? ""} onChange={ev => setCell(k, ev.target.value)} />
                    : c.budget == null ? "—" : fmtMoney(c.budget)}
                </td>
                <td style={{ ...td, textAlign: "right" }}>{fmtMoney(c.actual)}</td>
                <td style={{ ...td, textAlign: "right" }}>{c.budget == null ? "—" : fmtMoney(c.difference)}</td>
                <td style={{ ...td, textAlign: "right" }}>{percentText(c.percent)}</td>
                <td style={{ ...td, color: TONE[stateTone(c.state)], fontWeight: stateTone(c.state) === "bad" ? 700 : 400 }}>{STATE_LABEL[c.state]}</td>
              </tr>
            )
          })}
          <tr style={{ borderTop: "2px solid var(--hf-border-subtle)", fontWeight: 600 }}>
            <td style={td}>Direct costs</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.budgetCost)}</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.actualCost)}</td>
            <td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.actualCost - e.budgetCost)}</td><td style={td} /><td style={td} />
          </tr>
          <tr style={{ fontWeight: 600 }}>
            <td style={td}>Gross margin</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.budgetMargin)}</td><td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.actualMargin)}</td>
            <td style={{ ...td, textAlign: "right" }}>{fmtMoney(e.actualMargin - e.budgetMargin)}</td><td style={td} /><td style={td} />
          </tr>
        </tbody>
      </table>
    </div>
  )
}

function Detail({ farmId, farmName, id, onClose }: { farmId: string; farmName: string; id: string; onClose: () => void }) {
  const user = useAuthStore(s => s.user)
  const rights = budgetRightsOf(user?.permissions)
  const { data, isLoading, isError, refetch } = useBudget(id)
  const farmEnterprises = useEnterprises(farmId)
  const [cells, setCells] = useState<Record<string, string> | null>(null)
  const [name, setName] = useState<string | null>(null)
  const save = useBudgetAction(farmId, id, (body: { name: string; lines: { enterpriseId: string | null; category: string; amount: number }[] }) => budgetApi.saveLines(id, body))
  const approve = useBudgetAction(farmId, id, () => budgetApi.approve(id))
  const revise = useBudgetAction(farmId, id, () => budgetApi.revise(id))
  const remove = useBudgetAction(farmId, id, () => budgetApi.remove(id))
  const [printBlocked, setPrintBlocked] = useState(false)

  if (isLoading) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
  if (isError || !data) return <QueryError onRetry={() => void refetch()} what="this budget" onBack={onClose} />
  const s = data.summary
  const can = new Set<BudgetAction>(budgetActions(s, rights, user?.userId))
  const editable = can.has("editLines")
  const typed = cells ?? gridFromLines(data.lines)
  const problem = gridProblem(typed)
  const nameText = name ?? s.name

  // While editing, show every enterprise of the farm, even those with no line yet, so a line can be added for any of them.
  const known = new Map(data.enterprises.map(e => [e.enterpriseId ?? "none", e]))
  const blank = (enterpriseId: string | null, enterpriseName: string): EnterpriseResult => ({
    enterpriseId, enterpriseName, budgetCost: 0, actualCost: 0, budgetMargin: 0, actualMargin: 0,
    categories: CATEGORIES.map(category => ({ category, budget: null, actual: 0, difference: 0, percent: null, state: "NOTHING" as const })),
  })
  const shown: EnterpriseResult[] = [...data.enterprises]
  if (editable) {
    for (const en of farmEnterprises.data ?? []) if (!known.has(en.id)) shown.push(blank(en.id, en.name))
    if (!known.has("none")) shown.push(blank(null, "No enterprise"))
  }

  return (
    <div style={{ ...card, marginTop: 14 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap" }}>
        <div>
          {editable
            ? <input aria-label="Budget name" style={{ ...inp, fontWeight: 700, width: 320 }} maxLength={200} value={nameText} onChange={e => setName(e.target.value)} />
            : <h3 style={{ margin: 0, fontSize: 15 }}>{s.name}</h3>}
          <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginTop: 4 }}>
            {coversText(s)} · revision {s.revision} · <span style={chip(s.status)}>{STATUS_LABEL[s.status]}</span>
            {s.preparedByName ? ` · lines by ${s.preparedByName}` : ""}{s.approvedByName ? ` · approved by ${s.approvedByName}` : ""}
          </div>
        </div>
        <div style={{ display: "flex", gap: 8, alignItems: "flex-start" }}>
          <button type="button" style={btnGhost} onClick={() => setPrintBlocked(!openPrintWindow(budgetPrintHtml(data, { farm: farmName, generatedOn: todayISO() })))}><Printer size={14} /> Print / PDF</button>
          <button type="button" style={btnGhost} onClick={() => { const on = todayISO(); downloadCsv(budgetFileName(farmName, s.name, s.revision, on), toCsv(budgetCsvRows(data, { farm: farmName, generatedOn: on }))) }}><Download size={14} /> Export CSV</button>
          <button type="button" style={btnGhost} onClick={onClose}>Close</button>
        </div>
      </div>
      {printBlocked && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)", margin: "6px 0 0" }}>Your browser blocked the print window. Allow pop-ups for this site, then try again.</p>}
      {editable && cells !== null && <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "6px 0 0" }}>The printout and file show the last saved lines, not what you have typed since.</p>}
      {data.notes && <p style={{ fontSize: 12.5, margin: "8px 0 0" }}>{data.notes}</p>}

      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", marginTop: 12 }}>
        <Tile label="Whole budget: direct costs" budget={data.total.budgetCost} actual={data.total.actualCost} higherIsBetter={false} />
        <Tile label="Whole budget: gross margin" budget={data.total.budgetMargin} actual={data.total.actualMargin} higherIsBetter />
      </div>

      {shown.map(e => <EnterpriseTable key={e.enterpriseId ?? "none"} e={e} editable={editable} cells={typed} setCell={(k, v) => setCells({ ...typed, [k]: v })} />)}
      <EnterpriseTable e={data.total} editable={false} cells={{}} setCell={() => undefined} />

      {problem && editable && <Warn tone="danger">{problem}</Warn>}
      <div style={{ display: "flex", gap: 8, marginTop: 14, flexWrap: "wrap" }}>
        {can.has("editLines") && (
          <button type="button" style={{ ...btnPrimary, opacity: !problem && !save.isPending ? 1 : 0.5 }} disabled={!!problem || save.isPending || !nameText.trim()}
            onClick={() => save.mutate({ name: nameText.trim(), lines: linesFromGrid(typed) }, { onSuccess: () => { setCells(null); setName(null) } })}>{save.isPending ? "Saving…" : "Save lines"}</button>
        )}
        {can.has("approve") && (
          <button type="button" style={btnGhost} disabled={approve.isPending || cells !== null}
            title={cells !== null ? "Save your changes first" : undefined}
            onClick={async () => { if (await agConfirm({ title: "Approve this budget? It locks and can only be changed by revising it.", confirmLabel: "Approve" })) approve.mutate() }}>Approve</button>
        )}
        {can.has("revise") && <button type="button" style={btnGhost} disabled={revise.isPending} onClick={() => revise.mutate(undefined, { onSuccess: onClose })}>Revise (new draft)</button>}
        {can.has("delete") && (
          <button type="button" style={btnDanger} disabled={remove.isPending}
            onClick={async () => { if (await agConfirm({ title: "Delete this draft budget?", confirmLabel: "Delete", danger: true })) remove.mutate(undefined, { onSuccess: onClose }) }}>Delete draft</button>
        )}
      </div>
      <div style={{ marginTop: 12 }}>{data.notesAboutActuals.map((n, i) => <p key={i} style={{ fontSize: 11.5, color: "var(--hf-text-faint)", margin: "2px 0" }}>{n}</p>)}</div>
    </div>
  )
}

export default function AgBudgetsTab({ farmId, farmName = "" }: { farmId: string; farmName?: string }) {
  const user = useAuthStore(s => s.user)
  const rights = budgetRightsOf(user?.permissions)
  const [adding, setAdding] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const { data, isLoading, isError, refetch } = useBudgets(farmId, rights.see)
  const rows = sortBudgets(data ?? [])

  if (!rights.see) return <Empty>Budgets show revenue, so they need the finance and invoice rights. Ask the farm owner.</Empty>
  return (
    <div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", marginBottom: 12 }}>
        <div style={{ flex: 1, fontSize: 12.5, color: "var(--hf-text-muted)" }}>A budget covers one season of crops, or a date range of livestock, and is compared with what actually happened.</div>
        {rights.manage && !adding && <button type="button" style={btnPrimary} onClick={() => setAdding(true)}><Plus size={13} /> New budget</button>}
      </div>
      {adding && <NewBudget farmId={farmId} onDone={id => { setAdding(false); if (id) setOpenId(id) }} />}
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
        : isError ? <QueryError onRetry={() => void refetch()} what="the budgets" />
        : rows.length === 0 ? <Empty>{rights.manage ? "No budgets yet. Start one for a season." : "No budgets yet."}</Empty>
        : (
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead><tr style={theadStyle}>{["Budget", "Covers", "Revision", "Status", "Lines by", "Approved by"].map(h => <th key={h} style={{ ...td, textAlign: "left" }}>{h}</th>)}</tr></thead>
            <tbody>
              {rows.map(b => (
                <tr key={b.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", background: b.id === openId ? "var(--hf-surface-muted)" : undefined }}>
                  <td style={td}><button type="button" onClick={() => setOpenId(b.id === openId ? null : b.id)} style={{ background: "none", border: "none", padding: 0, cursor: "pointer", color: "var(--hf-link, inherit)", fontWeight: 600, textAlign: "left" }}>{b.name}</button></td>
                  <td style={td}>{coversText(b)}</td><td style={td}>{b.revision}</td><td style={td}><span style={chip(b.status)}>{STATUS_LABEL[b.status]}</span></td>
                  <td style={td}>{b.preparedByName ?? "—"}</td><td style={td}>{b.approvedByName ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      {openId && <Detail key={openId} farmId={farmId} farmName={farmName} id={openId} onClose={() => setOpenId(null)} />}
    </div>
  )
}
