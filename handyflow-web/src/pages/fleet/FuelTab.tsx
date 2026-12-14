// src/pages/fleet/FuelTab.tsx
import VehicleLink from "./VehicleLink"
import ModalKeys from "./ModalKeys"
import LoadFailed from "./LoadFailed"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useIdempotencyKey } from "./idempotency"
import { Plus, X, AlertCircle } from "lucide-react"
import { errorMessage, fetchAllPages } from "./apiShape"
import FleetFuelLog from "./FleetFuelLog"
import { Pager, SearchBox } from "./ListControls"
import { useListView } from "./listKit"
import { useFleetCan } from "./useFleetCan"

interface VehicleOption { id: string; registration: string; make: string; model: string; currentOdometer: number | null }
interface FuelLog { id: string; filledAt: string; litres: number; pricePerLitre: number | null; totalCost: number | null; odometerAtFillup: number | null; station: string | null; receiptRef: string | null; fullTank: boolean; projectId?: string | null }
interface FuelBody { filledAt: string; litres: number; pricePerLitre: number | null; totalCost: number | null; odometerAtFillup: number | null; station: string | null; receiptRef: string | null; fullTank: boolean; projectId?: string | null; projectBudgetLineId?: string | null }
const fmtDate = (d: string) => new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const fmtR    = (n: number | null | undefined) => n != null ? `R ${Number(n).toFixed(2)}` : "—"

const EMPTY_FORM = { filledAt: new Date().toISOString().split("T")[0], litres: "", pricePerLitre: "", totalCost: "", odometerAtFillup: "", station: "", receiptRef: "", fullTank: true, projectId: "", projectBudgetLineId: "" }

