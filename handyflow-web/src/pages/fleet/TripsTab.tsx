// src/pages/fleet/TripsTab.tsx
// KEY FIX: Trips are vehicle-scoped on the backend:
//   POST /api/v1/fleet/vehicles/{vehicleId}/trips/start
//   POST /api/v1/fleet/vehicles/{vehicleId}/trips/end
//   GET  /api/v1/fleet/trips  (global list — new endpoint added to controller)
// The old frontend called /api/v1/fleet/trips/start which doesn't exist.
//
// NEW: logbook export panel — downloads the SARS travel logbook PDF/Excel
// for a selected vehicle and date range from
// GET /api/v1/fleet/vehicles/{id}/logbook.pdf|xlsx. This is the frontend
// half of the backend export that was built with no way to reach it — see
// downloadLogbook() below.

import ModalKeys from "./ModalKeys"
import LoadFailed from "./LoadFailed"
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useIdempotencyKey } from "./idempotency"
import { Plus, Route, CheckCircle, X, AlertCircle, Briefcase, Home, FileDown, FileSpreadsheet } from "lucide-react"
import { errorMessage, fieldErrorsOf, unwrapList, fetchAllPages } from "./apiShape"
import { useFleetCan } from "./useFleetCan"
import LogbookIssues from "./LogbookIssues"
import VehicleLink from "./VehicleLink"
import TripSuggestions from "./TripSuggestions"

interface Vehicle { id: string; registration: string; make: string; model: string; status: string; currentOdometer: number }

interface Trip {
  id: string; vehicleId: string; registration: string | null
  driverName: string | null; purpose: string | null; tripType: string | null
  startLocation: string | null; endLocation: string | null
  startOdometer: number; endOdometer: number | null; distanceKm: number | null
  startAt: string; endAt: string | null; fuelUsedLitres: number | null
  status: string; notes: string | null; createdAt: string
}

const STATUS_CFG: Record<string, { color: string; bg: string; label: string }> = {
  ACTIVE:    { color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)", label: "Active"    },
  COMPLETED: { color: "var(--hf-accent-text)", bg: "var(--hf-success-soft)", label: "Completed" },
  CANCELLED: { color: "var(--hf-text-faint)", bg: "var(--hf-surface-muted)", label: "Cancelled" },
}

const TYPE_CFG: Record<string, { color: string; bg: string; icon: React.ElementType; label: string }> = {
  BUSINESS: { color: "var(--hf-info-text)", bg: "var(--hf-info-soft)", icon: Briefcase, label: "Business" },
  PRIVATE:  { color: "var(--hf-violet-text)", bg: "var(--hf-violet-soft)", icon: Home,      label: "Private"  },
  COMMUTE:  { color: "var(--hf-violet-text)", bg: "var(--hf-violet-soft)", icon: Route,     label: "Commute"  },
}

interface StartTripBody { driverName: string | null; purpose: string | null; tripType: string; startLocation: string | null; startOdometer: number; startAt: string }
interface EndTripBody { endOdometer: number; endLocation: string | null; endAt: string; fuelUsedLitres: number | null; notes: string | null }
const fmtDate = (iso: string) => new Date(iso).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const fmtTime = (iso: string) => new Date(iso).toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit" })

function currentTaxYear(): { from: string; to: string } {
  const today = new Date()
  const year = today.getMonth() >= 2 ? today.getFullYear() : today.getFullYear() - 1
  const from = `${year}-03-01`
  const febDays = new Date(year + 1, 1, 29).getMonth() === 1 ? 29 : 28
  const to = `${year + 1}-02-${febDays}`
  return { from, to }
}

const EMPTY_START = { vehicleId: "", driverName: "", purpose: "", tripType: "", startLocation: "", startOdometer: "", notes: "" }

