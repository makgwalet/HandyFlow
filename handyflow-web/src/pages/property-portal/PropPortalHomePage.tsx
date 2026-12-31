// src/pages/property-portal/PropPortalHomePage.tsx
//
// Per the agreed design (3 pages total, not 4 — no separate lease-detail
// route the way Warehousing/Collections Agency/etc. have a separate
// /clients/:clientId page): this single page does double duty. Zero
// leases -> empty state. Exactly one -> shows its full detail
// immediately, no extra click. More than one (agreed design decision 1
// — "query all leases") -> a picker list, selecting one shows its detail
// inline via local state, no route change.
import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Home, ChevronRight, Calendar, ClipboardCheck } from "lucide-react"
import { propPortalClient } from "../../api/propertyPortal.client"
import { portalError } from "../../api/portalClient"
import { money } from "../property/format"
import { toast } from "../../store/toast.store"
import { EmptyState } from "../../components/ui/EmptyState"
import { ErrorState } from "../../components/ui/ErrorState"
import { Skeleton } from "../../components/ui/Skeleton"
import { PortalFrame } from "../portal/PortalFrame"
import PropPortalAccount, { usePortalAccount } from "./PropPortalAccount"

const ACCENT_TEXT = "var(--hf-accent-text)";

interface LeaseSummary {
  leaseId: string; propertyName: string | null; propertyAddress: Record<string, string> | null
  unitNumber: string | null; lesseeName: string; startDate: string; endDate: string | null
  monthlyRent: number; depositAmount: number; depositPaid: boolean
  paymentDay: number; escalationRate: number; status: string
}
interface Payment {
  id: string; periodYear: number; periodMonth: number; amountDue: number; amountPaid: number
  dueDate: string; paidDate: string | null; status: string
}
interface InspectionReport {
  id: string; type: string; inspectedAt: string; inspectedBy: string | null
  overallCondition: string; notes: string | null; photoUrls: string[] | null
}

const unwrapList = <T,>(r: { data?: unknown }): T[] => { const d = (r.data as { data?: unknown })?.data ?? r.data; return Array.isArray(d) ? (d as T[]) : [] }
const fmtDate = (s: string | null) => s ? new Date(s).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"
export function PropPortalHomePage() {
  const [selectedLeaseId, setSelectedLeaseId] = useState<string | null>(null)

  const { data: leases = [], isLoading, isError, error, refetch } = useQuery<LeaseSummary[]>({
    queryKey: ["prop-portal-my-leases"],
    queryFn: async () => unwrapList(await propPortalClient.get("/api/v1/property/portal/leases")),
  })

  // Exactly one lease — go straight to its detail, no extra click.
  const activeLeaseId = selectedLeaseId ?? (leases.length === 1 ? leases[0].leaseId : null)
  const activeLease = leases.find(l => l.leaseId === activeLeaseId) ?? null

  return (
    <PortalFrame width={920} back={activeLease && leases.length > 1 ? { label: "All leases", onClick: () => setSelectedLeaseId(null) } : undefined}>
        {isLoading ? (
          <Skeleton shape="page" />
        ) : isError ? (
          <ErrorState title="Your lease could not be loaded" text={portalError(error)} onRetry={() => void refetch()} />
        ) : leases.length === 0 ? (
          <>
            <div className="hf-portal-head"><h1>Your lease</h1></div>
            <div className="hf-portal-card"><EmptyState title="No lease to show yet" text="Ask your landlord or agent to give this email address access." /></div>
          </>
        ) : !activeLease ? (
          <>
            <div className="hf-portal-head"><h1>Your leases</h1><p>Choose one to see its rent, requests and reports.</p></div>
            <ul className="hf-portal-pick">
              {leases.map(l => (
                <li key={l.leaseId}><button type="button" onClick={() => setSelectedLeaseId(l.leaseId)}>
                  <span className="face" aria-hidden="true"><Home size={20} /></span>
                  <span className="text"><strong>{l.propertyName ?? "Property"}{l.unitNumber ? `, unit ${l.unitNumber}` : ""}</strong><span>{fmtDate(l.startDate)} to {fmtDate(l.endDate)}</span></span>
                  <ChevronRight size={18} aria-hidden="true" />
                </button></li>
              ))}
            </ul>
          </>
        ) : (
          <LeaseDetail lease={activeLease} />
        )}
    </PortalFrame>
  )
}

