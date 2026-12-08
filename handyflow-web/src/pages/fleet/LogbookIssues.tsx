// src/pages/fleet/LogbookIssues.tsx
//
// Issued SARS logbooks for one vehicle. Issuing stores the PDF exactly as handed over; the list downloads that stored file,
// so correcting a trip later never changes a logbook that has already been issued.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useIdempotencyKey } from "./idempotency"

export interface LogbookIssue {
  id: string; documentNumber: string; periodFrom: string; periodTo: string; driverId: string | null; checkCode: string
  totalKm: number; businessKm: number; privateKm: number; tripCount: number; issuedAt: string; fileName: string
}

const errorOf = (e: unknown) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? "Something went wrong. Try again."
const day = (iso: string) => new Date(iso).toLocaleDateString("en-ZA")
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, border: "none", background: "var(--hf-brand)", color: "var(--hf-on-brand, #fff)", fontWeight: 700, fontSize: 12.5, cursor: "pointer" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-2, #eef2f6)", color: "var(--hf-text)" }

export default function LogbookIssues({ vehicleId, from, to, driverId, driverName, canIssue }: { vehicleId: string; from: string; to: string; driverId: string; driverName: (id: string | null) => string; canIssue: boolean }) {
  const qc = useQueryClient()
  const key = useIdempotencyKey()
  const [confirming, setConfirming] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const base = `/api/v1/fleet/vehicles/${vehicleId}/logbook-issues`
  const { data, isError, refetch } = useQuery<LogbookIssue[]>({
    queryKey: ["fleet", "logbook-issues", vehicleId],
    queryFn: async () => { const d = (await apiClient.get(base)).data?.data; return Array.isArray(d) ? d : [] },
  })
  const issue = useMutation({
    mutationFn: () => apiClient.post(base, { from: from || null, to: to || null, driverId: driverId || null }, key.config()),
    onSuccess: () => { key.renew(); setConfirming(false); setError(null); qc.invalidateQueries({ queryKey: ["fleet", "logbook-issues", vehicleId] }) },
    onError: e => { key.afterError(e); setConfirming(false); setError(errorOf(e)) },
  })
  const download = async (i: LogbookIssue) => {
    try {
      const res = await apiClient.get(`${base}/${i.id}/download`, { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "application/pdf" }))
      const a = document.createElement("a"); a.href = url; a.download = i.fileName; a.click(); URL.revokeObjectURL(url)
    } catch (e) { setError(errorOf(e)) }
  }
  const rows = data ?? []
  return (
    <div aria-label="Issued logbooks" style={{ marginTop: 14, paddingTop: 12, borderTop: "1px solid var(--hf-border-subtle)" }}>
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        <span style={{ fontSize: 13, fontWeight: 700 }}>Issued logbooks</span>
        {canIssue && !confirming && <button type="button" style={btn} onClick={() => { setConfirming(true); setError(null) }}>Issue logbook</button>}
        {canIssue && confirming && <>
          <span style={{ fontSize: 12.5 }}>Keep a fixed copy of this period{driverId ? ` for ${driverName(driverId)}` : ""}? It cannot be changed afterwards.</span>
          <button type="button" style={btn} disabled={issue.isPending} onClick={() => issue.mutate()}>Yes, issue it</button>
          <button type="button" style={ghost} onClick={() => setConfirming(false)}>Cancel</button>
        </>}
      </div>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12.5, marginTop: 6 }}>{error}</div>}
      {isError && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>Couldn't load the issued logbooks. <button type="button" style={ghost} onClick={() => refetch()}>Try again</button></p>}
      {data && rows.length === 0 && <p role="status" style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "6px 0 0" }}>Nothing issued for this vehicle yet.</p>}
      <ul style={{ listStyle: "none", margin: "6px 0 0", padding: 0 }}>{rows.map(i => (
        <li key={i.id} aria-label={`Issued ${i.documentNumber} ${i.periodFrom}`} style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap", padding: "7px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
          <div>
            <strong>{i.documentNumber}</strong> · {day(i.periodFrom)} to {day(i.periodTo)} · {driverName(i.driverId)}
            <div style={{ fontSize: 11.5, color: "var(--hf-text-muted)" }}>{i.totalKm.toLocaleString("en-ZA")} km ({i.businessKm.toLocaleString("en-ZA")} business, {i.privateKm.toLocaleString("en-ZA")} private) · {i.tripCount} trips · issued {day(i.issuedAt)} · check code {i.checkCode}</div>
          </div>
          <button type="button" style={ghost} aria-label={`Download issued ${i.documentNumber} ${i.periodFrom}`} onClick={() => download(i)}>Download</button>
        </li>))}
      </ul>
    </div>
  )
}
