// Cover overview: how much is insured, what it costs a year, and what needs attention.
import { useQuery } from "@tanstack/react-query"
import { useNavigate } from "react-router-dom"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { Empty, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { LINES, SCOPE_NOTICE, endingTone, isScopeRefusal, labelOf } from "./insurance.logic"
import { money } from "./parts"

interface Line { lineOfBusiness: string; policies: number; sumInsured: number; yearlyPremium: number }
interface Soon { id: string; policyNumber: string; insurerName: string; lineOfBusiness: string; assetReference: string | null; expiryDate: string; daysLeft: number }
interface Overview { totalSumInsured: number; yearlyPremium: number; inForce: number; startingLater: number; endingSoon: number; endedWithoutRenewal: number; byLine: Line[]; soon: Soon[]; assetsChecked: number; assetsWithoutCover: number }

function Tile({ label, value, sub, warn, onClick }: { label: string; value: string; sub?: string; warn?: boolean; onClick?: () => void }) {
  return (
    <div onClick={onClick} role={onClick ? "button" : undefined} style={{ ...card, flex: "1 1 170px", cursor: onClick ? "pointer" : undefined, borderColor: warn ? "var(--hf-warning, #d97706)" : undefined }}>
      <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-muted)", textTransform: "uppercase", letterSpacing: ".03em" }}>{label}</div>
      <div style={{ fontSize: 22, fontWeight: 700, margin: "4px 0" }}>{value}</div>
      {sub && <div style={muted}>{sub}</div>}
    </div>
  )
}

