// src/pages/fleet/ComplianceTab.tsx
import { SearchBox } from "./ListControls"
import LoadFailed from "./LoadFailed"
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { Shield, CheckCircle, AlertTriangle, Clock, AlertCircle, FileDown } from "lucide-react"
import VehicleLink from "./VehicleLink"
import { fetchAllPages } from "./apiShape"
import { daysToDate } from "./driverScores.logic"

interface Vehicle { id: string; registration: string; make: string; model: string; year: number | null; vehicleType: string; licenceDiscExpiry: string | null; roadworthyExpiry: string | null; insuranceExpiry: string | null }
const fmtDate = (d: string | null) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
/** Whole calendar days to a date (the one rule every Fleet expiry uses); 999 when there is no date. */
const daysUntil = (d: string | null) => d ? daysToDate(d) : 999

const ICONS: Record<string, string> = { SEDAN:"🚗", SUV:"🚙", BAKKIE:"🛻", TRUCK:"🚛", MINIBUS:"🚐", VAN:"🚌", MOTORCYCLE:"🏍️", OTHER:"🚘" }

function ExpiryStatus({ days, date }: { days: number; date: string | null }) {
  if (!date) return <span style={{ color: "var(--hf-text-faint)", fontSize: 13 }}>Not set</span>
  if (days < 0) return <span style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, fontWeight: 700, color: "var(--hf-danger-text)" }}><AlertCircle size={12} />Expired {Math.abs(days)}d ago</span>
  if (days <= 7)  return <span style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, fontWeight: 700, color: "var(--hf-danger-text)" }}><AlertTriangle size={12} />{days} days — Critical</span>
  if (days <= 30) return <span style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, fontWeight: 700, color: "var(--hf-warning-text)" }}><AlertTriangle size={12} />{days} days</span>
  if (days <= 60) return <span style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)" }}><Clock size={12} />{days} days</span>
  return <span style={{ display: "flex", alignItems: "center", gap: 4, fontSize: 12, color: "var(--hf-success-text-strong)" }}><CheckCircle size={12} />Valid — {days}d</span>
}

function DocRow({ label, date }: { label: string; date: string | null }) {
  const days = daysUntil(date)
  const urgent = date && days <= 30
  return (
    <div style={{ display: "grid", gridTemplateColumns: "140px 1fr 1fr", gap: 12, padding: "10px 0", borderBottom: "1px solid var(--hf-border-subtle)", alignItems: "center" }}>
      <div style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)" }}>{label}</div>
      <div style={{ fontSize: 13, color: urgent ? "var(--hf-warning-text)" : "var(--hf-text)", fontWeight: urgent ? 600 : 400 }}>{fmtDate(date)}</div>
      <ExpiryStatus days={days} date={date} />
    </div>
  )
}

function AlertGroup({ title, vList, color }: { title: string; vList: Vehicle[]; color: string }) {
  if (vList.length === 0) return null
  return (
    <div style={{ marginBottom: 20 }}>
      <div style={{ fontSize: 12, fontWeight: 700, color, textTransform: "uppercase" as const, letterSpacing: "0.06em", marginBottom: 10 }}>{title} ({vList.length})</div>
      <div style={{ display: "flex", flexDirection: "column", gap: 10 }}>
        {vList.map(v => (
          <div key={v.id} style={{ border: `1px solid ${color === "var(--hf-danger-text)" ? "var(--hf-danger-border)" : color === "var(--hf-warning-text)" ? "var(--hf-warning-border)" : "var(--hf-border)"}`, borderRadius: 12, padding: "16px 20px", background: "var(--hf-surface)" }}>
            <div style={{ display: "flex", alignItems: "center", gap: 12, marginBottom: 12 }}>
              <div style={{ fontSize: 24 }}>{ICONS[v.vehicleType] ?? "🚘"}</div>
              <div>
                <div style={{ fontWeight: 700, fontSize: 15, color: "var(--hf-text)" }}><VehicleLink vehicleId={v.id} registration={v.registration} /></div>
                <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{v.make} {v.model}{v.year ? ` (${v.year})` : ""}</div>
              </div>
            </div>
            <DocRow label="Licence Disc"   date={v.licenceDiscExpiry} />
            <DocRow label="Roadworthy"     date={v.roadworthyExpiry} />
            <DocRow label="Insurance"      date={v.insuranceExpiry} />
          </div>
        ))}
      </div>
    </div>
  )
}

