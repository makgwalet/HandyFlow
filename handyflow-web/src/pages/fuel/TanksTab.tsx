// src/pages/fuel/TanksTab.tsx
// KEY FIX: res.data (not res.data.content) — tanks endpoint returns a List, not Page
import { KpiGrid, KpiTile } from "./fuelUi"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { validateFreight, landedText } from "./receiveOps"
import { dipBody, dipOutcome, toDipResult, validateDipLitres, type DipResult } from "./dipOps"
import { usePermissions } from "../../hooks/usePermission"
import { deepLinkId } from "./deepLinks"
import { Plus, Droplets, AlertTriangle, X, ChevronDown, ChevronUp, AlertCircle, Download } from "lucide-react"

interface Tank {
  id: string; name: string; fuelType: string
  capacityLitres: number; currentLitres: number
  fillPercentage: number; low: boolean; location: string; createdAt: string
  lowThresholdPct: number | null
}
interface Supplier { id: string; name: string }
interface DipReading {
  id: string; readAt: string; actualLitres: number; calculatedLitres: number
  varianceLitres: number; hasNegativeVariance: boolean; readBy: string | null
}

const FUEL_COLORS: Record<string, { color: string; bg: string }> = {
  DIESEL:   { color: "var(--hf-info-text)", bg: "var(--hf-info-soft)" },
  PETROL:   { color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
  PARAFFIN: { color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
  GAS:      { color: "var(--hf-violet-text)", bg: "var(--hf-violet-soft)" },
  OTHER:    { color: "var(--hf-text-muted)", bg: "var(--hf-surface-muted)" },
}

const unwrapList = (r: any): any[] => {
  const d = r.data?.data ?? r.data
  return Array.isArray(d) ? d : (d?.content ?? [])
}
const unwrapPage = (r: any): any[] => { const p = r.data?.data ?? r.data; return p?.content ?? p ?? [] }
const fmtDate = (iso: string) => new Date(iso).toLocaleString("en-ZA", { day: "numeric", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })
const fmtR    = (n: any)     => n != null ? `R ${Number(n).toFixed(2)}` : "—"

export default function TanksTab() {
  const qc = useQueryClient()
  const [showAdd, setShowAdd]       = useState(false)
  const [showReceive, setShowReceive] = useState<Tank | null>(null)
  const [showDip, setShowDip]       = useState<Tank | null>(null)
  const [expanded, setExpanded]     = useState<string | null>(() => deepLinkId(window.location.search, "tank")) // a notification opens its tank
  const [error, setError]           = useState("")

  const [tankForm, setTankForm]     = useState({ name: "", fuelType: "DIESEL", capacityLitres: "", location: "", lowThresholdPct: "20" })
  const [receiveForm, setReceiveForm] = useState({ litresReceived: "", pricePerLitre: "", supplierId: "", deliveryNote: "", invoiceRef: "", purchaseOrderId: "", freightAmount: "", freightNote: "" })
  const [dipForm, setDipForm]       = useState({ actualLitres: "", readBy: "", notes: "" })
  const [dipResult, setDipResult]   = useState<DipResult | null>(null)
  const canDip = usePermissions(["FUEL_MANAGE", "FUEL_DIP_RECORD"])
  // Writes need the operations permission on the server; hide the buttons from read-only users instead of letting them hit a 403.
  const canOps = usePermissions(["FUEL_MANAGE", "FUEL_OPERATIONS_MANAGE"])

  const { data: tanks = [], isLoading } = useQuery<Tank[]>({
    queryKey: ["tanks"],
    queryFn: async () => unwrapList(await apiClient.get("/api/v1/fuel/tanks")),
  })

  // FIX: "no tank capacity/utilization forecasting" gap — one batch call for
  // every tank's "days until empty" forecast, not one call per tank card.
  const { data: forecasts = [] } = useQuery<any[]>({
    queryKey: ["tank-utilization-forecasts"],
    queryFn: async () => unwrapList(await apiClient.get("/api/v1/fuel/tanks/utilization-forecast")),
  })
  const forecastByTank = Object.fromEntries(forecasts.map((f: any) => [f.tankId, f]))

  const { data: suppliers = [] } = useQuery<Supplier[]>({
    queryKey: ["fuel-suppliers"],
    queryFn: async () => unwrapList(await apiClient.get("/api/v1/fuel/suppliers")),
  })

  const dipHistory = useQuery<DipReading[]>({
    queryKey: ["dip-readings", expanded],
    queryFn: async () => expanded ? unwrapPage(await apiClient.get(`/api/v1/fuel/tanks/${expanded}/dip-readings?size=10`)) : [],
    enabled: !!expanded,
  })

  const createTank = useMutation({
    mutationFn: (body: any) => apiClient.post("/api/v1/fuel/tanks", body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["tanks"] }); setShowAdd(false); setTankForm({ name: "", fuelType: "DIESEL", capacityLitres: "", location: "", lowThresholdPct: "20" }); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create tank"),
  })

    const [showEdit, setShowEdit] = useState<Tank | null>(null)
  const [editForm, setEditForm] = useState({ name: "", fuelType: "DIESEL", capacityLitres: "", location: "", lowThresholdPct: "20" })

  const updateTank = useMutation({
    mutationFn: ({ id, body }: { id: string; body: any }) => apiClient.put(`/api/v1/fuel/tanks/${id}`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["tanks"] }); setShowEdit(null); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to update tank"),
  })

  const deactivateTank = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/fuel/tanks/${id}/deactivate`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["tanks"] }),
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to deactivate tank"),
  })

  const openEdit = (tank: Tank) => {
    setEditForm({ name: tank.name, fuelType: tank.fuelType, capacityLitres: String(tank.capacityLitres), location: tank.location || "", lowThresholdPct: tank.lowThresholdPct != null ? String(tank.lowThresholdPct) : "20" })
    setError("")
    setShowEdit(tank)
  }

  const { data: poRaw } = useQuery({
    queryKey: ["fuel-purchase-orders"], enabled: !!showReceive,
    queryFn: async () => { const r = await apiClient.get("/api/v1/fuel/purchase-orders"); return r.data?.data ?? r.data ?? [] },
  })
  const openPOs = ((Array.isArray(poRaw) ? poRaw : []) as any[]).filter(p =>
    (p.status === "ORDERED" || p.status === "PART_RECEIVED") && showReceive && p.fuelType === showReceive.fuelType && (!receiveForm.supplierId || p.supplierId === receiveForm.supplierId))

  const receiveFuel = useMutation({
    mutationFn: ({ tankId, body }: { tankId: string; body: any }) =>
      apiClient.post(`/api/v1/fuel/tanks/${tankId}/receive`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["tanks"] }); qc.invalidateQueries({ queryKey: ["receipts"] }); setShowReceive(null); setReceiveForm({ litresReceived: "", pricePerLitre: "", supplierId: "", deliveryNote: "", invoiceRef: "", purchaseOrderId: "", freightAmount: "", freightNote: "" }); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to receive fuel"),
  })

  const [prefilled, setPrefilled] = useState(false)

  // FIX: "no reorder-point automation" — the Receive button used to open a blank
  // form every time. This fetches a suggestion (top-up-to-capacity quantity,
  // plus the tank's last supplier and price) and pre-fills the form with it —
  // still fully editable, just not a blank slate.
  // FIX: "no dip-variance/reconciliation report PDF" gap — only the in-app
  // dip history list existed before; this is the exportable document a
  // depot manager can hand to ops/security when investigating a suspected
  // theft or leak. Downloads via blob (not a raw href) so it goes through
  // the same auth-aware apiClient as every other request.
  const downloadReconciliationReport = async (tank: Tank) => {
    const r = await apiClient.get(`/api/v1/fuel/tanks/${tank.id}/reconciliation-report`, { responseType: "blob" })
    const url = window.URL.createObjectURL(new Blob([r.data]))
    const link = document.createElement("a")
    link.href = url
    link.download = `reconciliation-${tank.name.replace(/[^a-zA-Z0-9]+/g, "-")}.pdf`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  }

  const openReceive = async (tank: Tank) => {
    setError("")
    setPrefilled(false)
    try {
      const r = await apiClient.get(`/api/v1/fuel/tanks/${tank.id}/reorder-suggestion`)
      const s = r.data?.data ?? r.data
      setReceiveForm({
        litresReceived: s?.suggestedLitres != null ? String(s.suggestedLitres) : "",
        pricePerLitre: s?.lastPricePerLitre != null ? String(s.lastPricePerLitre) : "",
        supplierId: s?.lastSupplierId ?? "",
        deliveryNote: "",
        invoiceRef: "",
        purchaseOrderId: "",
        freightAmount: "",
        freightNote: "",
      })
      setPrefilled(!!(s?.suggestedLitres || s?.lastSupplierId))
    } catch {
      // Suggestion is a convenience, not a requirement — fall back to a blank form
      // rather than blocking the receive flow if the endpoint has a hiccup.
      setReceiveForm({ litresReceived: "", pricePerLitre: "", supplierId: "", deliveryNote: "", invoiceRef: "", purchaseOrderId: "", freightAmount: "", freightNote: "" })
    }
    setShowReceive(tank)
  }

  const recordDip = useMutation({
    mutationFn: ({ tankId, body }: { tankId: string; body: any }) =>
      apiClient.post(`/api/v1/fuel/tanks/${tankId}/dip-readings`, body),
    onSuccess: (r: any) => { qc.invalidateQueries({ queryKey: ["tanks"] }); qc.invalidateQueries({ queryKey: ["dip-readings", expanded] }); setDipForm({ actualLitres: "", readBy: "", notes: "" }); setDipResult(toDipResult(r?.data?.data ?? r?.data)); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to record dip reading"),
  })

  const totalCapacity = (tanks as Tank[]).reduce((s, t) => s + t.capacityLitres, 0)
  const totalStock    = (tanks as Tank[]).reduce((s, t) => s + t.currentLitres, 0)
  const lowCount      = (tanks as Tank[]).filter(t => t.low).length

  const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box" as const, outline: "none" }
  const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
  const sel: React.CSSProperties = { ...inp, background: "var(--hf-surface)" }

  return (
    <div>
      {/* Low stock alert */}
      {lowCount > 0 && (
        <div style={{ marginBottom: 18, padding: "12px 16px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 10, display: "flex", alignItems: "center", gap: 10 }}>
          <AlertTriangle size={17} style={{ color: 'var(--hf-danger-text)', flexShrink: 0 }} />
          <div>
            <div style={{ fontWeight: 700, fontSize: 13, color: "var(--hf-danger-text)" }}>Low Stock</div>
            <div style={{ fontSize: 12, color: "var(--hf-danger-text-strong)" }}>{(tanks as Tank[]).filter(t => t.low).map(t => `${t.name} (${Number(t.currentLitres).toLocaleString()} L)`).join(", ")} — receive stock soon</div>
          </div>
        </div>
      )}

      {(tanks as Tank[]).length > 0 && (() => {
        const list = tanks as Tank[]
        const stock = list.reduce((n, t) => n + Number(t.currentLitres ?? 0), 0)
        const cap = list.reduce((n, t) => n + Number(t.capacityLitres ?? 0), 0)
        const low = list.filter(t => t.low).length
        return (
          <div style={{ marginBottom: 18 }}>
            <KpiGrid>
              <KpiTile label="Total stock" tone="blue" icon={Droplets} value={`${stock.toLocaleString()} L`} hint={cap > 0 ? `${((stock / cap) * 100).toFixed(0)}% of ${cap.toLocaleString()} L` : undefined} />
              <KpiTile label="Tanks" tone="violet" icon={Droplets} value={list.length} hint={`${new Set(list.map(t => t.fuelType)).size} fuel type(s)`} />
              <KpiTile label="Free capacity" tone="green" icon={Droplets} value={`${Math.max(0, cap - stock).toLocaleString()} L`} />
              <KpiTile label="Low tanks" tone={low > 0 ? "red" : "slate"} icon={AlertTriangle} value={low} hint={low > 0 ? "Receive stock" : "All above threshold"} />
            </KpiGrid>
          </div>
        )
      })()}

      {/* Toolbar */}
      <div style={{ display: "flex", justifyContent: "flex-end", marginBottom: 16 }}>
        {canOps && (
        <button onClick={() => { setShowAdd(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 7, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={15} /> Add Tank
        </button>
        )}
      </div>

      {isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading tanks...</div>
      ) : (tanks as Tank[]).length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Droplets size={40} style={{ margin: "0 auto 12px", opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No tanks registered</div>
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 12 }}>
          {(tanks as Tank[]).map(tank => {
            const cfg      = FUEL_COLORS[tank.fuelType] ?? FUEL_COLORS.OTHER
            const pct      = Math.min(100, Math.max(0, tank.fillPercentage ?? 0))
            const isOpen   = expanded === tank.id
            const dips     = (dipHistory.data ?? []) as DipReading[]
            const negDip   = dips.find(d => d.hasNegativeVariance)

            return (
              <div key={tank.id} style={{ border: `1px solid ${tank.low ? "var(--hf-danger-border)" : "var(--hf-border)"}`, borderRadius: 12, overflow: "hidden" }}>
                <div style={{ padding: "18px 20px", background: "var(--hf-surface)" }}>
                  <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", marginBottom: 14 }}>
                    <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
                      <div style={{ width: 42, height: 42, borderRadius: 10, background: cfg.bg, display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                        <Droplets size={20} style={{ color: cfg.color }} />
                      </div>
                      <div>
                        <div style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)" }}>{tank.name}</div>
                        <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{tank.fuelType}{tank.location ? ` · ${tank.location}` : ""}</div>
                      </div>
                      {tank.low && (
                        <span style={{ display: "flex", alignItems: "center", gap: 4, background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", padding: "3px 9px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                          <AlertTriangle size={10} /> LOW
                        </span>
                      )}
                      {negDip && isOpen && (
                        <span style={{ display: "flex", alignItems: "center", gap: 4, background: "var(--hf-orange-soft)", color: "var(--hf-orange-text)", padding: "3px 9px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>
                          <AlertCircle size={10} /> VARIANCE
                        </span>
                      )}
                    </div>
                                        <div style={{ display: "flex", gap: 8, alignItems: "center" }}>
                      {canOps && (
                      <button onClick={() => openReceive(tank)}
                        style={{ background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, padding: "6px 14px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                        + Receive
                      </button>
                      )}
                      {canDip && (
                      <button onClick={() => { setShowDip(tank); setDipResult(null); setDipForm({ actualLitres: "", readBy: "", notes: "" }); setError("") }}
                        style={{ background: "var(--hf-surface)", color: "var(--hf-text-tertiary)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "6px 14px", fontSize: 13, cursor: "pointer" }}>
                        Dip Reading
                      </button>
                      )}
                      {canOps && (
                      <button onClick={() => openEdit(tank)}
                        style={{ background: "var(--hf-surface)", color: "var(--hf-text-tertiary)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "6px 14px", fontSize: 13, cursor: "pointer" }}>
                        Edit
                      </button>
                      )}
                      {canOps && (
                      <button onClick={() => { if (window.confirm(`Deactivate ${tank.name}? It will no longer appear in tank lists.`)) deactivateTank.mutate(tank.id) }}
                        style={{ background: "var(--hf-surface)", color: "var(--hf-danger-text)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, padding: "6px 14px", fontSize: 13, cursor: "pointer" }}>
                        Deactivate
                      </button>
                      )}
                      <button onClick={() => setExpanded(isOpen ? null : tank.id)}
                        style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}>
                        {isOpen ? <ChevronUp size={18} /> : <ChevronDown size={18} />}
                      </button>
                    </div>
                  </div>

                  {/* Fill bar */}
                  <div>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
                      <span style={{ fontSize: 13, color: "var(--hf-text-tertiary)", fontWeight: 500 }}>
                        {Number(tank.currentLitres).toLocaleString()} L
                        <span style={{ color: "var(--hf-text-faint)", fontWeight: 400 }}> / {Number(tank.capacityLitres).toLocaleString()} L</span>
                      </span>
                      <span style={{ fontSize: 13, fontWeight: 700, color: tank.low ? "var(--hf-danger-text)" : cfg.color }}>{pct.toFixed(1)}%</span>
                    </div>
                    <div style={{ height: 10, background: "var(--hf-surface-sunken)", borderRadius: 99, overflow: "hidden" }}>
                      <div style={{ height: "100%", borderRadius: 99, width: `${pct}%`,
                        background: tank.low ? "linear-gradient(90deg, var(--hf-danger), color-mix(in srgb, var(--hf-danger) 60%, var(--hf-surface)))" : `linear-gradient(90deg,${cfg.color},color-mix(in srgb, ${cfg.color} 53%, transparent))`,
                        transition: "width 0.5s ease" }} />
                    </div>
                    <div style={{ display: "flex", justifyContent: "space-between", fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>
                      <span>Available space: {(Number(tank.capacityLitres) - Number(tank.currentLitres)).toLocaleString()} L</span>
                      {tank.low && <span style={{ color: "var(--hf-danger-text)" }}>Below threshold</span>}
                    </div>
                    {(() => {
                      const f = forecastByTank[tank.id]
                      if (!f) return null
                      if (!f.hasSufficientData) {
                        return <div style={{ fontSize: 11, color: "var(--hf-text-disabled)", marginTop: 6 }}>Not enough history yet to forecast usage (needs about a week of stock leaving the tank)</div>
                      }
                      const urgent = f.daysUntilEmpty != null && f.daysUntilEmpty <= 14
                      return (
                        <div style={{ fontSize: 11, color: urgent ? "var(--hf-warning-text)" : "var(--hf-text-muted)", marginTop: 6, fontWeight: urgent ? 700 : 400 }}>
                          ~{f.daysUntilEmpty} day{f.daysUntilEmpty === 1 ? "" : "s"} until empty at current usage
                          <span style={{ color: "var(--hf-text-faint)", fontWeight: 400 }}> ({Number(f.avgDailyLitres).toFixed(0)} L/day avg, last {f.lookbackDays}d)</span>
                        </div>
                      )
                    })()}
                  </div>
                </div>

                {/* Expanded — dip reading history */}
                {isOpen && (
                  <div style={{ borderTop: "1px solid var(--hf-border-subtle)", padding: "16px 20px", background: "var(--hf-surface-muted)" }}>
                    <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 12 }}>
                      <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase" as const, letterSpacing: "0.06em" }}>Dip Reading History</div>
                      <button onClick={() => downloadReconciliationReport(tank)}
                        style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: "5px 10px", fontSize: 12, fontWeight: 600, color: "var(--hf-accent-text)", cursor: "pointer" }}>
                        <Download size={12} /> Reconciliation report (PDF)
                      </button>
                    </div>
                    {dipHistory.isLoading ? (
                      <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading...</div>
                    ) : dips.length === 0 ? (
                      <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No dip readings recorded yet.</div>
                    ) : (
                      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
                        {dips.map(d => (
                          <div key={d.id} style={{ display: "flex", alignItems: "center", gap: 14, padding: "8px 12px", background: d.hasNegativeVariance ? "var(--hf-danger-soft)" : "var(--hf-surface)", border: `1px solid ${d.hasNegativeVariance ? "var(--hf-danger-border)" : "var(--hf-border)"}`, borderRadius: 8, fontSize: 13 }}>
                            <div style={{ flex: 1 }}>
                              <span style={{ fontWeight: 600, color: "var(--hf-text)" }}>{Number(d.actualLitres).toLocaleString()} L actual</span>
                              <span style={{ color: "var(--hf-text-faint)", marginLeft: 8 }}>vs {Number(d.calculatedLitres).toLocaleString()} L system</span>
                            </div>
                            <div style={{ fontWeight: 700, color: d.hasNegativeVariance ? "var(--hf-danger-text)" : "var(--hf-success-text-strong)" }}>
                              {d.hasNegativeVariance ? "−" : "+"}{Math.abs(Number(d.varianceLitres)).toFixed(1)} L
                            </div>
                            {d.hasNegativeVariance && <span style={{ fontSize: 10, fontWeight: 700, background: "var(--hf-danger-soft)", color: "var(--hf-danger-text)", padding: "1px 7px", borderRadius: 20 }}>INVESTIGATE</span>}
                            <div style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{fmtDate(d.readAt)}{d.readBy ? ` · ${d.readBy}` : ""}</div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            )
          })}
        </div>
      )}

      {/* Add Tank Modal */}
      {showAdd && (
        <Overlay onClose={() => { setShowAdd(false); setError("") }}>
          <MHead title="Add Fuel Tank" onClose={() => { setShowAdd(false); setError("") }} />
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
            <div style={{ gridColumn: "1 / -1" }}>
              <label style={lbl}>Tank Name *</label>
              <input autoFocus value={tankForm.name} onChange={e => setTankForm(f => ({ ...f, name: e.target.value }))} placeholder='e.g. "Main Diesel Tank — Depot A"' style={inp} />
            </div>
            <div>
              <label style={lbl}>Fuel Type</label>
              <select value={tankForm.fuelType} onChange={e => setTankForm(f => ({ ...f, fuelType: e.target.value }))} style={sel}>
                {["DIESEL","PETROL","PARAFFIN","GAS","OTHER"].map(t => <option key={t}>{t}</option>)}
              </select>
            </div>
            <div>
              <label style={lbl}>Capacity (litres) *</label>
              <input type="number" value={tankForm.capacityLitres} onChange={e => setTankForm(f => ({ ...f, capacityLitres: e.target.value }))} placeholder="10000" style={inp} />
            </div>
            <div>
              <label style={lbl}>Location</label>
              <input value={tankForm.location} onChange={e => setTankForm(f => ({ ...f, location: e.target.value }))} placeholder="Depot Bay 1" style={inp} />
            </div>
            <div>
              <label style={lbl}>Low threshold (%)</label>
              <input type="number" value={tankForm.lowThresholdPct} onChange={e => setTankForm(f => ({ ...f, lowThresholdPct: e.target.value }))} placeholder="20" style={inp} />
              <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 3 }}>Alert when level falls below this percentage</div>
            </div>
          </div>
          {error && <ErrBanner msg={error} />}
          <MFoot onCancel={() => { setShowAdd(false); setError("") }}
                onSubmit={() => createTank.mutate({ name: tankForm.name, fuelType: tankForm.fuelType, capacityLitres: Number(tankForm.capacityLitres), location: tankForm.location || null, lowThresholdPct: tankForm.lowThresholdPct ? Number(tankForm.lowThresholdPct) : null })}
            loading={createTank.isPending} label="Create Tank"
            disabled={!tankForm.name || !tankForm.capacityLitres} />
        </Overlay>
      )}

      
      {/* Edit Tank Modal */}
      {showEdit && (
        <Overlay onClose={() => { setShowEdit(null); setError("") }}>
          <MHead title={`Edit Tank — ${showEdit.name}`} onClose={() => { setShowEdit(null); setError("") }} />
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
            <div style={{ gridColumn: "1 / -1" }}>
              <label style={lbl}>Tank Name *</label>
              <input autoFocus value={editForm.name} onChange={e => setEditForm(f => ({ ...f, name: e.target.value }))} style={inp} />
            </div>
            <div>
              <label style={lbl}>Fuel Type</label>
              <select value={editForm.fuelType} onChange={e => setEditForm(f => ({ ...f, fuelType: e.target.value }))} style={sel}>
                {["DIESEL","PETROL","PARAFFIN","GAS","OTHER"].map(t => <option key={t}>{t}</option>)}
              </select>
            </div>
            <div>
              <label style={lbl}>Capacity (litres) *</label>
              <input type="number" value={editForm.capacityLitres} onChange={e => setEditForm(f => ({ ...f, capacityLitres: e.target.value }))} style={inp} />
            </div>
            <div>
              <label style={lbl}>Location</label>
              <input value={editForm.location} onChange={e => setEditForm(f => ({ ...f, location: e.target.value }))} style={inp} />
            </div>
            <div>
              <label style={lbl}>Low threshold (%)</label>
              <input type="number" value={editForm.lowThresholdPct} onChange={e => setEditForm(f => ({ ...f, lowThresholdPct: e.target.value }))} style={inp} />
            </div>
          </div>
          {error && <ErrBanner msg={error} />}
          <MFoot onCancel={() => { setShowEdit(null); setError("") }}
            onSubmit={() => updateTank.mutate({ id: showEdit.id, body: { name: editForm.name, fuelType: editForm.fuelType, capacityLitres: Number(editForm.capacityLitres), location: editForm.location || null, lowThresholdPct: editForm.lowThresholdPct ? Number(editForm.lowThresholdPct) : null } })}
            loading={updateTank.isPending} label="Save Changes"
            disabled={!editForm.name || !editForm.capacityLitres} />
        </Overlay>
      )}

      {/* Receive Fuel Modal */}
      {showReceive && (
        <Overlay onClose={() => { setShowReceive(null); setError("") }}>
          <MHead title={`Receive Fuel — ${showReceive.name}`} onClose={() => { setShowReceive(null); setError("") }} />
          {prefilled && (
            <div style={{ marginBottom: 14, padding: "10px 14px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", borderRadius: 8, fontSize: 12, color: "var(--hf-success-text-strong)" }}>
              Pre-filled to top up to capacity{receiveForm.supplierId ? ", using the last supplier for this tank" : ""} — feel free to adjust.
            </div>
          )}
          <div style={{ marginBottom: 14, padding: "10px 14px", background: "var(--hf-sky-soft)", border: "1px solid var(--hf-sky-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-sky-text-strong)" }}>
            Available space: <strong>{(Number(showReceive.capacityLitres) - Number(showReceive.currentLitres)).toLocaleString()} L</strong>
          </div>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
            <div>
              <label style={lbl}>Litres Received *</label>
              <input autoFocus type="number" value={receiveForm.litresReceived} onChange={e => setReceiveForm(f => ({ ...f, litresReceived: e.target.value }))} placeholder="5000" style={inp} />
            </div>
            <div>
              <label style={lbl}>Price per Litre (R) *</label>
              <input type="number" step="0.001" value={receiveForm.pricePerLitre} onChange={e => setReceiveForm(f => ({ ...f, pricePerLitre: e.target.value }))} placeholder="22.850" style={inp} />
            </div>
            <div>
              <label style={lbl}>Supplier</label>
              <select value={receiveForm.supplierId} onChange={e => setReceiveForm(f => ({ ...f, supplierId: e.target.value }))} style={sel}>
                <option value="">Select supplier...</option>
                {(suppliers as Supplier[]).map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </div>
            <div>
              <label style={lbl}>Delivery Note</label>
              <input value={receiveForm.deliveryNote} onChange={e => setReceiveForm(f => ({ ...f, deliveryNote: e.target.value }))} placeholder="DN-20260510-001" style={inp} />
            </div>
            {openPOs.length > 0 && (
              <div style={{ gridColumn: "1 / -1" }}>
                <label style={lbl}>Against purchase order</label>
                <select aria-label="Purchase order" value={receiveForm.purchaseOrderId} style={sel} onChange={e => {
                  const po = openPOs.find(p => p.id === e.target.value)
                  setReceiveForm(f => ({ ...f, purchaseOrderId: e.target.value, supplierId: po ? po.supplierId : f.supplierId, pricePerLitre: po && !f.pricePerLitre ? String(po.pricePerLitre) : f.pricePerLitre }))
                }}>
                  <option value="">Not against an order</option>
                  {openPOs.map(p => <option key={p.id} value={p.id}>{p.poNumber} · {p.supplierName} · {Number(p.litresOutstanding).toLocaleString()} L outstanding</option>)}
                </select>
              </div>
            )}
            <div>
              <label style={lbl}>Inbound freight (R, total)</label>
              <input aria-label="Inbound freight" type="number" step="0.01" min="0" value={receiveForm.freightAmount} onChange={e => setReceiveForm(f => ({ ...f, freightAmount: e.target.value }))} placeholder="Optional" style={inp} />
            </div>
            <div>
              <label style={lbl}>Freight note</label>
              <input aria-label="Freight note" maxLength={200} value={receiveForm.freightNote} onChange={e => setReceiveForm(f => ({ ...f, freightNote: e.target.value }))} placeholder="Carrier invoice no." style={inp} />
            </div>
            <div style={{ gridColumn: "1 / -1" }}>
              <label style={lbl}>Invoice Reference</label>
              <input value={receiveForm.invoiceRef} onChange={e => setReceiveForm(f => ({ ...f, invoiceRef: e.target.value }))} placeholder="SASOL-INV-8834" style={inp} />
            </div>
          </div>
          {receiveForm.litresReceived && receiveForm.pricePerLitre && (
            <div style={{ marginTop: 12, padding: "10px 14px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", borderRadius: 8, fontSize: 13, color: "var(--hf-success-text-strong)", fontWeight: 600 }}>
              Total cost: {fmtR(Number(receiveForm.litresReceived) * Number(receiveForm.pricePerLitre))}
              {landedText(receiveForm.litresReceived, receiveForm.pricePerLitre, receiveForm.freightAmount) && (
                <div style={{ fontWeight: 500, fontSize: 12, marginTop: 4 }}>The tank's cost will be built from {landedText(receiveForm.litresReceived, receiveForm.pricePerLitre, receiveForm.freightAmount)}. The supplier's price and total above stay as charged.</div>
              )}
            </div>
          )}
          {validateFreight(receiveForm.freightAmount) && <ErrBanner msg={validateFreight(receiveForm.freightAmount) as string} />}
          {error && <ErrBanner msg={error} />}
          <MFoot onCancel={() => { setShowReceive(null); setError("") }}
            onSubmit={() => receiveFuel.mutate({ tankId: showReceive.id, body: { litresReceived: Number(receiveForm.litresReceived), pricePerLitre: Number(receiveForm.pricePerLitre), receivedAt: new Date().toISOString(), supplierId: receiveForm.supplierId || null, purchaseOrderId: receiveForm.purchaseOrderId || null, deliveryNote: receiveForm.deliveryNote || null, invoiceRef: receiveForm.invoiceRef || null, freightAmount: receiveForm.freightAmount.trim() === "" ? null : Number(receiveForm.freightAmount), freightNote: receiveForm.freightNote.trim() || null } })}
            loading={receiveFuel.isPending} label="Receive Fuel"
            disabled={!receiveForm.litresReceived || !receiveForm.pricePerLitre || !!validateFreight(receiveForm.freightAmount)} />
        </Overlay>
      )}

      {/* Dip Reading Modal: blind (audit E3). The book level is shown only after the reading is saved. */}
      {showDip && (
        <Overlay onClose={() => { setShowDip(null); setDipResult(null); setError("") }}>
          <MHead title={`Dip Reading — ${showDip.name}`} onClose={() => { setShowDip(null); setDipResult(null); setError("") }} />
          {dipResult ? (() => {
            const o = dipOutcome(dipResult)
            const colour = o.tone === "short" ? "var(--hf-danger-text)" : o.tone === "over" ? "var(--hf-warning-text, var(--hf-text))" : "var(--hf-success-text-strong)"
            return (
              <>
                <div style={{ padding: "14px 16px", background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, lineHeight: 1.7 }}>
                  <div>Reading saved: <strong>{o.measured}</strong></div>
                  <div>Book level: <strong>{o.book}</strong></div>
                  <div style={{ color: colour, fontWeight: 600 }}>{o.difference}</div>
                </div>
                <div style={{ display: "flex", justifyContent: "flex-end", marginTop: 16 }}>
                  <button onClick={() => { setShowDip(null); setDipResult(null) }}
                    style={{ background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, padding: "8px 20px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                    Done
                  </button>
                </div>
              </>
            )
          })() : (
            <>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
                <div>
                  <label style={lbl}>Actual Litres (physical dip) *</label>
                  <input autoFocus type="number" value={dipForm.actualLitres} onChange={e => setDipForm(f => ({ ...f, actualLitres: e.target.value }))} placeholder="Litres you measured" style={{ ...inp, fontSize: 18, fontWeight: 700 }} />
                </div>
                <div>
                  <label style={lbl}>Read By</label>
                  <input value={dipForm.readBy} onChange={e => setDipForm(f => ({ ...f, readBy: e.target.value }))} placeholder="James Dlamini" style={inp} />
                </div>
                <div style={{ gridColumn: "1 / -1" }}>
                  <label style={lbl}>Notes</label>
                  <input value={dipForm.notes} onChange={e => setDipForm(f => ({ ...f, notes: e.target.value }))} placeholder="End of day reading / shift handover" style={inp} />
                </div>
              </div>
              {error && <ErrBanner msg={error} />}
              <MFoot onCancel={() => { setShowDip(null); setError("") }}
                onSubmit={() => {
                  const bad = validateDipLitres(dipForm.actualLitres, showDip.capacityLitres)
                  if (bad) { setError(bad); return }
                  recordDip.mutate({ tankId: showDip.id, body: dipBody(dipForm.actualLitres, new Date().toISOString(), dipForm.readBy, dipForm.notes) })
                }}
                loading={recordDip.isPending} label="Record Reading"
                disabled={!dipForm.actualLitres} />
            </>
          )}
        </Overlay>
      )}
    </div>
  )
}

function Overlay({ onClose: _onClose, children }: { onClose: () => void; children: React.ReactNode }) {
  return (
    <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
      <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 560, maxHeight: "90vh", overflowY: "auto", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>{children}</div>
    </div>
  )
}
function MHead({ title, onClose }: { title: string; onClose: () => void }) {
  return <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}><h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>{title}</h3><button onClick={onClose} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button></div>
}
function MFoot({ onCancel, onSubmit, loading, label, disabled = false }: { onCancel: () => void; onSubmit: () => void; loading: boolean; label: string; disabled?: boolean }) {
  return <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}><button onClick={onCancel} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button><button onClick={onSubmit} disabled={loading || disabled} style={{ padding: "9px 22px", background: loading || disabled ? "var(--hf-text-faint)" : "var(--hf-accent)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: loading || disabled ? "not-allowed" : "pointer" }}>{loading ? "Saving..." : label}</button></div>
}
function ErrBanner({ msg }: { msg: string }) {
  return <div style={{ marginTop: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{msg}</div>
}