export default function OverviewTab() {
  const nav = useNavigate()
  const canSeeClaims = usePermissions(["INSURANCE_CLAIM_READ", "INSURANCE_CLAIM_MANAGE", "INSURANCE_CLAIM_SETTLE_APPROVE", "INSURANCE_AUDIT_READ", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const claims = useQuery<{ openClaims: number; openReserve: number; needAttention: number }>({ queryKey: ["ins-claim-totals"], enabled: canSeeClaims, queryFn: async () => { const r = await apiClient.get("/api/v1/insurance/claims/totals"); return ((r.data as any)?.data ?? r.data) } })
  const { data, isLoading, isError, error } = useQuery<Overview>({ queryKey: ["ins-overview"], queryFn: async () => { const r = await apiClient.get("/api/v1/insurance/overview"); return ((r.data as any)?.data ?? r.data) as Overview } })
  const canSeePremiums = usePermissions(["INSURANCE_PREMIUM_READ", "INSURANCE_PREMIUM_MANAGE", "INSURANCE_AUDIT_READ", "INSURANCE_MANAGE", "INSURANCE_ADMIN"])
  const prem = useQuery<{ overdueCount: number; overdueAmount: number; next30Count: number; next30Amount: number }>({ queryKey: ["ins-premium-totals"], enabled: canSeePremiums, queryFn: async () => { const r = await apiClient.get("/api/v1/insurance/premiums/totals"); return ((r.data as any)?.data ?? r.data) } })
  const rev = useQuery<{ overdue: number; dueSoon: number; underInsured: number }>({ queryKey: ["ins-review-totals"], queryFn: async () => { const r = await apiClient.get("/api/v1/insurance/reviews/totals"); return ((r.data as any)?.data ?? r.data) } })
  if (isLoading) return <Empty>Loading…</Empty>
  if (isError && isScopeRefusal(error)) return <Empty>{SCOPE_NOTICE}</Empty>
  if (isError || !data) return <Empty>Could not load the overview. Please try again.</Empty>
  const open = (id: string) => nav(`/insurance/policies/${id}`)
  return (
    <div>
      <SectionTitle>Cover overview</SectionTitle>
      <div style={{ display: "flex", gap: 12, flexWrap: "wrap", marginBottom: 16 }}>
        <Tile label="Total insured" value={money(data.totalSumInsured)} sub={`${data.inForce} ${data.inForce === 1 ? "policy" : "policies"} in force`} />
        <Tile label="Premium per year" value={money(data.yearlyPremium)} sub="All payment plans worked out to a year" />
        <Tile label="Ending in 60 days" value={String(data.endingSoon)} sub={data.endingSoon ? "With no renewal lined up" : "Nothing to renew soon"} warn={data.endingSoon > 0} onClick={() => nav("/insurance/policies")} />
        <Tile label="Ended, not renewed" value={String(data.endedWithoutRenewal)} sub="In the last 60 days" warn={data.endedWithoutRenewal > 0} />
        {data.assetsChecked > 0 && <Tile label="Assets without cover" value={String(data.assetsWithoutCover)} sub={`Of ${data.assetsChecked} vehicles, machines and buildings`} warn={data.assetsWithoutCover > 0} onClick={() => nav("/insurance/gaps")} />}
        {canSeeClaims && claims.data && <Tile label="Open claims" value={String(claims.data.openClaims)} sub={claims.data.openClaims ? `${money(claims.data.openReserve)} still expected${claims.data.needAttention ? ` · ${claims.data.needAttention} need attention` : ""}` : "No claims in progress"} warn={claims.data.needAttention > 0} onClick={() => nav("/insurance/claims")} />}
        {canSeePremiums && prem.data && <Tile label="Premiums" value={prem.data.overdueCount ? `${prem.data.overdueCount} overdue` : "None overdue"} sub={`${prem.data.next30Count} due in 30 days (${money(prem.data.next30Amount)})`} warn={prem.data.overdueCount > 0} onClick={() => nav("/insurance/premiums")} />}
        {rev.data && (rev.data.overdue + rev.data.dueSoon + rev.data.underInsured > 0) && <Tile label="Sum insured reviews" value={String(rev.data.overdue + rev.data.dueSoon)} sub={`${rev.data.overdue} overdue${rev.data.underInsured ? ` · ${rev.data.underInsured} under-insured` : ""}`} warn onClick={() => nav("/insurance/reviews")} />}
        {data.startingLater > 0 && <Tile label="Starting later" value={String(data.startingLater)} sub="Renewals or new cover not yet started" />}
      </div>

      <div style={{ fontSize: 13, fontWeight: 700, margin: "6px 0" }}>Needs attention</div>
      <div style={{ ...card, padding: 0, overflowX: "auto", marginBottom: 18 }}>
        {data.soon.length === 0 ? <Empty>Nothing runs out in the next 60 days.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Policy</th><th style={th}>Insurer</th><th style={th}>Cover</th><th style={th}>Ends</th></tr></thead>
            <tbody>{data.soon.map(s => (
              <tr key={s.id} onClick={() => open(s.id)} style={{ cursor: "pointer" }}>
                <td style={td}><b>{s.policyNumber}</b>{s.assetReference && <div style={muted}>{s.assetReference}</div>}</td>
                <td style={td}>{s.insurerName}</td>
                <td style={td}>{labelOf(LINES, s.lineOfBusiness)}</td>
                <td style={td}>{day(s.expiryDate)}<div style={{ marginTop: 3 }}><Pill tone={endingTone(s.daysLeft)}>{s.daysLeft <= 0 ? "Last day of cover" : `In ${s.daysLeft} day${s.daysLeft === 1 ? "" : "s"}`}</Pill></div></td>
              </tr>))}</tbody>
          </table>)}
      </div>

      <div style={{ fontSize: 13, fontWeight: 700, margin: "6px 0" }}>By type of cover</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {data.byLine.length === 0 ? <Empty>No policies in force yet.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Cover</th><th style={{ ...th, textAlign: "right" }}>Policies</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th><th style={{ ...th, textAlign: "right" }}>Premium per year</th></tr></thead>
            <tbody>{data.byLine.map(l => (
              <tr key={l.lineOfBusiness}><td style={td}>{labelOf(LINES, l.lineOfBusiness)}</td><td style={{ ...td, textAlign: "right" }}>{l.policies}</td><td style={{ ...td, textAlign: "right" }}>{money(l.sumInsured)}</td><td style={{ ...td, textAlign: "right" }}>{money(l.yearlyPremium)}</td></tr>))}</tbody>
          </table>)}
      </div>
    </div>
  )
}
