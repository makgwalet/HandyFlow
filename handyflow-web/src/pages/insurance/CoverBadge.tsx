// "Covered until…" badge for the page of a vehicle, machine or building (in Fleet, Earthmoving or Property).
// Drop it in with the module's key and the asset's id:  <CoverBadge source="fleet" assetId={vehicle.id} />
// It shows nothing to people who may not see Insurance, and nothing while loading or if the call fails.
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { Pill, day } from "../projects/tabs/pmKit"
import { COVER_STATE_LABEL, coverTone } from "./insurance.logic"

interface Cover { state: string; coveredUntil: string | null; policyNumber: string | null; insurerName: string | null }

const SEE = ["INSURANCE_READ", "INSURANCE_POLICY_READ", "INSURANCE_POLICY_MANAGE", "INSURANCE_AUDIT_READ", "INSURANCE_MANAGE", "INSURANCE_ADMIN"] as const

export function CoverBadge({ source, assetId }: { source: "fleet" | "earthmoving" | "property"; assetId: string }) {
  // One check per permission, always the same six, so the hooks run in the same order every time.
  const held = SEE.map(p => usePermission(p))   // eslint-disable-line react-hooks/rules-of-hooks
  const allowed = held.some(Boolean)
  const { data } = useQuery<Cover>({
    queryKey: ["ins-cover", source, assetId], enabled: allowed, retry: false, staleTime: 60_000,
    queryFn: async () => { const r = await apiClient.get(`/api/v1/insurance/assets/${source}/${assetId}/cover`); return ((r.data as any)?.data ?? r.data) as Cover },
  })
  if (!allowed || !data) return null
  const text = data.state === "COVERED" && data.coveredUntil ? `Covered until ${day(data.coveredUntil)}` : COVER_STATE_LABEL[data.state] ?? data.state
  return <span title={data.policyNumber ? `${data.policyNumber}${data.insurerName ? ` · ${data.insurerName}` : ""}` : "Not on any policy"}><Pill tone={coverTone(data.state)}>{text}</Pill></span>
}
