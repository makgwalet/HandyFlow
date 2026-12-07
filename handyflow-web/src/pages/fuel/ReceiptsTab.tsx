// src/pages/fuel/ReceiptsTab.tsx
// NEW tab — stock-in history across all tanks with supplier details and totals
import { KpiGrid, KpiTile } from "./fuelUi"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import ReverseModal from "./ReverseModal"
import { apiClient } from "../../api/client"
import { ArrowDownToLine, Droplets, List, TrendingUp, Wallet } from "lucide-react"
import { usePermissions } from "../../hooks/usePermission"
import { Modal, btnPrimary, btnGhost, inputStyle, labelStyle } from "../warehousing/whseUi"
import { validateFreight, adjustmentText, type ReceiptFreight } from "./freightOps"
import { asReceiptSummary, currentSaMonth, truncationNote } from "./listSummaryOps"

const unwrap = (r: any) => { const p = r.data?.data ?? r.data; return p?.content ?? p ?? [] }
const fmtDate = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
const fmtR    = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"

// Same fuel-type color convention as FuelDashboard.tsx, reused here so a
// DIESEL line reads as the same color everywhere in this module.
const FUEL_COLORS: Record<string, string> = {
  DIESEL: "var(--hf-info-text)", PETROL: "var(--hf-danger-text)", PARAFFIN: "var(--hf-warning-text)", GAS: "var(--hf-violet-text)", OTHER: "var(--hf-text-muted)",
}