export default function TripsTab() {
  const qc = useQueryClient()
  const [showStart, setShowStart]   = useState(false)
  const can = useFleetCan("trip")
  const [showEnd, setShowEnd]       = useState<Trip | null>(null)
  const [filterStatus, setFilterStatus] = useState("ALL")
  const [filterType, setFilterType] = useState("ALL")
  const [startForm, setStartForm]   = useState(EMPTY_START)
  const [endOdometer, setEndOdometer] = useState("")
  const [endLocation, setEndLocation] = useState("")
  const [fuelUsed, setFuelUsed]     = useState("")
  const [endNotes, setEndNotes]     = useState("")
  const [apiError, setApiError]     = useState("")
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  const taxYear = currentTaxYear()
  const [logbookVehicle, setLogbookVehicle] = useState("")
  const [logbookFrom, setLogbookFrom]       = useState(taxYear.from)
  const [logbookTo, setLogbookTo]           = useState(taxYear.to)
  const [logbookDriver, setLogbookDriver]     = useState("")
  const [logbookError, setLogbookError]     = useState("")
  const [downloading, setDownloading]       = useState<"pdf" | "xlsx" | null>(null)

  const { data: trips = [], isLoading, isError: loadFailed, refetch: reload } = useQuery<Trip[]>({
    queryKey: ["fleet-trips-all", filterStatus],
    queryFn: async () => {
      const params = new URLSearchParams({ size: "200", sort: "startAt,desc" })
      if (filterStatus !== "ALL") params.set("status", filterStatus)
      return unwrapList<Trip>(await apiClient.get(`/api/v1/fleet/trips?${params}`))
    },
  })

  const { data: vehicles = [] } = useQuery<Vehicle[]>({
    queryKey: ["fleet-vehicles"],
    queryFn: async () => (await fetchAllPages<Vehicle>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items,
  })

  const { data: drivers = [] } = useQuery<{ id: string; firstName?: string; lastName?: string }[]>({
    queryKey: ["fleet-drivers"],
    queryFn: async () => (await fetchAllPages<{ id: string; firstName?: string; lastName?: string }>(u => apiClient.get(u), "/api/v1/fleet/drivers")).items,
  })
  const driverLabel = (id: string | null) => { if (!id) return "All drivers"; const d = drivers.find(x => x.id === id); return d ? `${d.firstName ?? ""} ${d.lastName ?? ""}`.trim() : "One driver" }

  const availableVehicles = (vehicles as Vehicle[]).filter(v => v.status === "AVAILABLE")

  const startKey = useIdempotencyKey(), endKey = useIdempotencyKey()
  const startTrip = useMutation({
    mutationFn: ({ vehicleId, body }: { vehicleId: string; body: StartTripBody }) =>
      apiClient.post(`/api/v1/fleet/vehicles/${vehicleId}/trips/start`, body, startKey.config()),
    onSuccess: () => {
      startKey.renew()
      qc.invalidateQueries({ queryKey: ["fleet-trips-all"] })
      qc.invalidateQueries({ queryKey: ["fleet-vehicles"] })
      setShowStart(false); setStartForm(EMPTY_START); setFieldErrors({}); setApiError("")
    },
    onError: (e: unknown) => { startKey.afterError(e); const fields = fieldErrorsOf(e); if (fields) setFieldErrors(fields); else setApiError(errorMessage(e, "Failed to start trip")) },
  })

  const endTrip = useMutation({
    mutationFn: ({ vehicleId, body }: { vehicleId: string; body: EndTripBody }) =>
      apiClient.post(`/api/v1/fleet/vehicles/${vehicleId}/trips/end`, body, endKey.config()),
    onSuccess: () => {
      endKey.renew()
      qc.invalidateQueries({ queryKey: ["fleet-trips-all"] })
      qc.invalidateQueries({ queryKey: ["fleet-vehicles"] })
      setShowEnd(null); setEndOdometer(""); setEndLocation(""); setFuelUsed(""); setEndNotes(""); setApiError("")
    },
    onError: (e: unknown) => { endKey.afterError(e); setApiError(errorMessage(e, "Failed to end trip")) },
  })

  const validateStart = () => {
    const errs: Record<string, string> = {}
    if (!startForm.vehicleId) errs.vehicleId = "Select a vehicle"
    if (!startForm.tripType) errs.tripType = "Choose Business, Private or Commute"
    if (!startForm.startOdometer) errs.startOdometer = "Start odometer is required"
    setFieldErrors(errs)
    return Object.keys(errs).length === 0
  }

  const downloadLogbook = async (format: "pdf" | "xlsx") => {
    if (!logbookVehicle) { setLogbookError("Select a vehicle first"); return }
    setLogbookError("")
    setDownloading(format)
    try {
      const params = new URLSearchParams()
      if (logbookFrom) params.set("from", logbookFrom)
      if (logbookTo) params.set("to", logbookTo)
      if (logbookDriver) params.set("driverId", logbookDriver)
      const res = await apiClient.get(
        `/api/v1/fleet/vehicles/${logbookVehicle}/logbook.${format}?${params}`,
        { responseType: "blob" }
      )
      const vehicle = (vehicles as Vehicle[]).find(v => v.id === logbookVehicle)
      const blob = new Blob([res.data], {
        type: format === "pdf" ? "application/pdf" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
      })
      const url = window.URL.createObjectURL(blob)
      const a = document.createElement("a")
      a.href = url
      a.download = `logbook-${vehicle?.registration ?? "vehicle"}-${logbookFrom || "period"}.${format}`
      document.body.appendChild(a)
      a.click()
      a.remove()
      window.URL.revokeObjectURL(url)
    } catch (e: unknown) {
      setLogbookError((e as { response?: { status?: number } })?.response?.status === 404
        ? "No vehicle found, or nothing to export for that period."
        : "Failed to download logbook. Please try again.")
    } finally {
      setDownloading(null)
    }
  }

  const displayTrips = filterType === "ALL" ? (trips as Trip[]) : (trips as Trip[]).filter(t => (t.tripType ?? "BUSINESS") === filterType)

  const vehicleMap = Object.fromEntries((vehicles as Vehicle[]).map(v => [v.id, v]))
  const selectedVehicle = (vehicles as Vehicle[]).find(v => v.id === startForm.vehicleId)

  const stats = [
    { label: "Total trips",      value: trips.length,                                                         color: "var(--hf-primary-text)" },
    { label: "Active now",       value: trips.filter(t => t.status === "ACTIVE").length,                      color: "var(--hf-success-text-strong)" },
    { label: "Total km",         value: `${trips.filter(t => t.status === "COMPLETED").reduce((s, t) => s + (t.distanceKm ?? 0), 0).toLocaleString()} km`, color: "var(--hf-accent-text)" },
    { label: "Business trips",   value: trips.filter(t => (t.tripType ?? "BUSINESS") === "BUSINESS" && t.status === "COMPLETED").length, color: "var(--hf-info-text)" },
  ]

  const inp = (k: string): React.CSSProperties => ({
    width: "100%", padding: "9px 12px", boxSizing: "border-box" as const,
    border: `1.5px solid ${fieldErrors[k] ? "var(--hf-danger)" : "var(--hf-border)"}`,
    borderRadius: 8, fontSize: 14, background: fieldErrors[k] ? "var(--hf-danger-soft)" : "var(--hf-surface)", outline: "none",
  })

  return (
    <div>
      <TripSuggestions />
      <div style={{ display: "flex", gap: 12, marginBottom: 22 }}>
        {stats.map(s => (
          <div key={s.label} style={{ flex: 1, background: "var(--hf-surface-muted)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 16px" }}>
            <div style={{ fontSize: s.label === "Total km" ? 16 : 22, fontWeight: 700, color: s.color }}>{s.value}</div>
            <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginTop: 2 }}>{s.label}</div>
          </div>
        ))}
      </div>

      <div style={{ marginBottom: 18, padding: "10px 14px", background: "var(--hf-info-soft)", border: "1px solid var(--hf-info-border)", borderRadius: 8, fontSize: 12, color: "var(--hf-info-text)" }}>
        <strong>SARS Logbook:</strong> Classify each trip as Business or Private. Business trips are deductible for travel allowance purposes. Keep odometer readings accurate.
      </div>

      {/* ── Logbook export panel ─────────────────────────────────────────── */}
      <div style={{ marginBottom: 22, padding: "16px 18px", background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 12 }}>
          <FileDown size={16} style={{ color: 'var(--hf-primary-text)' }} />
          <span style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>Export SARS Logbook</span>
        </div>
        <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr 1fr auto auto", gap: 10, alignItems: "end" }}>
          <div>
            <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Vehicle *</label>
            <select aria-label="Logbook vehicle" value={logbookVehicle} onChange={e => { setLogbookVehicle(e.target.value); setLogbookError("") }}
              style={{ ...inp("_"), background: "var(--hf-surface)" }}>
              <option value="">Select vehicle...</option>
              {(vehicles as Vehicle[]).map(v => <option key={v.id} value={v.id}>{v.registration} — {v.make} {v.model}</option>)}
            </select>
          </div>
          <div>
            <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4 }}>From</label>
            <input type="date" aria-label="Logbook from date" value={logbookFrom} onChange={e => setLogbookFrom(e.target.value)} style={inp("_")} />
          </div>
          <div>
            <label style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4 }}>To</label>
            <input type="date" aria-label="Logbook to date" value={logbookTo} onChange={e => setLogbookTo(e.target.value)} style={inp("_")} />
          </div>
          <button onClick={() => downloadLogbook("pdf")} disabled={!logbookVehicle || downloading !== null}
            style={{ display: "flex", alignItems: "center", gap: 6, padding: "9px 16px", background: !logbookVehicle ? "var(--hf-surface-strong)" : "var(--hf-danger)", color: !logbookVehicle ? "var(--hf-text-faint)" : "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: !logbookVehicle ? "not-allowed" : "pointer", whiteSpace: "nowrap" as const }}>
            <FileDown size={14} /> {downloading === "pdf" ? "..." : "PDF"}
          </button>
          <button onClick={() => downloadLogbook("xlsx")} disabled={!logbookVehicle || downloading !== null}
            style={{ display: "flex", alignItems: "center", gap: 6, padding: "9px 16px", background: !logbookVehicle ? "var(--hf-surface-strong)" : "var(--hf-success-solid-strong)", color: !logbookVehicle ? "var(--hf-text-faint)" : "var(--hf-text-on-solid)", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: !logbookVehicle ? "not-allowed" : "pointer", whiteSpace: "nowrap" as const }}>
            <FileSpreadsheet size={14} /> {downloading === "xlsx" ? "..." : "Excel"}
          </button>
        </div>
        <div style={{ marginTop: 10, maxWidth: 360 }}>
          <label htmlFor="logbook-driver" style={{ display: "block", fontSize: 12, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 4 }}>Driver</label>
          <select id="logbook-driver" aria-label="Logbook driver" value={logbookDriver} onChange={e => setLogbookDriver(e.target.value)} style={{ ...inp("_"), background: "var(--hf-surface)" }}>
            <option value="">All drivers of this vehicle</option>
            {drivers.filter(d => d.firstName).map(d => <option key={d.id} value={d.id}>{d.firstName} {d.lastName}</option>)}
          </select>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Pick a driver for a logbook of that driver's trips only.</div>
        </div>
        <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 8 }}>
          Defaults to the current SA tax year (1 Mar – end of Feb). Only completed trips are included.
        </div>
        {logbookVehicle && <LogbookIssues key={logbookVehicle} vehicleId={logbookVehicle} from={logbookFrom} to={logbookTo} driverId={logbookDriver} driverName={driverLabel} canIssue={can} />}
        {logbookError && (
          <div style={{ marginTop: 10, padding: "8px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 7, fontSize: 12, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 6 }}>
            <AlertCircle size={13} />{logbookError}
          </div>
        )}
      </div>

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16, flexWrap: "wrap", gap: 10 }}>
        <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
          {["ALL","ACTIVE","COMPLETED","CANCELLED"].map(s => (
            <button key={s} onClick={() => setFilterStatus(s)}
              style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterStatus === s ? 600 : 400,
                background: filterStatus === s ? "var(--hf-primary)" : "var(--hf-surface-sunken)", color: filterStatus === s ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
              {s === "ALL" ? "All" : STATUS_CFG[s]?.label}
            </button>
          ))}
          <div style={{ width: 1, background: "var(--hf-surface-strong)" }} />
          {["ALL","BUSINESS","PRIVATE","COMMUTE"].map(t => (
            <button key={t} onClick={() => setFilterType(t)}
              style={{ padding: "5px 12px", borderRadius: 20, fontSize: 12, cursor: "pointer", border: "none", fontWeight: filterType === t ? 600 : 400,
                background: filterType === t ? (TYPE_CFG[t]?.color ?? "var(--hf-primary)") : "var(--hf-surface-sunken)",
                color: filterType === t ? "var(--hf-text-on-solid)" : "var(--hf-text-muted)" }}>
              {t === "ALL" ? "All types" : t}
            </button>
          ))}
        </div>
        {can && <button onClick={() => { setShowStart(true); setStartForm(EMPTY_START); setFieldErrors({}); setApiError("") }}
          style={{ display: "flex", alignItems: "center", gap: 7, background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 8, padding: "9px 18px", fontSize: 14, fontWeight: 600, cursor: "pointer" }}>
          <Plus size={15} /> Start Trip
        </button>}
      </div>

      {loadFailed ? <LoadFailed what="trips" onRetry={() => reload()} /> : isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading trips...</div>
      ) : displayTrips.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Route size={40} style={{ marginBottom: 12, opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No trips found</div>
        </div>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {displayTrips.map(trip => {
            const cfg      = STATUS_CFG[trip.status] ?? STATUS_CFG.COMPLETED
            const typeCfg  = TYPE_CFG[trip.tripType ?? "BUSINESS"] ?? TYPE_CFG.BUSINESS
            const TypeIcon = typeCfg.icon
            const vehicle  = vehicleMap[trip.vehicleId]
            return (
              <div key={trip.id} style={{ background: "var(--hf-surface)", border: `1px solid ${trip.status === "ACTIVE" ? "var(--hf-success-border)" : "var(--hf-border)"}`, borderLeft: `4px solid ${cfg.color}`, borderRadius: 10, padding: "14px 18px", display: "flex", alignItems: "flex-start", justifyContent: "space-between" }}>
                <div style={{ display: "flex", gap: 12, flex: 1 }}>
                  <div style={{ width: 40, height: 40, borderRadius: 9, background: cfg.bg, display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                    <Route size={18} style={{ color: cfg.color }} />
                  </div>
                  <div style={{ flex: 1 }}>
                    <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 4, flexWrap: "wrap" }}>
                      <span style={{ fontWeight: 700, fontSize: 14, color: "var(--hf-text)" }}>
                        <VehicleLink vehicleId={trip.vehicleId} registration={trip.registration ?? vehicle?.registration} />
                      </span>
                      <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{vehicle ? `${vehicle.make} ${vehicle.model}` : ""}</span>
                      <span style={{ display: "inline-flex", alignItems: "center", gap: 3, background: typeCfg.bg, color: typeCfg.color, padding: "1px 7px", borderRadius: 20, fontSize: 10, fontWeight: 700 }}>
                        <TypeIcon size={9} />{typeCfg.label}
                      </span>
                    </div>
                    <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 2 }}>
                      {fmtDate(trip.startAt)} {fmtTime(trip.startAt)}
                      {trip.endAt ? ` → ${fmtTime(trip.endAt)}` : "  (active)"}
                      {trip.driverName && ` · ${trip.driverName}`}
                    </div>
                    {trip.purpose && <div style={{ fontSize: 13, color: "var(--hf-text-tertiary)", marginBottom: 2 }}>{trip.purpose}</div>}
                    <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>
                      {trip.startLocation && `From: ${trip.startLocation}`}
                      {trip.endLocation && ` → ${trip.endLocation}`}
                    </div>
                    <div style={{ display: "flex", gap: 14, fontSize: 12, marginTop: 4 }}>
                      <span>Start: <strong>{trip.startOdometer.toLocaleString()} km</strong></span>
                      {trip.endOdometer && <span>End: <strong>{trip.endOdometer.toLocaleString()} km</strong></span>}
                      {trip.distanceKm && <span style={{ color: "var(--hf-accent-text)", fontWeight: 700 }}>{trip.distanceKm.toLocaleString()} km driven</span>}
                      {trip.fuelUsedLitres && <span style={{ color: "var(--hf-warning-text)" }}>{Number(trip.fuelUsedLitres).toFixed(1)} L</span>}
                    </div>
                  </div>
                </div>
                <div style={{ display: "flex", alignItems: "center", gap: 8, flexShrink: 0, marginLeft: 10 }}>
                  <span style={{ background: cfg.bg, color: cfg.color, padding: "3px 10px", borderRadius: 20, fontSize: 11, fontWeight: 700 }}>{cfg.label}</span>
                  {trip.status === "ACTIVE" && (
                    can && <button onClick={() => { setShowEnd(trip); setEndOdometer(""); setEndLocation(""); setFuelUsed(""); setEndNotes(""); setApiError("") }}
                      style={{ display: "flex", alignItems: "center", gap: 5, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 7, padding: "7px 14px", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
                      <CheckCircle size={13} /> End Trip
                    </button>
                  )}
                </div>
              </div>
            )
          })}
        </div>
      )}

      {showStart && (
        <div role="dialog" aria-modal="true" data-fleet-modal="" style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <ModalKeys onClose={() => setShowStart(false)} />
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 540, maxWidth: "94vw", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>Start Trip</h3>
              <button type="button" aria-label="Close" onClick={() => setShowStart(false)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
              <div>
                <label style={lbl}>Vehicle *</label>
                {availableVehicles.length === 0 ? (
                  <div style={{ padding: "10px 12px", background: "var(--hf-warning-soft-strong)", border: "1px solid var(--hf-warning-border-strong)", borderRadius: 8, fontSize: 13, color: "var(--hf-warning-text-deep)" }}>
                    No available vehicles. Change a vehicle's status to Available first.
                  </div>
                ) : (
                  <select value={startForm.vehicleId}
                    onChange={e => {
                      const v = (vehicles as Vehicle[]).find(v => v.id === e.target.value)
                      setStartForm(f => ({ ...f, vehicleId: e.target.value, startOdometer: v ? String(v.currentOdometer) : "" }))
                      setFieldErrors(f => omit2(f, "vehicleId"))
                    }}
                    style={{ ...inp("vehicleId"), background: "var(--hf-surface)" }}>
                    <option value="">Select vehicle...</option>
                    {availableVehicles.map(v => <option key={v.id} value={v.id}>{v.registration} — {v.make} {v.model} ({v.currentOdometer.toLocaleString()} km)</option>)}
                  </select>
                )}
                {fieldErrors.vehicleId && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4, display: "flex", alignItems: "center", gap: 4 }}><AlertCircle size={12} />{fieldErrors.vehicleId}</div>}
              </div>

              <div>
                <label style={lbl}>Trip Type</label>
                <div style={{ display: "flex", gap: 10 }}>
                  {["BUSINESS","PRIVATE","COMMUTE"].map(t => {
                    const cfg = TYPE_CFG[t]
                    const Icon = cfg.icon
                    return (
                      <button key={t} onClick={() => setStartForm(f => ({ ...f, tripType: t }))}
                        style={{ flex: 1, display: "flex", alignItems: "center", justifyContent: "center", gap: 7, padding: "10px", border: `2px solid ${startForm.tripType === t ? cfg.color : "var(--hf-border)"}`, borderRadius: 8, cursor: "pointer", background: startForm.tripType === t ? cfg.bg : "var(--hf-surface)" }}>
                        <Icon size={14} style={{ color: startForm.tripType === t ? cfg.color : "var(--hf-text-faint)" }} />
                        <span style={{ fontSize: 13, fontWeight: 600, color: startForm.tripType === t ? cfg.color : "var(--hf-text-muted)" }}>{cfg.label}</span>
                      </button>
                    )
                  })}
                </div>
                {fieldErrors.tripType && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4, display: "flex", alignItems: "center", gap: 4 }}><AlertCircle size={12} />{fieldErrors.tripType}</div>}
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>Used for the SARS logbook. Commute (home to work) counts as private.</div>
              </div>

              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
                <div>
                  <label style={lbl}>Driver Name</label>
                  <input value={startForm.driverName} onChange={e => setStartForm(f => ({ ...f, driverName: e.target.value }))} placeholder="James Dlamini" style={inp("driverName")} />
                </div>
                <div>
                  <label style={lbl}>Start Odometer (km) *</label>
                  <input type="number" value={startForm.startOdometer}
                    onChange={e => { setStartForm(f => ({ ...f, startOdometer: e.target.value })); setFieldErrors(f => omit2(f, "startOdometer")) }}
                    placeholder={selectedVehicle ? String(selectedVehicle.currentOdometer) : ""}
                    style={inp("startOdometer")} />
                  {fieldErrors.startOdometer && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4 }}>{fieldErrors.startOdometer}</div>}
                </div>
              </div>

              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
                <div>
                  <label style={lbl}>Purpose</label>
                  <input value={startForm.purpose} onChange={e => setStartForm(f => ({ ...f, purpose: e.target.value }))} placeholder="Site delivery — Carletonville" style={inp("purpose")} />
                </div>
                <div>
                  <label style={lbl}>Starting From</label>
                  <input value={startForm.startLocation} onChange={e => setStartForm(f => ({ ...f, startLocation: e.target.value }))} placeholder="Johannesburg office" style={inp("startLocation")} />
                </div>
              </div>
            </div>

            {apiError && <div style={{ marginTop: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{apiError}</div>}

            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowStart(false)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button
                onClick={() => { if (validateStart()) startTrip.mutate({ vehicleId: startForm.vehicleId, body: { driverName: startForm.driverName || null, purpose: startForm.purpose || null, tripType: startForm.tripType, startLocation: startForm.startLocation || null, startOdometer: Number(startForm.startOdometer), startAt: new Date().toISOString() } }) }}
                disabled={startTrip.isPending}
                style={{ padding: "9px 22px", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {startTrip.isPending ? "Starting..." : "Start Trip"}
              </button>
            </div>
          </div>
        </div>
      )}

      {showEnd && (
        <div role="dialog" aria-modal="true" data-fleet-modal="" style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <ModalKeys onClose={() => setShowEnd(null)} />
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 460, maxWidth: "94vw", boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 22 }}>
              <h3 style={{ margin: 0, fontSize: 17, fontWeight: 700, color: "var(--hf-text)" }}>End Trip</h3>
              <button type="button" aria-label="Close" onClick={() => setShowEnd(null)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)", display: "flex" }}><X size={20} /></button>
            </div>

            <div style={{ marginBottom: 16, padding: "12px 14px", background: "var(--hf-sky-soft)", border: "1px solid var(--hf-sky-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-sky-text-strong)" }}>
              Started at <strong>{showEnd.startOdometer.toLocaleString()} km</strong>
              {endOdometer && Number(endOdometer) > showEnd.startOdometer && (
                <> · Distance: <strong>{(Number(endOdometer) - showEnd.startOdometer).toLocaleString()} km</strong></>
              )}
            </div>

            <div style={{ display: "flex", flexDirection: "column", gap: 14 }}>
              <div>
                <label style={lbl}>End Odometer (km) *</label>
                <input type="number" value={endOdometer} onChange={e => setEndOdometer(e.target.value)} autoFocus
                  placeholder="Enter current odometer reading"
                  style={{ ...inp("_"), width: "100%", fontSize: 18, fontWeight: 700 }} />
                {endOdometer && Number(endOdometer) < showEnd.startOdometer && (
                  <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4, display: "flex", alignItems: "center", gap: 4 }}>
                    <AlertCircle size={12} /> End reading must be greater than start ({showEnd.startOdometer.toLocaleString()} km)
                  </div>
                )}
              </div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
                <div>
                  <label style={lbl}>Destination / End Location</label>
                  <input value={endLocation} onChange={e => setEndLocation(e.target.value)} placeholder="Carletonville site" style={{ ...inp("_"), width: "100%" }} />
                </div>
                <div>
                  <label style={lbl}>Fuel Used (litres)</label>
                  <input type="number" value={fuelUsed} onChange={e => setFuelUsed(e.target.value)} placeholder="35.5" style={{ ...inp("_"), width: "100%" }} />
                </div>
              </div>
              <div>
                <label style={lbl}>Notes</label>
                <input value={endNotes} onChange={e => setEndNotes(e.target.value)} placeholder="Optional notes" style={{ ...inp("_"), width: "100%" }} />
              </div>
            </div>

            {apiError && <div style={{ marginTop: 14, padding: "10px 12px", background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 8 }}><AlertCircle size={14} />{apiError}</div>}

            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end", marginTop: 20 }}>
              <button onClick={() => setShowEnd(null)} style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 14, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button
                onClick={() => endTrip.mutate({ vehicleId: showEnd.vehicleId, body: { endOdometer: Number(endOdometer), endLocation: endLocation || null, endAt: new Date().toISOString(), fuelUsedLitres: fuelUsed ? Number(fuelUsed) : null, notes: endNotes || null } })}
                disabled={!endOdometer || Number(endOdometer) <= showEnd.startOdometer || endTrip.isPending}
                style={{ padding: "9px 22px", background: !endOdometer || Number(endOdometer) <= showEnd.startOdometer ? "var(--hf-surface-strong)" : "var(--hf-accent)", color: !endOdometer || Number(endOdometer) <= showEnd.startOdometer ? "var(--hf-text-faint)" : "var(--hf-text-on-solid)", border: "none", borderRadius: 9, fontSize: 14, fontWeight: 700, cursor: "pointer" }}>
                {endTrip.isPending ? "Ending..." : "End Trip"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

const omit2 = (obj: Record<string, string>, key: string) => { const n = { ...obj }; delete n[key]; return n }
const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