export default function FuelTab() {
  const qc = useQueryClient()
  const [selectedVehicle, setSelectedVehicle] = useState("")
  const [modalVehicle, setModalVehicle]       = useState("")   // the vehicle chosen inside the form when no vehicle is selected on the page
  const [showAdd, setShowAdd]                 = useState(false)
  const can = useFleetCan("fuel")
  const [form, setForm]                       = useState(EMPTY_FORM)
  const [apiError, setApiError]               = useState("")

  const { data: vehicles = [] } = useQuery<VehicleOption[]>({
    queryKey: ["fleet-vehicles"],
    queryFn: async () => (await fetchAllPages<VehicleOption>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items,
  })

  const { data: logs = [], isLoading, isError: loadFailed, refetch: reload } = useQuery<FuelLog[]>({
    queryKey: ["fleet-fuel", selectedVehicle],
    queryFn: async () => selectedVehicle ? (await fetchAllPages<FuelLog>(u => apiClient.get(u), `/api/v1/fleet/vehicles/${selectedVehicle}/fuel`)).items : [],
    enabled: !!selectedVehicle,
  })

  const targetId = selectedVehicle || modalVehicle

  const fuelKey = useIdempotencyKey()
  interface CostTarget { projectId: string; projectNumber: string; projectName: string; lines: { id: string; label: string }[] }
  const { data: costTargets = [] } = useQuery<CostTarget[]>({
    queryKey: ["fleet-fuel-project-targets"],
    enabled: showAdd,
    staleTime: 60_000,
    retry: false,
    queryFn: async () => { const r = await apiClient.get("/api/v1/projects/cost-targets"); return r.data?.data ?? r.data ?? [] },
  })
  const logFuel = useMutation({
    mutationFn: (body: FuelBody) => apiClient.post(`/api/v1/fleet/vehicles/${targetId}/fuel`, body, fuelKey.config()),
    // FIX: previously only invalidated fleet-fuel. Confirmed via
    // FleetService.logFuel() that logging a fill-up can also advance the
    // vehicle's currentOdometer (when odometerAtFillup exceeds the stored
    // reading) and flip dueForService — the exact same side effect
    // endTrip() has, and the exact same reason ServicesTab.tsx's own
    // addService mutation already invalidates fleet-vehicles too. Without
    // this, the vehicle list, dashboard KPIs, and service-due badges could
    // all show a stale odometer/status until something unrelated happened
    // to refetch them.
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["fleet-fuel", targetId] })
      qc.invalidateQueries({ queryKey: ["fleet", "fuel-log"] })
      qc.invalidateQueries({ queryKey: ["fleet-vehicles"] })
      // Fuel cost feeds directly into FleetCostService.summarize()'s
      // totalFuelCost/costPerKm — FleetDashboard.tsx's cost-per-km table
      // would go stale the same way the vehicle list would without this.
      qc.invalidateQueries({ queryKey: ["fleet-cost-summary"] })
      fuelKey.renew()
      setShowAdd(false); setForm(EMPTY_FORM); setApiError("")
    },
    onError: (e: unknown) => { fuelKey.afterError(e); setApiError(errorMessage(e, "Failed to log fuel")) },
  })

  const selectedVehicleObj = vehicles.find(v => v.id === targetId)
  const view = useListView(logs, l => [l.station, l.receiptRef, l.filledAt].filter(Boolean).join(" "))
  const totalLitres = logs.reduce((s, l) => s + Number(l.litres ?? 0), 0)
  const totalCost   = logs.reduce((s, l) => s + Number(l.totalCost ?? 0), 0)

  // Auto-compute totalCost or pricePerLitre
  const computedTotal = form.litres && form.pricePerLitre ? (Number(form.litres) * Number(form.pricePerLitre)).toFixed(2) : ""

  const inp: React.CSSProperties = { width: "100%", padding: "9px 12px", boxSizing: "border-box" as const, border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 14, outline: "none" }
  const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 12 }}>
          <label style={{ fontSize: 14, fontWeight: 500, color: "var(--hf-text-secondary)" }}>Vehicle:</label>
          <select aria-label="Vehicle" value={selectedVehicle} onChange={e => setSelectedVehicle(e.target.value)}
            style={{ padding: "9px 14px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, background: "var(--hf-surface)", minWidth: 300, outline: "none" }}>
            <option value="">All vehicles</option>
            {vehicles.map(v => <option key={v.id} value={v.id}>{v.registration} — {v.make} {v.model}</option>)}
          </select>
          {selectedVehicle && <VehicleLink vehicleId={selectedVehicle} registration={vehicles.find(v => v.id === selectedVehicle)?.registration} label="Open vehicle page →" tab="Fuel & Usage" style={{ fontSize: 13, textDecoration: "none", color: "var(--hf-primary-text)", fontWeight: 600 }} />}
        </div>
                  {can && <button onClick={() => { setShowAdd(true); setApiError(""); setModalVehicle(""); setForm({ ...EMPTY_FORM, odometerAtFillup: String(vehicles.find(v => v.id === selectedVehicle)?.currentOdometer ?? "") }) }}
            style={{ display: "flex", alignItems: "center", gap: 7, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
            <Plus size={15} /> Log Fill-Up
          </button>}
      </div>

      {/* Summary stats */}
      {selectedVehicle && logs.length > 0 && (
        <div style={{ display: "flex", gap: 12, marginBottom: 20 }}>
          {[
            { label: "Fill-ups",       value: logs.length,                                     color: "var(--hf-primary-text)" },
            { label: "Total litres",   value: `${totalLitres.toFixed(1)} L`,                   color: "var(--hf-accent-text)" },
            { label: "Total cost",     value: `R ${totalCost.toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`, color: "var(--hf-danger-text)" },
            { label: "Avg cost/litre", value: totalLitres > 0 ? `R ${(totalCost/totalLitres).toFixed(3)}/L` : "—", color: "var(--hf-warning-text)" },
          ].map(s => (
            <div key={s.label} style={{ flex: 1, background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 16px" }}>
              <div style={{ fontSize: s.label.length > 12 ? 15 : 20, fontWeight: 700, color: s.color }}>{s.value}</div>
              <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginTop: 2 }}>{s.label}</div>
            </div>
          ))}
        </div>
      )}

      {!selectedVehicle ? (
        <FleetFuelLog />
      ) : loadFailed ? <LoadFailed what="the fuel log" onRetry={() => reload()} /> : isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading fuel log...</div>
      ) : logs.length === 0 ? (
        <div style={{ textAlign: "center", padding: "40px 20px", color: "var(--hf-text-faint)", border: "1px dashed var(--hf-border)", borderRadius: 12 }}>
          No fuel records for this vehicle yet.
        </div>
      ) : (
        <>
        <div style={{ marginBottom: 10 }}><SearchBox value={view.search} onChange={view.setSearch} label="Search fill-ups" placeholder="Search station, receipt or date" /></div>
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 14 }}>
            <thead>
              <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border)" }}>
                {["Date","Odometer","Litres","Price/L","Total","Station","Receipt","Full Tank"].map(h => (
                  <th key={h} style={{ padding: "11px 16px", textAlign: "left", fontWeight: 700, fontSize: 11, color: "var(--hf-text-muted)", letterSpacing: "0.05em" }}>{h}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {view.paged.rows.map((log, i) => (
                <tr key={log.id} style={{ borderBottom: i < view.paged.rows.length-1 ? "1px solid var(--hf-border-subtle)" : "none", background: "var(--hf-surface)" }}>
                  <td style={{ padding: "12px 16px", fontWeight: 600, color: "var(--hf-text)" }}>{fmtDate(log.filledAt)}</td>
                  <td style={{ padding: "12px 16px", color: "var(--hf-text-tertiary)" }}>{log.odometerAtFillup ? `${Number(log.odometerAtFillup).toLocaleString()} km` : "—"}</td>
                  <td style={{ padding: "12px 16px", fontWeight: 600, color: "var(--hf-accent-text)" }}>{Number(log.litres).toFixed(1)} L</td>
                  <td style={{ padding: "12px 16px", color: "var(--hf-text-tertiary)" }}>{log.pricePerLitre ? `R ${Number(log.pricePerLitre).toFixed(3)}` : "—"}</td>
                  <td style={{ padding: "12px 16px", fontWeight: 700, color: "var(--hf-danger-text)" }}>{fmtR(log.totalCost)}</td>
                  <td style={{ padding: "12px 16px", color: "var(--hf-text-tertiary)" }}>{log.station || "—"}</td>
                  <td style={{ padding: "12px 16px", color: "var(--hf-text-faint)", fontSize: 12 }}>{log.receiptRef || "—"}</td>
                  <td style={{ padding: "12px 16px" }}>
                    {log.fullTank ? <span style={{ background: "var(--hf-success-soft-strong)", color: "var(--hf-success-text-strong)", padding: "2px 8px", borderRadius: 20, fontSize: 11, fontWeight: 600 }}>Full</span> : <span style={{ color: "var(--hf-text-faint)", fontSize: 12 }}>Partial</span>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {view.shown.length === 0 && <p role="status" style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No fill-ups match.</p>}
        <Pager paged={view.paged} onPage={view.setPage} />
        </>
      )}

      {/* Log Fill-Up Modal */}
      {showAdd && (
        <div role="dialog" aria-modal="true" data-fleet-modal="" style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <ModalKeys onClose={() => setShowAdd(false)} />
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 520, maxWidth: "94vw", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <div>
                <h3 style={{ margin: "0 0 3px", fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Log Fuel Fill-Up</h3>
                <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{selectedVehicleObj ? `${selectedVehicleObj.registration} — ${selectedVehicleObj.make} ${selectedVehicleObj.model}` : "Choose the vehicle"}</div>
              </div>
              <button type="button" aria-label="Close" onClick={() => setShowAdd(false)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            {!selectedVehicle && <div style={{ marginBottom: 14 }}>
              <label style={lbl} htmlFor="fuel-vehicle">Vehicle *</label>
              <select id="fuel-vehicle" value={modalVehicle} onChange={e => { setModalVehicle(e.target.value); setForm(f => ({ ...f, odometerAtFillup: String(vehicles.find(v => v.id === e.target.value)?.currentOdometer ?? "") })) }} style={inp}>
                <option value="">Choose a vehicle…</option>
                {vehicles.map(v => <option key={v.id} value={v.id}>{v.registration} — {v.make} {v.model}</option>)}
              </select>
            </div>}
            <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
              <div>
                <label style={lbl}>Date *</label>
                <input type="date" value={form.filledAt} onChange={e => setForm(f => ({ ...f, filledAt: e.target.value }))} style={inp} />
              </div>
              <div>
                <label style={lbl}>Odometer at Fill-Up (km)</label>
                <input type="number" value={form.odometerAtFillup} onChange={e => setForm(f => ({ ...f, odometerAtFillup: e.target.value }))} placeholder={String(selectedVehicleObj?.currentOdometer ?? "")} style={inp} />
              </div>
              <div>
                <label style={lbl}>Litres Filled *</label>
                <input type="number" step="0.1" value={form.litres} onChange={e => setForm(f => ({ ...f, litres: e.target.value, totalCost: f.pricePerLitre ? String((Number(e.target.value) * Number(f.pricePerLitre)).toFixed(2)) : f.totalCost }))} placeholder="45.0" style={inp} />
              </div>
              <div>
                <label style={lbl}>Price per Litre (R)</label>
                <input type="number" step="0.001" value={form.pricePerLitre} onChange={e => setForm(f => ({ ...f, pricePerLitre: e.target.value, totalCost: f.litres ? String((Number(f.litres) * Number(e.target.value)).toFixed(2)) : f.totalCost }))} placeholder="21.450" style={inp} />
              </div>
              <div>
                <label style={lbl}>Total Cost (R)</label>
                <input type="number" step="0.01" value={form.totalCost} onChange={e => setForm(f => ({ ...f, totalCost: e.target.value }))} placeholder={computedTotal || "965.25"} style={inp} />
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 3 }}>Auto-calculated from litres × price/L</div>
              </div>
              <div>
                <label style={lbl}>Fuel Station</label>
                <input value={form.station} onChange={e => setForm(f => ({ ...f, station: e.target.value }))} placeholder="Engen Sandton" style={inp} />
              </div>
              <div>
                <label style={lbl}>Receipt Reference</label>
                <input value={form.receiptRef} onChange={e => setForm(f => ({ ...f, receiptRef: e.target.value }))} placeholder="REC-2026-001" style={inp} />
              </div>
              <div style={{ display: "flex", alignItems: "center", gap: 10, paddingTop: 20 }}>
                <input type="checkbox" id="fullTank" checked={form.fullTank} onChange={e => setForm(f => ({ ...f, fullTank: e.target.checked }))} style={{ width: 16, height: 16, cursor: "pointer" }} />
                <label htmlFor="fullTank" style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", cursor: "pointer" }}>Full tank</label>
              </div>
              {costTargets.length > 0 && (
                <>
                  <div>
                    <label style={lbl}>Charge to project</label>
                    <select aria-label="Charge to project" value={form.projectId} onChange={e => setForm(f => ({ ...f, projectId: e.target.value, projectBudgetLineId: "" }))} style={inp}>
                      <option value="">Not a project cost</option>
                      {costTargets.map(t => <option key={t.projectId} value={t.projectId}>{t.projectNumber} — {t.projectName}</option>)}
                    </select>
                  </div>
                  <div>
                    <label style={lbl}>Budget line {form.projectId ? "*" : ""}</label>
                    <select aria-label="Budget line" value={form.projectBudgetLineId} disabled={!form.projectId} onChange={e => setForm(f => ({ ...f, projectBudgetLineId: e.target.value }))} style={inp}>
                      <option value="">{form.projectId ? "Choose a line" : "—"}</option>
                      {(costTargets.find(t => t.projectId === form.projectId)?.lines ?? []).map(l => <option key={l.id} value={l.id}>{l.label}</option>)}
                    </select>
                  </div>
                </>
              )}
            </div>

            {apiError && <div style={{ marginTop: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{apiError}</div>}

            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowAdd(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button
                onClick={() => logFuel.mutate({ filledAt: form.filledAt, litres: Number(form.litres), pricePerLitre: form.pricePerLitre ? Number(form.pricePerLitre) : null, totalCost: form.totalCost ? Number(form.totalCost) : (form.litres && form.pricePerLitre ? Number(form.litres) * Number(form.pricePerLitre) : null), odometerAtFillup: form.odometerAtFillup ? Number(form.odometerAtFillup) : null, station: form.station || null, receiptRef: form.receiptRef || null, fullTank: form.fullTank, projectId: form.projectId || null, projectBudgetLineId: form.projectId ? (form.projectBudgetLineId || null) : null })}
                disabled={!targetId || !form.litres || !form.filledAt || logFuel.isPending || (!!form.projectId && !form.projectBudgetLineId)}
                style={{ padding: "9px 22px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {logFuel.isPending ? "Saving..." : "Log Fill-Up"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
