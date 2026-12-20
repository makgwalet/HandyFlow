// Cover gaps: every vehicle, machine and building we know about, and whether a policy covers it today.
import { useMemo, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { useNavigate } from "react-router-dom"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Empty, Pill, ReasonDialog, SectionTitle, card, day, fail, muted, th, td } from "../projects/tabs/pmKit"
import { COVER_STATE_LABEL, SCOPE_NOTICE, coverTone, gapHeadline, isScopeRefusal } from "./insurance.logic"

interface Row { source: string; sourceName: string; assetId: string; name: string; reference: string | null; assetType: string; acquiredOn: string | null; state: string; coveredUntil: string | null; policyId: string | null; policyNumber: string | null; excluded: boolean; excludeReason: string | null }
interface Gap { total: number; covered: number; lapsed: number; startsLater: number; uncovered: number; excluded: number; sourcesChecked: string[]; rows: Row[] }
const FILTERS = [["open", "Needs attention"], ["all", "Everything"], ["covered", "Covered"], ["excluded", "Not needed"]] as const
const BASE = "/api/v1/insurance/cover-gap"

export default function CoverGapTab() {
  const canWrite = usePermissions(["INSURANCE_POLICY_MANAGE", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const nav = useNavigate(), qc = useQueryClient()
  const [filter, setFilter] = useState<(typeof FILTERS)[number][0]>("open")
  const [excluding, setExcluding] = useState<Row | null>(null)
  const { data, isLoading, isError, error } = useQuery<Gap>({ queryKey: ["ins-gap"], queryFn: async () => { const r = await apiClient.get(BASE); return ((r.data as any)?.data ?? r.data) as Gap } })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ins-gap"] }); qc.invalidateQueries({ queryKey: ["ins-overview"] }) }
  const undo = useMutation({
    mutationFn: (r: Row) => apiClient.delete(`${BASE}/exclusions/${r.source}/${r.assetId}`),
    onSuccess: () => { toast.success("Back in the report"); refresh() },
    onError: e => { void fail(e, "That did not work") },
  })
  const rows = useMemo(() => {
    const all = data?.rows ?? []
    switch (filter) {
      case "open": return all.filter(r => !r.excluded && r.state !== "COVERED")
      case "covered": return all.filter(r => !r.excluded && r.state === "COVERED")
      case "excluded": return all.filter(r => r.excluded)
      default: return all
    }
  }, [data, filter])
  if (isLoading) return <Empty>Loading…</Empty>
  if (isError && isScopeRefusal(error)) return <Empty>{SCOPE_NOTICE}</Empty>
  if (isError || !data) return <Empty>Could not load the report. Please try again.</Empty>
  return (
    <div>
      <SectionTitle>Cover gaps</SectionTitle>
      <div style={{ ...card, marginBottom: 12 }}>
        <div style={{ fontSize: 16, fontWeight: 700 }}>{gapHeadline(data.rows)}</div>
        <div style={{ ...muted, marginTop: 4 }}>
          {data.sourcesChecked.length === 0 ? "No Fleet, Earthmoving or Property module is switched on, so there is nothing to check." : `Checked ${data.total} asset${data.total === 1 ? "" : "s"} from ${data.sourcesChecked.join(", ")}.`}
          {" "}{data.covered} covered · {data.uncovered} without cover · {data.lapsed} on a lapsed policy · {data.startsLater} starting later · {data.excluded} marked not needed.
        </div>
        <div style={{ ...muted, marginTop: 4 }}>To close a gap, open the policy that covers the asset and add the asset under “Items covered”.</div>
      </div>
      <div style={{ display: "flex", gap: 8, marginBottom: 12, flexWrap: "wrap" }}>
        {FILTERS.map(([id, label]) => <Btn key={id} small kind={filter === id ? "primary" : "secondary"} onClick={() => setFilter(id)}>{label}</Btn>)}
      </div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {rows.length === 0 ? <Empty>{filter === "open" ? "Nothing needs attention." : "Nothing to show."}</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Asset</th><th style={th}>From</th><th style={th}>Cover</th><th style={th}>Policy</th>{canWrite && <th style={th} />}</tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.source + r.assetId}>
                <td style={td}><b>{r.name}</b>{r.reference && <div style={muted}>{r.reference}</div>}{r.acquiredOn && <div style={muted}>Bought {day(r.acquiredOn)}</div>}</td>
                <td style={td}>{r.sourceName}</td>
                <td style={td}>{r.excluded ? <Pill tone="neutral">Not needed</Pill> : <Pill tone={coverTone(r.state)}>{COVER_STATE_LABEL[r.state] ?? r.state}</Pill>}
                  {r.excluded && r.excludeReason && <div style={muted}>{r.excludeReason}</div>}
                  {!r.excluded && r.coveredUntil && <div style={muted}>until {day(r.coveredUntil)}</div>}</td>
                <td style={td}>{r.policyId ? <a href="#" onClick={e => { e.preventDefault(); nav(`/insurance/policies/${r.policyId}`) }}>{r.policyNumber}</a> : "—"}</td>
                {canWrite && <td style={td}>{r.excluded ? <Btn small disabled={undo.isPending} onClick={() => undo.mutate(r)}>Put back</Btn> : r.state !== "COVERED" && <Btn small onClick={() => setExcluding(r)}>Not needed</Btn>}</td>}
              </tr>))}</tbody>
          </table>)}
      </div>
      {excluding && (
        <ReasonDialog title={`${excluding.name} does not need cover`} confirm="Mark as not needed" required max={300} label="Why" intro="For example: the owner insures this building, or it is a trailer covered under another policy. It stays out of the report until you put it back."
          onSubmit={async reason => { await apiClient.post(`${BASE}/exclusions`, { source: excluding.source, assetId: excluding.assetId, reason }); toast.success("Marked as not needed"); refresh() }} onClose={() => setExcluding(null)} />)}
    </div>
  )
}