function LeaseDetail({ lease }: { lease: LeaseSummary }) {
  const { data: payments = [] } = useQuery<Payment[]>({
    queryKey: ["prop-portal-payments", lease.leaseId],
    queryFn: async () => unwrapList(await propPortalClient.get(`/api/v1/property/portal/leases/${lease.leaseId}/payments`)),
  })
  const { data: inspections = [] } = useQuery<InspectionReport[]>({
    queryKey: ["prop-portal-inspections", lease.leaseId],
    queryFn: async () => unwrapList(await propPortalClient.get(`/api/v1/property/portal/leases/${lease.leaseId}/inspections`)),
  })

  const { data: account } = usePortalAccount(lease.leaseId)
  const legacyOutstanding = payments.filter(p => p.status !== "PAID").reduce((s, p) => s + (p.amountDue - p.amountPaid), 0)
  const outstanding = account ? Math.max(account.balance, 0) : legacyOutstanding

  return (
    <div>
      <div className="hf-portal-head"><h1>
        {lease.propertyName ?? "Property"}{lease.unitNumber ? `, unit ${lease.unitNumber}` : ""}
      </h1>
      <p>
        {lease.propertyAddress ? Object.values(lease.propertyAddress).filter(Boolean).join(", ") : ""}
      </p></div>

      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(220px, 100%), 1fr))", gap: 14, marginBottom: 24 }}>
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "16px 18px" }}>
          <div style={{ fontSize: 13, color: "var(--hf-text-muted)", fontWeight: 600, marginBottom: 4 }}>Monthly rent</div>
          <div style={{ fontSize: 20, fontWeight: 800, color: "var(--hf-text)" }}>{money(lease.monthlyRent)}</div>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Due on day {lease.paymentDay} of each month</div>
        </div>
        <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "16px 18px" }}>
          <div style={{ fontSize: 13, color: "var(--hf-text-muted)", fontWeight: 600, marginBottom: 4 }}>Owing now</div>
          <div style={{ fontSize: 20, fontWeight: 800, color: outstanding > 0 ? "var(--hf-danger-text)" : "var(--hf-success-text-strong)" }}>{money(outstanding)}</div>
          <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>{outstanding > 0 ? "Please settle via your usual payment method" : "All paid up"}</div>
        </div>
      </div>

      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: "16px 18px", marginBottom: 24 }}>
        <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 10 }}>
          <Calendar size={14} style={{ color: ACCENT_TEXT }} />
          <span style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase" as const, letterSpacing: 0.4 }}>Lease Details</span>
        </div>
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(min(200px, 100%), 1fr))", gap: 14, fontSize: 13 }}>
          <div><span style={{ color: "var(--hf-text-faint)" }}>Start date</span><br /><strong>{fmtDate(lease.startDate)}</strong></div>
          <div><span style={{ color: "var(--hf-text-faint)" }}>End date</span><br /><strong>{fmtDate(lease.endDate)}</strong></div>
          <div><span style={{ color: "var(--hf-text-faint)" }}>Deposit</span><br /><strong>{money(lease.depositAmount)} {lease.depositPaid ? "(Paid)" : "(Not yet paid)"}</strong></div>
          <div><span style={{ color: "var(--hf-text-faint)" }}>Annual escalation</span><br /><strong>{lease.escalationRate}%</strong></div>
        </div>
      </div>

      <PropPortalAccount leaseId={lease.leaseId} depositAmount={lease.depositAmount} />

      <div style={{ marginBottom: 14 }}>
        <button type="button" onClick={async () => {
          try { const r = await propPortalClient.get(`/api/v1/property/portal/leases/${lease.leaseId}/signed-lease`, { responseType: "blob" }); window.open(URL.createObjectURL(r.data as Blob), "_blank") }
          catch { toast.error("There is no signed lease on file yet.") }
        }} style={{ background: "transparent", border: "1px solid var(--hf-border)", borderRadius: 8, padding: "8px 14px", cursor: "pointer", fontWeight: 600 }}>Download my signed lease</button>
      </div>

      <div style={{ display: "flex", alignItems: "center", gap: 8, marginBottom: 10 }}>
        <ClipboardCheck size={14} style={{ color: ACCENT_TEXT }} />
        <span style={{ fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", textTransform: "uppercase" as const, letterSpacing: 0.4 }}>Inspection Reports</span>
      </div>
      {inspections.length === 0 ? (
        <p style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No inspection reports yet.</p>
      ) : (
        <div style={{ display: "flex", flexDirection: "column", gap: 8 }}>
          {inspections.map(i => (
            <div key={i.id} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 16px" }}>
              <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                <span style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)" }}>{i.type.replace(/_/g, " ")}</span>
                <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{fmtDate(i.inspectedAt)}</span>
              </div>
              <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Condition: {i.overallCondition} {i.inspectedBy ? `· By ${i.inspectedBy}` : ""}</div>
              {i.notes && <div style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 4 }}>{i.notes}</div>}
              {i.photoUrls && i.photoUrls.length > 0 && (
                <div style={{ display: "flex", gap: 6, marginTop: 8, flexWrap: "wrap" }}>
                  {i.photoUrls.map((url, idx) => (
                    <img key={idx} src={url} alt="Inspection photo" style={{ width: 64, height: 64, borderRadius: 6, objectFit: "cover", border: "1px solid var(--hf-border)" }} />
                  ))}
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