export default function ReceiptsTab() {
  const [filterTank, setFilterTank] = useState("ALL")
  const [filterMonth, setFilterMonth] = useState("ALL") // "ALL" = all time, otherwise yyyy-MM in South African time
  const [view, setView]             = useState<"history" | "trend">("history")
  const [reversing, setReversing]   = useState<any | null>(null)
  const [showReversed, setShowReversed] = useState(false)
  const [freighting, setFreighting] = useState<any | null>(null)
  const canFreight = usePermissions(["FUEL_MANAGE", "FUEL_OPERATIONS_MANAGE"])

  const { data: receipts = [], isLoading } = useQuery<any[]>({
    queryKey: ["receipts", "list", filterMonth],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/fuel/receipts?size=200&sort=receivedAt,desc${filterMonth === "ALL" ? "" : `&month=${filterMonth}`}`)),
  })

  // Totals from the server, which counts every receipt (the list loads only the latest 200). Key starts with "receipts" so a save refreshes it too.
  const summaryQ = useQuery({
    queryKey: ["receipts", "summary", filterTank, filterMonth],
    queryFn: async () => {
      const q = [filterTank === "ALL" ? "" : `tankId=${filterTank}`, filterMonth === "ALL" ? "" : `month=${filterMonth}`].filter(Boolean).join("&")
      return asReceiptSummary(unwrap(await apiClient.get(`/api/v1/fuel/receipts/summary${q ? `?${q}` : ""}`)))
    },
  })
  const summary = summaryQ.data ?? null

  const { data: tanks = [] } = useQuery<any[]>({
    queryKey: ["tanks"],
    queryFn: async () => { const r = await apiClient.get("/api/v1/fuel/tanks"); return r.data?.data ?? r.data ?? [] },
  })

  // Reversed receipts never count towards totals or the trend; they are
  // listed (muted) only when "Show reversed" is on, for audit.
  const byTank = filterTank === "ALL" ? (receipts as any[]) : (receipts as any[]).filter(r => r.tankId === filterTank)
  const filtered = byTank.filter(r => !r.reversedAt)
  const reversedCount = byTank.length - filtered.length
  const rows = showReversed ? byTank : filtered
  const totalLitres = filtered.reduce((s, r) => s + Number(r.litresReceived ?? 0), 0)
  const totalCost   = filtered.reduce((s, r) => s + Number(r.totalCost ?? 0), 0)
  const shownLitres = summary ? summary.litres : totalLitres
  const shownCost   = summary ? summary.cost : totalCost
  const shownCount   = summary ? summary.count : filtered.length

  const months: string[] = [] // the last six months, newest first, in South African time
  { const [y0, m0] = currentSaMonth().split("-").map(Number)
    for (let i = 0; i < 6; i++) { const d = new Date(Date.UTC(y0, m0 - 1 - i, 1)); months.push(d.toISOString().slice(0, 7)) } }

  const tankMap = Object.fromEntries((tanks as any[]).map(t => [t.id, t.name]))
  const tankFuelType = Object.fromEntries((tanks as any[]).map(t => [t.id, t.fuelType]))

  return (
    <div>
      {/* Stats */}
      {filtered.length > 0 && (
        <div style={{ marginBottom: 22 }}>
          <KpiGrid>
            <KpiTile label="Stock-in events" tone="blue" icon={ArrowDownToLine} value={shownCount} />
            <KpiTile label="Total litres" tone="green" icon={Droplets} value={`${shownLitres.toLocaleString()} L`} />
            <KpiTile label="Total cost" tone="amber" icon={Wallet} value={`R ${shownCost.toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`} hint={shownLitres > 0 ? `R ${(shownCost / shownLitres).toFixed(2)} per litre` : undefined} />
          </KpiGrid>
          {summary && truncationNote(byTank.length, summary.count + summary.reversedCount, "receipts") && (
            <p style={{ margin: "8px 0 0", fontSize: 12, color: "var(--hf-text-muted)" }}>{truncationNote(byTank.length, summary.count + summary.reversedCount, "receipts")}</p>
          )}
        </div>
      )}

      {/* Month filter: all time by default; a month asks the server for that whole month */}
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginBottom: 10 }}>
        {["ALL", ...months].map(m => (
          <button key={m} onClick={() => setFilterMonth(m)}
            style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterMonth === m ? 600 : 400,
              background: filterMonth === m ? "var(--hf-primary)" : "var(--hf-surface-sunken)",
              color: filterMonth === m ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
            {m === "ALL" ? "All time" : new Date(m + "-01").toLocaleDateString("en-ZA", { month: "short", year: "numeric" })}
          </button>
        ))}
      </div>

      {/* Tank filter */}
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 18, flexWrap: "wrap", gap: 10 }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {["ALL", ...(tanks as any[]).map(t => t.id)].map(id => (
            <button key={id} onClick={() => setFilterTank(id)}
              style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterTank === id ? 600 : 400,
                background: filterTank === id ? "var(--hf-accent)" : "var(--hf-surface-sunken)",
                color: filterTank === id ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
              {id === "ALL" ? "All tanks" : tankMap[id] ?? id}
            </button>
          ))}
        </div>
        <div style={{ display: "flex", gap: 2, background: "var(--hf-surface-sunken)", borderRadius: 8, padding: 3 }}>
          {([
            { key: "history", label: "History", icon: List },
            { key: "trend", label: "Price Trend", icon: TrendingUp },
          ] as const).map(v => (
            <button key={v.key} onClick={() => setView(v.key)}
              style={{ display: "flex", alignItems: "center", gap: 6, padding: "6px 12px", borderRadius: 6, border: "none", cursor: "pointer", fontSize: 12, fontWeight: 700,
                background: view === v.key ? "var(--hf-surface)" : "transparent", color: view === v.key ? "var(--hf-primary-text)" : "var(--hf-text-muted)",
                boxShadow: view === v.key ? "0 1px 2px rgba(0,0,0,0.08)" : "none" }}>
              <v.icon size={13} /> {v.label}
            </button>
          ))}
        </div>
      </div>

      {isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading receipts...</div>
      ) : filtered.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <ArrowDownToLine size={40} style={{ margin: "0 auto 12px", opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No stock-in records</div>
          <div style={{ fontSize: 13, marginTop: 4 }}>Use the Tanks tab to receive fuel into a tank.</div>
        </div>
      ) : view === "trend" ? (
        <PriceTrendChart receipts={filtered} tankFuelType={tankFuelType} />
      ) : (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                {["Date","Tank","Litres","Price/L","Total Cost","Delivery Note","Invoice","Level Before → After",""].map(h => (
                  <th key={h} style={{ padding: "11px 14px", textAlign: "left", fontWeight: 700, fontSize: 11, color: "var(--hf-text-muted)", letterSpacing: "0.05em", whiteSpace: "nowrap" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((r, i) => (
                <tr key={r.id} style={{ borderBottom: i < rows.length - 1 ? "1px solid var(--hf-border-subtle)" : "none", background: "var(--hf-surface)", opacity: r.reversedAt ? 0.55 : 1, textDecoration: r.reversedAt ? "line-through" : "none" }}>
                  <td style={{ padding: "12px 14px", fontWeight: 600, color: "var(--hf-text)", whiteSpace: "nowrap" }}>{fmtDate(r.receivedAt)}</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)" }}>{tankMap[r.tankId] ?? "—"}</td>
                  <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-accent-text)" }}>{Number(r.litresReceived).toLocaleString()} L</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)" }}>{r.pricePerLitre ? `R ${Number(r.pricePerLitre).toFixed(3)}` : "—"}</td>
                  <td style={{ padding: "12px 14px", fontWeight: 700, color: "var(--hf-text)" }}>{fmtR(r.totalCost)}{r.freightAmount ? <div style={{ fontWeight: 500, fontSize: 11, color: "var(--hf-text-muted)" }}>+ {fmtR(r.freightAmount)} freight</div> : null}</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-tertiary)", fontSize: 12 }}>{r.deliveryNote || "—"}</td>
                  <td style={{ padding: "12px 14px", color: "var(--hf-text-faint)", fontSize: 12 }}>{r.invoiceRef || "—"}</td>
                  <td style={{ padding: "12px 14px", fontSize: 12, color: "var(--hf-text-muted)", whiteSpace: "nowrap" }}>
                    {r.levelBefore != null ? `${Number(r.levelBefore).toLocaleString()} L` : "—"}
                    <span style={{ margin: "0 6px", color: "var(--hf-text-disabled)" }}>→</span>
                    {r.levelAfter != null ? <strong style={{ color: "var(--hf-accent-text)" }}>{Number(r.levelAfter).toLocaleString()} L</strong> : "—"}
                  </td>
                  <td style={{ padding: "12px 14px", whiteSpace: "nowrap", textDecoration: "none" }}>
                    {r.reversedAt
                      ? <span title={r.reversalReason ?? ""} style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-danger-text)" }}>Reversed</span>
                      : <>{canFreight && <button onClick={() => setFreighting(r)} style={{ fontSize: 11, padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", color: "var(--hf-text-secondary)", cursor: "pointer", marginRight: 6 }}>Freight</button>}{canFreight && <button onClick={() => setReversing(r)} style={{ fontSize: 11, padding: "4px 10px", borderRadius: 6, border: "1px solid var(--hf-danger-border)", background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", cursor: "pointer" }}>Reverse</button>}</>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {reversedCount > 0 && (
        <label style={{ display: "inline-flex", alignItems: "center", gap: 6, marginTop: 12, fontSize: 12, color: "var(--hf-text-muted)" }}>
          <input type="checkbox" checked={showReversed} onChange={e => setShowReversed(e.target.checked)} />
          Show {reversedCount} reversed {reversedCount === 1 ? "entry" : "entries"} (not counted in totals)
        </label>
      )}
      {freighting && <FreightDialog receipt={freighting} tankName={tankMap[freighting.tankId] ?? "the tank"} onClose={() => setFreighting(null)} />}
      {reversing && (
        <ReverseModal
          title="Reverse stock receipt"
          summary={`This removes ${Number(reversing.litresReceived).toLocaleString()} L from ${tankMap[reversing.tankId] ?? "the tank"}. It is refused if that fuel has already been used. The original record is kept for audit.`}
          endpoint={`/api/v1/fuel/receipts/${reversing.id}/reverse`}
          invalidate={[["receipts"], ["tanks"]]}
          onClose={() => setReversing(null)}
        />
      )}
    </div>
  )
}

/** Freight that arrived after the fuel was received. Shows what was added before and what each addition did to the tank's cost. */
function FreightDialog({ receipt, tankName, onClose }: { receipt: any; tankName: string; onClose: () => void }) {
  const qc = useQueryClient()
  const [amount, setAmount] = useState(""); const [note, setNote] = useState(""); const [err, setErr] = useState("")
  const hist = useQuery<ReceiptFreight>({ queryKey: ["receipt-freight", receipt.id], queryFn: async () => { const r = await apiClient.get(`/api/v1/fuel/receipts/${receipt.id}/freight`); return r.data?.data ?? r.data } })
  const save = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/fuel/receipts/${receipt.id}/freight`, { amount: Number(amount), note: note.trim() }),
    onSuccess: () => { setAmount(""); setNote(""); setErr(""); for (const k of ["receipts", "tanks", "receipt-freight"]) qc.invalidateQueries({ queryKey: [k] }) },
    onError: (e: any) => setErr(e?.response?.data?.message ?? "Could not add the freight."),
  })
  const rows = hist.data?.adjustments ?? []
  return (
    <Modal title={`Add freight to the ${fmtDate(receipt.receivedAt)} receipt`} onClose={onClose} width={520}>
      <p style={{ margin: "0 0 10px", fontSize: 12.5, color: "var(--hf-text-muted)" }}>
        For a carrier invoice that arrived after the fuel was received. The supplier's price and total do not change. The share that belongs to fuel still in {tankName} is added to its cost;
        the share that belongs to fuel already sold is recorded but never pushed back into past deliveries.
      </p>
      {rows.length > 0 && (
        <div style={{ marginBottom: 12, display: "flex", flexDirection: "column", gap: 6 }}>
          {rows.map(a => (
            <div key={a.id} style={{ fontSize: 12, border: "1px solid var(--hf-border)", borderRadius: 8, padding: "6px 10px" }}>
              <strong>{fmtR(a.amount)}</strong> · {a.note} · {fmtDate(a.createdAt)}
              <div style={{ color: "var(--hf-text-muted)" }}>{adjustmentText(a)}</div>
            </div>))}
        </div>
      )}
      <div style={{ display: "flex", gap: 10 }}>
        <div style={{ flex: 1 }}><label style={labelStyle} htmlFor="fr-amt">Freight (R) *</label><input id="fr-amt" inputMode="decimal" value={amount} onChange={e => { setAmount(e.target.value); setErr("") }} style={inputStyle} /></div>
        <div style={{ flex: 2 }}><label style={labelStyle} htmlFor="fr-note">What it is for *</label><input id="fr-note" value={note} maxLength={300} placeholder="e.g. Carrier invoice 1042" onChange={e => { setNote(e.target.value); setErr("") }} style={inputStyle} /></div>
      </div>
      {err && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12, margin: "8px 0 0" }}>{err}</p>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}>
        <button style={btnGhost} onClick={onClose}>Close</button>
        <button style={btnPrimary} disabled={save.isPending} onClick={() => { const m = validateFreight(amount, note); if (m) return setErr(m); setErr(""); save.mutate() }}>Add freight</button>
      </div>
    </Modal>
  )
}

