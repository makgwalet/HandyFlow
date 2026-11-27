import { PortalShell } from "../accountant-portal/PortalShell"
import { space } from "../accountant-portal/portal-theme"
import { EmployeePortal } from "./EmployeePortal"

export function PayrollBureauPortalEmployeePage() {
  return (
    <PortalShell>
      <div style={{ maxWidth: 760, margin: "0 auto", padding: `${space(10)} ${space(5)} ${space(12)}` }}>
        <EmployeePortal />
      </div>
    </PortalShell>
  )
}
