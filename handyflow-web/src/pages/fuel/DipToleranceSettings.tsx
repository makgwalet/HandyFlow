import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { btnPrimary, card } from "../warehousing/whseUi"
import { asDipTolerance, dipToleranceRequest, dipToleranceSummary, toText, type DipTolerance, type DipToleranceText } from "./dipToleranceOps"

const unwrap = (r: any) => r.data?.data ?? r.data
const msg = (e: any, fb: string) => e?.response?.data?.message ?? fb

const field = { display: "block", marginTop: 4, width: 130 } as const

export default function DipToleranceSettings() {
  const qc = useQueryClient()
  const q = useQuery<DipTolerance>({ queryKey: ["fuel-dip-tolerance"], queryFn: async () => asDipTolerance(unwrap(await apiClient.get("/api/v1/fuel/dip-tolerance"))) })
  const [t, setT] = useState<DipToleranceText>({ toleranceLitres: "", tolerancePct: "", smsLitres: "", smsPct: "" })
  const [err, setErr] = useState("")

  useEffect(() => { if (q.data) setT(toText(q.data)) }, [q.data])

  const check = dipToleranceRequest(t)
  const save = useMutation({
    mutationFn: () => apiClient.put("/api/v1/fuel/dip-tolerance", "ok" in check ? check.ok : {}),
    onSuccess: () => { setErr(""); qc.invalidateQueries({ queryKey: ["fuel-dip-tolerance"] }) },
    onError: (e: any) => setErr(msg(e, "Could not save")),
  })
  if (!q.data) return <div style={{ ...card, padding: 16, marginTop: 14, fontSize: 12.5 }}>Loading dip alerts…</div>
  const set = (k: keyof DipToleranceText) => (e: React.ChangeEvent<HTMLInputElement>) => setT(s => ({ ...s, [k]: e.target.value }))
  const problem = "problem" in check ? check.problem : null

  return (
    <div style={{ ...card, padding: 16, marginTop: 14 }}>
      <h3 style={{ margin: "0 0 4px", fontSize: 14 }}>Dip shortfall alerts</h3>
      <p style={{ margin: "0 0 8px", fontSize: 12.5, color: "var(--hf-text-muted)" }}>
        A dip is never exactly the book figure: gauges and temperature move it a little. Set how far below the book a dip may come before anyone is alerted, and how big a shortfall must be before it also goes by SMS. Leave a box empty for no limit.
      </p>
      <p style={{ margin: "0 0 8px", fontSize: 12.5 }}>{dipToleranceSummary(q.data)}</p>
      <div style={{ display: "flex", gap: 16, flexWrap: "wrap", fontSize: 12.5 }}>
        <label>No alert up to (litres)<input aria-label="Tolerance in litres" inputMode="decimal" value={t.toleranceLitres} onChange={set("toleranceLitres")} style={field} /></label>
        <label>or up to (% of the book)<input aria-label="Tolerance in per cent" inputMode="decimal" value={t.tolerancePct} onChange={set("tolerancePct")} style={field} /></label>
        <label>SMS only above (litres)<input aria-label="SMS limit in litres" inputMode="decimal" value={t.smsLitres} onChange={set("smsLitres")} style={field} /></label>
        <label>or above (% of the book)<input aria-label="SMS limit in per cent" inputMode="decimal" value={t.smsPct} onChange={set("smsPct")} style={field} /></label>
      </div>
      {(problem || err) && <p role="alert" style={{ color: "var(--hf-danger-text)", fontSize: 12 }}>{problem ?? err}</p>}
      <button style={{ ...btnPrimary, marginTop: 8 }} disabled={save.isPending || !!problem} onClick={() => save.mutate()}>Save</button>
    </div>
  )
}
