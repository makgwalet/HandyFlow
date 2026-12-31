// src/api/payrollBureauPortal.client.ts — the bureau's clients and their employees use the same API.
import { portalClient } from './portalClient'

export const payrollBureauPortalApiClient = portalClient(() => window.location.pathname.startsWith('/payroll-bureau/portal/employee') ? 'payroll-employee' : 'payroll')
