import { describe, expect, it } from 'vitest'
import { eSigningProblem } from './esigningRules'

describe('e-signing exclusions', () => {
  it('stops a will, a bill of exchange or a sale of land by title, in any case', () => {
    expect(eSigningProblem('OTHER', 'Last Will and Testament of J Smith', '', '')).not.toBeNull()
    expect(eSigningProblem('OTHER', 'BILL OF EXCHANGE no 4', '', '')).not.toBeNull()
    expect(eSigningProblem('OTHER', 'Sale of land at 12 Main Road', '', '')).not.toBeNull()
  })
  it('stops a lease of more than twenty years, not exactly twenty', () => {
    expect(eSigningProblem('LEASE', 'Office lease', '2027-01-01', '2047-01-02')).not.toBeNull()
    expect(eSigningProblem('LEASE', 'Office lease', '2027-01-01', '2047-01-01')).toBeNull()
    expect(eSigningProblem('EQUIPMENT_HIRE', 'Crane hire', '2027-01-01', '2060-01-01')).toBeNull()
  })
  it('lets ordinary contracts and unset dates through', () => {
    expect(eSigningProblem('SERVICE_AGREEMENT', 'Facilities Maintenance SLA', '2027-01-01', '2028-12-31')).toBeNull()
    expect(eSigningProblem('LEASE', 'Office lease', '', '')).toBeNull()
  })
})
