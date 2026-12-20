// Pick a lease by tenant name. Shared by the Ledger, Deposits and Notices sections.
import { useMemo, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { inp } from "./ui"

export interface LeaseLite { id: string; lesseeName: string; lesseeEmail?: string | null; status: string; monthlyRent: number; endDate?: string | null }

export function useLeases() {
  return useQuery<LeaseLite[]>({
    queryKey: ["property-lease-picker"],
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/property/leases?size=500")
      const p = r.data?.data ?? r.data
      return (p?.content ?? p ?? []) as LeaseLite[]
    },
    staleTime: 30_000,
  })
}

export default function LeasePicker({ value, onChange, statuses }: { value?: string; onChange: (l: LeaseLite) => void; statuses?: string[] }) {
  const { data = [], isLoading } = useLeases()
  const [q, setQ] = useState("")
  const rows = useMemo(() => data.filter(l => (!statuses || statuses.includes(l.status)) && l.lesseeName.toLowerCase().includes(q.trim().toLowerCase())), [data, q, statuses])
  return (
    <div style={{ width: 270, flexShrink: 0 }}>
      <input aria-label="Search tenants" placeholder="Search tenants" value={q} onChange={e => setQ(e.target.value)} style={{ ...inp, marginBottom: 8 }} />
      <div style={{ display: "flex", flexDirection: "column", gap: 6, maxHeight: 520, overflowY: "auto" }}>
        {isLoading && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</div>}
        {rows.map(l => (
          <button key={l.id} onClick={() => onChange(l)} aria-pressed={value === l.id}
            style={{ textAlign: "left", padding: "9px 12px", border: `1px solid ${value === l.id ? "var(--hf-primary)" : "var(--hf-border)"}`, background: value === l.id ? "var(--hf-indigo-soft)" : "var(--hf-surface)", borderRadius: 9, cursor: "pointer" }}>
            <div style={{ fontWeight: 700, fontSize: 13 }}>{l.lesseeName}</div>
            <div style={{ fontSize: 11, color: "var(--hf-text-muted)" }}>{l.status.replace(/_/g, " ").toLowerCase()}</div>
          </button>))}
        {!isLoading && rows.length === 0 && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No leases found</div>}
      </div>
    </div>
  )
}