export default function ComplianceTab() {
  const { data: vehicles = [], isLoading, isError: loadFailed, refetch: reload } = useQuery<Vehicle[]>({
    queryKey: ["fleet-vehicles"],
    queryFn: async () => (await fetchAllPages<Vehicle>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items,
  })

  const [search, setSearch] = useState("")
  const q = search.trim().toLowerCase()
  const vs = q ? vehicles.filter(v => [v.registration, v.make, v.model].filter(Boolean).join(" ").toLowerCase().includes(q)) : vehicles

  const expired = vs.filter(v => [v.licenceDiscExpiry, v.roadworthyExpiry, v.insuranceExpiry].some(d => d && daysUntil(d) < 0))
  const critical = vs.filter(v => !expired.includes(v) && [v.licenceDiscExpiry, v.roadworthyExpiry, v.insuranceExpiry].some(d => d && daysUntil(d) <= 7))
  const warning  = vs.filter(v => !expired.includes(v) && !critical.includes(v) && [v.licenceDiscExpiry, v.roadworthyExpiry, v.insuranceExpiry].some(d => d && daysUntil(d) <= 30))
  const upcoming = vs.filter(v => !expired.includes(v) && !critical.includes(v) && !warning.includes(v) && [v.licenceDiscExpiry, v.roadworthyExpiry, v.insuranceExpiry].some(d => d && daysUntil(d) <= 60))
  const current  = vs.filter(v => !expired.includes(v) && !critical.includes(v) && !warning.includes(v) && !upcoming.includes(v))

  const summaryStats = [
    { label: "Expired",      value: expired.length,  color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
    { label: "Critical (7d)",value: critical.length,  color: "var(--hf-danger-text)", bg: "var(--hf-danger-soft)" },
    { label: "Expiring 30d", value: warning.length,   color: "var(--hf-warning-text)", bg: "var(--hf-warning-soft)" },
    { label: "All current",  value: current.length + upcoming.length, color: "var(--hf-success-text-strong)", bg: "var(--hf-success-soft-strong)" },
  ]

  const downloadRegister = async () => {
    try {
      const res = await apiClient.get("/api/v1/fleet/compliance-register.pdf", { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
      const a = document.createElement("a"); a.href = url; a.download = "compliance-register.pdf"; a.click()
      URL.revokeObjectURL(url)
    } catch { /* the button simply does nothing more; the screen data is unaffected */ }
  }
  return (
    <div>
      <div style={{ display: "flex", justifyContent: "flex-end", marginBottom: 12 }}>
        <button type="button" onClick={downloadRegister} style={{ display: "flex", alignItems: "center", gap: 6, padding: "8px 14px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", color: "var(--hf-text)", fontSize: 13, fontWeight: 600, cursor: "pointer" }}>
          <FileDown size={14} /> Register PDF
        </button>
      </div>
      {/* Summary */}
      <div style={{ display: "flex", gap: 12, marginBottom: 24 }}>
        {summaryStats.map(s => (
          <div key={s.label} style={{ flex: 1, background: s.bg, borderRadius: 10, padding: "12px 16px" }}>
            <div style={{ fontSize: 22, fontWeight: 700, color: s.color }}>{s.value}</div>
            <div style={{ fontSize: 11, color: s.color, fontWeight: 600, marginTop: 2 }}>{s.label}</div>
          </div>
        ))}
      </div>

      {loadFailed ? <LoadFailed what="compliance" onRetry={() => reload()} /> : isLoading ? (
        <div style={{ textAlign: "center", padding: 40, color: "var(--hf-text-faint)" }}>Loading...</div>
      ) : vehicles.length > 0 && vs.length === 0 ? (
        <><div style={{ marginBottom: 12 }}><SearchBox value={search} onChange={setSearch} label="Search compliance" placeholder="Search registration, make or model" /></div><p style={{ color: "var(--hf-text-muted)" }}>No vehicles match.</p></>
      ) : vs.length === 0 ? (
        <div style={{ textAlign: "center", padding: "60px 20px", color: "var(--hf-text-faint)" }}>
          <Shield size={40} style={{ marginBottom: 12, opacity: 0.4 }} />
          <div style={{ fontWeight: 600, color: "var(--hf-text-tertiary)" }}>No vehicles registered</div>
        </div>
      ) : (
        <>
          <div style={{ marginBottom: 14 }}><SearchBox value={search} onChange={setSearch} label="Search compliance" placeholder="Search registration, make or model" /></div>
          {(expired.length === 0 && critical.length === 0 && warning.length === 0) && (
            <div style={{ marginBottom: 20, padding: "16px 20px", background: "var(--hf-success-soft-strong)", border: "1px solid var(--hf-success-border)", borderRadius: 12, display: "flex", alignItems: "center", gap: 12 }}>
              <CheckCircle size={22} style={{ color: 'var(--hf-success-text-strong)' }} />
              <div>
                <div style={{ fontWeight: 700, color: "var(--hf-success-text-strong)" }}>All documents current</div>
                <div style={{ fontSize: 13, color: "var(--hf-success-text-strong)" }}>No licences, roadworthy certificates, or insurance policies are expiring within 30 days.</div>
              </div>
            </div>
          )}

          <AlertGroup title="Expired"          vList={expired}  color="var(--hf-danger-text)" />
          <AlertGroup title="Expiring this week" vList={critical} color="var(--hf-danger-text)" />
          <AlertGroup title="Expiring this month" vList={warning} color="var(--hf-warning-text)" />
          <AlertGroup title="Expiring within 60 days" vList={upcoming} color="var(--hf-text-muted)" />

          {current.length > 0 && (
            <div style={{ marginTop: 20 }}>
              <div style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-success-text-strong)", textTransform: "uppercase" as const, letterSpacing: "0.06em", marginBottom: 10 }}>Fully current ({current.length})</div>
              <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
                {current.map(v => (
                  <div key={v.id} style={{ display: "flex", alignItems: "center", gap: 8, padding: "8px 12px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border)", borderRadius: 8 }}>
                    <span style={{ fontSize: 16 }}>{ICONS[v.vehicleType] ?? "🚘"}</span>
                    <span style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-success-text-strong)" }}>{v.registration}</span>
                    <CheckCircle size={13} style={{ color: 'var(--hf-success-text-strong)' }} />
                  </div>
                ))}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  )
}