// ── Price Trend Chart ────────────────────────────────────────────────────
// FIX: "no cost-per-litre trend view" gap — pricePerLitre was captured on
// every receipt but never charted. Self-contained SVG line chart rather
// than a charting library — this project's frontend dependencies aren't
// known here, so this avoids assuming one is installed (same reasoning as
// building drag-and-drop on the native HTML5 API instead of a DnD library).
// One line per fuel type present in the filtered receipts, sharing one
// price axis (diesel/petrol/paraffin/gas are all similar R/L magnitude in
// practice, so a shared axis is a reasonable simplification here).
function PriceTrendChart({ receipts, tankFuelType }: { receipts: any[]; tankFuelType: Record<string, string> }) {
  const points = receipts
    .filter(r => r.pricePerLitre != null && r.receivedAt)
    .map(r => ({
      date: new Date(r.receivedAt).getTime(),
      price: Number(r.pricePerLitre),
      fuelType: tankFuelType[r.tankId] || "OTHER",
    }))

  if (points.length === 0) {
    return (
      <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
        <TrendingUp size={40} style={{ margin: "0 auto 12px", opacity: 0.4 }} />
        <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No priced receipts to chart</div>
        <div style={{ fontSize: 13, marginTop: 4 }}>Receipts need a price per litre recorded to appear here.</div>
      </div>
    )
  }

  const seriesByType: Record<string, { date: number; price: number }[]> = {}
  points.forEach(p => { (seriesByType[p.fuelType] ??= []).push({ date: p.date, price: p.price }) })
  Object.values(seriesByType).forEach(arr => arr.sort((a, b) => a.date - b.date))

  const W = 760, H = 260
  const pad = { top: 20, right: 24, bottom: 34, left: 60 }
  const innerW = W - pad.left - pad.right
  const innerH = H - pad.top - pad.bottom

  const minDate = Math.min(...points.map(p => p.date))
  const maxDate = Math.max(...points.map(p => p.date))
  const minPrice = Math.min(...points.map(p => p.price))
  const maxPrice = Math.max(...points.map(p => p.price))
  const priceSpan = (maxPrice - minPrice) || Math.max(1, maxPrice * 0.1)
  const dateSpan = (maxDate - minDate) || 1
  const yLo = Math.max(0, minPrice - priceSpan * 0.15)
  const yHi = maxPrice + priceSpan * 0.15

  const xFor = (d: number) => pad.left + ((d - minDate) / dateSpan) * innerW
  const yFor = (p: number) => pad.top + innerH - ((p - yLo) / (yHi - yLo)) * innerH

  const gridLines = 4
  const gridValues = Array.from({ length: gridLines + 1 }, (_, i) => yLo + ((yHi - yLo) * i) / gridLines)

  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} style={{ width: "100%", height: "auto", maxWidth: 900 }}>
        {/* Gridlines + y-axis labels */}
        {gridValues.map((v, i) => (
          <g key={i}>
            <line x1={pad.left} x2={W - pad.right} y1={yFor(v)} y2={yFor(v)} strokeWidth={1} style={{ stroke: "var(--hf-border-subtle)" }} />
            <text x={pad.left - 8} y={yFor(v) + 4} textAnchor="end" fontSize={10} style={{ fill: "var(--hf-text-faint)" }}>R{v.toFixed(2)}</text>
          </g>
        ))}
        {/* X-axis start/end date labels */}
        <text x={pad.left} y={H - 8} fontSize={10} style={{ fill: "var(--hf-text-faint)" }}>{new Date(minDate).toLocaleDateString("en-ZA", { day: "numeric", month: "short" })}</text>
        <text x={W - pad.right} y={H - 8} fontSize={10} style={{ fill: "var(--hf-text-faint)" }} textAnchor="end">{new Date(maxDate).toLocaleDateString("en-ZA", { day: "numeric", month: "short" })}</text>

        {/* Series lines + points */}
        {Object.entries(seriesByType).map(([fuelType, series]) => {
          const color = FUEL_COLORS[fuelType] ?? "var(--hf-text-muted)"
          const path = series.map((p, i) => `${i === 0 ? "M" : "L"} ${xFor(p.date)} ${yFor(p.price)}`).join(" ")
          return (
            <g key={fuelType}>
              {series.length > 1 && <path d={path} fill="none" strokeWidth={2} style={{ stroke: color }} />}
              {series.map((p, i) => (
                <circle key={i} cx={xFor(p.date)} cy={yFor(p.price)} r={3.5} strokeWidth={1.5} style={{ fill: color, stroke: "var(--hf-surface)" }} />
              ))}
            </g>
          )
        })}
      </svg>

      {/* Legend — latest price per fuel type */}
      <div style={{ display: "flex", gap: 16, flexWrap: "wrap", marginTop: 14, paddingTop: 14, borderTop: "1px solid var(--hf-border-subtle)" }}>
        {Object.entries(seriesByType).map(([fuelType, series]) => {
          const latest = series[series.length - 1]
          const first = series[0]
          const change = series.length > 1 ? latest.price - first.price : 0
          return (
            <div key={fuelType} style={{ display: "flex", alignItems: "center", gap: 8 }}>
              <div style={{ width: 10, height: 10, borderRadius: "50%", background: FUEL_COLORS[fuelType] ?? "var(--hf-text-muted)" }} />
              <div>
                <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text)" }}>{fuelType}</div>
                <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>
                  R{latest.price.toFixed(3)}/L latest
                  {series.length > 1 && (
                    <span style={{ marginLeft: 6, color: change > 0 ? "var(--hf-danger-text)" : change < 0 ? "var(--hf-success-text-strong)" : "var(--hf-text-faint)", fontWeight: 600 }}>
                      {change > 0 ? "▲" : change < 0 ? "▼" : "—"} R{Math.abs(change).toFixed(3)} over period
                    </span>
                  )}
                </div>
              </div>
            </div>
          )
        })}
      </div>
    </div>
  )
}
