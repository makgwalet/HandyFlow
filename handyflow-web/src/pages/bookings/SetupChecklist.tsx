// A short "get ready for your first booking" list on the dashboard. It disappears once the four things are in place.
import { useQuery } from "@tanstack/react-query"
import { Check, Circle } from "lucide-react"
import { apiClient } from "../../api/client"
import { useBookingsAccess } from "./access"

export default function SetupChecklist({ onNavigate }: { onNavigate: (section: string) => void }) {
  const { canSetup: canManage } = useBookingsAccess()
  const services = useQuery<any[]>({ queryKey: ["bookings-setup-services"], enabled: canManage, staleTime: 60_000,
    queryFn: async () => (await apiClient.get("/api/v1/bookings/services")).data ?? [] })
  const staff = useQuery<any[]>({ queryKey: ["booking-staff"], enabled: canManage, staleTime: 60_000,
    queryFn: async () => (await apiClient.get("/api/v1/bookings/staff")).data ?? [] })
  const hours = useQuery<any[]>({ queryKey: ["bookings-setup-hours"], enabled: canManage, staleTime: 60_000,
    queryFn: async () => (await apiClient.get("/api/v1/bookings/availability")).data ?? [] })
  const staffHours = useQuery<boolean>({ queryKey: ["bookings-setup-staff-hours", (staff.data ?? []).map((s: any) => s.id).join(",")], enabled: canManage && !!staff.data?.length && !hours.data?.length, staleTime: 60_000,
    queryFn: async () => {
      for (const s of (staff.data ?? []).slice(0, 10)) {
        const rows = (await apiClient.get("/api/v1/bookings/availability", { params: { staffId: s.id } })).data ?? []
        if (rows.length) return true
      }
      return false
    } })

  if (!canManage || services.isLoading || staff.isLoading || hours.isLoading) return null
  const hasServices = (services.data ?? []).some((s: any) => s.active !== false)
  const hasStaff = (staff.data ?? []).some((s: any) => s.active !== false)
  const hasHours = (hours.data ?? []).length > 0 || staffHours.data === true
  const steps = [
    { done: hasServices, label: "Add a service", hint: "What you sell: name, length, price", to: "services" },
    { done: hasStaff, label: "Add your staff", hint: "Who takes the bookings, and which services they do", to: "staff" },
    { done: hasHours, label: "Set working hours", hint: "Without hours there are no free times to book", to: "availability" },
  ]
  if (steps.every(s => s.done)) return null
  return (
    <section aria-label="Set up bookings" style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 18, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontSize: 14, fontWeight: 700, color: "var(--hf-text)", marginBottom: 4 }}>Get ready for your first booking</div>
      <div style={{ fontSize: 13, color: "var(--hf-text-faint)", marginBottom: 12 }}>Three things to do first. Then the "New Booking" screen has times to offer.</div>
      <ol style={{ listStyle: "none", margin: 0, padding: 0, display: "flex", flexDirection: "column", gap: 8 }}>
        {steps.map(s => (
          <li key={s.label} style={{ display: "flex", alignItems: "center", gap: 10 }}>
            {s.done ? <Check size={16} style={{ color: "var(--hf-success-text-strong)" }} aria-label="Done" /> : <Circle size={16} style={{ color: "var(--hf-text-faint)" }} aria-label="Not done" />}
            <span style={{ flex: 1, fontSize: 13, color: s.done ? "var(--hf-text-faint)" : "var(--hf-text)", textDecoration: s.done ? "line-through" : "none" }}>
              <b>{s.label}</b> <span style={{ color: "var(--hf-text-faint)" }}>{s.hint}</span>
            </span>
            {!s.done && <button type="button" onClick={() => onNavigate(s.to)}
              style={{ padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface-muted)", fontSize: 12, fontWeight: 600, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Go</button>}
          </li>
        ))}
      </ol>
    </section>
  )
}
