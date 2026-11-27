// The Payroll Bureau application: a menu inside the page and the bureau views.
import { useSearchParams } from "react-router-dom"
import { PayrollBureauPage } from "./PayrollBureauPage"
import { BureauWorkloadPage } from "./Operations"
import { BureauRolesPage } from "./Roles"
import { BureauExceptionsPage } from "./Exceptions"
import { BureauPaymentsPage } from "./Payments"
import { BureauCorrectionsPage } from "./Corrections"
import { BureauLeavePage } from "./Leave"
import { BureauReportsPage } from "./Reports"
import { BureauDesignPage } from "./Design"
import { BureauEmployeeAccessPage } from "./EmployeeAccess"
import { BureauFilingEvidencePage } from "./FilingEvidence"
import { BureauDashboard, type BureauView } from "./BureauDashboard"
import { BureauRunsPage, BureauCompliancePage, BureauBillingPage } from "./BureauPages"
import { BORDER, MUTED, NAVY, NAVY_TEXT } from "./uiStyles"

const MENU: [BureauView, string][] = [
  ["dashboard", "Dashboard"], ["clients", "Clients"], ["runs", "Payroll runs"], ["compliance", "Compliance"], ["billing", "Billing"], ["workload", "Workload"], ["exceptions", "Exceptions"], ["payments", "Payments"], ["corrections", "Corrections"], ["leave", "Leave"], ["reports", "Reports"], ["design", "Payslip design"], ["selfservice", "Employee access"], ["evidence", "Filing evidence"], ["roles", "Roles"],
]
const VIEWS = new Set<string>(MENU.map(m => m[0]))

export function BureauApp() {
  const [params, setParams] = useSearchParams()
  const raw = params.get("view") ?? "dashboard"
  const view: BureauView = (VIEWS.has(raw) ? raw : "dashboard") as BureauView
  const clientId = params.get("client")
  const tab = params.get("tab") ?? undefined

  const go = (v: BureauView, client?: string, t?: string) => {
    const next: Record<string, string> = { view: v }
    if (client) next.client = client
    if (client && t) next.tab = t
    setParams(next)
  }
  // Opening or closing a client inside the Clients view keeps the address in step.
  const openClient = (id: string | null) => go("clients", id ?? undefined)

  return (
    <div style={{ fontFamily: "'Inter', system-ui, sans-serif" }}>
      <nav aria-label="Payroll Bureau" style={{ display: "flex", gap: 4, borderBottom: `1px solid ${BORDER}`, marginBottom: 22, overflowX: "auto" as const }}>
        {MENU.map(([id, label]) => (
          <button key={id} onClick={() => go(id)} aria-current={view === id ? "page" : undefined} style={{
            padding: "10px 16px", background: "none", border: "none", whiteSpace: "nowrap" as const, cursor: "pointer", fontSize: 14,
            borderBottom: view === id ? `3px solid ${NAVY}` : "3px solid transparent", marginBottom: -1,
            color: view === id ? NAVY_TEXT : MUTED, fontWeight: view === id ? 700 : 500,
          }}>{label}</button>
        ))}
      </nav>
      {view === "dashboard" && <BureauDashboard onNavigate={go} />}
      {view === "clients" && <PayrollBureauPage initialClientId={clientId} initialTab={tab} onOpenClient={openClient} />}
      {view === "runs" && <BureauRunsPage go={go} />}
      {view === "compliance" && <BureauCompliancePage go={go} />}
      {view === "billing" && <BureauBillingPage go={go} />}
      {view === "workload" && <BureauWorkloadPage go={go} />}
      {view === "exceptions" && <BureauExceptionsPage go={go} />}
      {view === "payments" && <BureauPaymentsPage go={go} />}
      {view === "corrections" && <BureauCorrectionsPage />}
      {view === "leave" && <BureauLeavePage />}
      {view === "reports" && <BureauReportsPage />}
      {view === "design" && <BureauDesignPage />}
      {view === "selfservice" && <BureauEmployeeAccessPage />}
      {view === "evidence" && <BureauFilingEvidencePage />}
      {view === "roles" && <BureauRolesPage />}
    </div>
  )
}
