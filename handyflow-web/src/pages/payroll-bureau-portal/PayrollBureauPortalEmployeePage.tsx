import { PortalShell } from "../accountant-portal/PortalShell"
import { EmployeePortal } from "./EmployeePortal"

export function PayrollBureauPortalEmployeePage() {
  return (
    <PortalShell>
      <div>
        <EmployeePortal />
      </div>
    </PortalShell>
  )
}
