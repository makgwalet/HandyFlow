// The learner's own records, read-only: their enrolments with attendance counts and recorded outcome, and their upcoming sessions.
import { useQuery } from "@tanstack/react-query"
import { trainProvPortalClient } from "../../api/trainProvPortal.client"
import { Skeleton } from "../../components/ui/Skeleton"
import { PortalFrame } from "../portal/PortalFrame"
import PortalEnrolmentCard from "./PortalEnrolmentCard"
import type { LearnerMe } from "./learnerPortalRules"

const muted = { color: "var(--hf-text-faint)", fontSize: 13 } as const

export function LearnerPortalHomePage() {
  const { data, isLoading, isError } = useQuery<LearnerMe>({
    queryKey: ["trainprov-learner-portal-me"],
    queryFn: async () => (await trainProvPortalClient.get("/api/v1/training-provider/portal/learner/me")).data,
  })
  return (
    <PortalFrame width={860}>
      <div style={{ display: "grid", gap: 16 }}>
        {isLoading && <Skeleton shape="page" />}
        {isError && <p role="alert" style={{ ...muted, color: "var(--hf-danger-text)" }}>Could not load your records. Try again later.</p>}
        {data && (
          <>
            <div className="hf-portal-head" style={{ margin: 0 }}><h1>{data.fullName}</h1><p>{data.learnerNo}</p><p>{data.note}</p></div>
            <h2 style={{ fontSize: 17, fontWeight: 700, margin: "8px 0 0" }}>Your programmes</h2>
            {data.enrolments.length === 0 ? <p style={muted}>No enrolments recorded yet.</p> : data.enrolments.map(e => <PortalEnrolmentCard key={e.enrolmentNo} e={e} />)}
            <h2 style={{ fontSize: 17, fontWeight: 700, margin: "8px 0 0" }}>Upcoming sessions</h2>
            {data.upcoming.length === 0 ? <p style={muted}>No upcoming sessions are scheduled.</p> : (
              <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden", background: "var(--hf-surface)" }}>
                {data.upcoming.map((s, i) => (
                  <div key={`${s.date}-${s.startTime}-${i}`} style={{ padding: "10px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                    <strong>{s.date}</strong> {s.startTime.slice(0, 5)} to {s.endTime.slice(0, 5)}{s.title ? ` · ${s.title}` : ""}{s.cohortName ? ` · ${s.cohortName}` : ""}
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </div>
    </PortalFrame>
  )
}
