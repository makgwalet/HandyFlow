import { describe, expect, it } from 'vitest'
import { incidentsCsv, inductionsCsv, permitsCsv, talksCsv } from './safetyExport'

describe('safety CSV export', () => {
  it('writes incidents with readable types and Yes/No', () => {
    const csv = incidentsCsv([{ label: 'INC-001', incidentType: 'LOST_TIME', occurredOn: '2026-12-01', location: 'Block A', description: 'Fell, "bruised" arm', injuredName: 'Sipho', injuredCompany: null,
      daysLost: 3, reportable: true, reportedOn: null, reportReference: null, rootCause: null, status: 'OPEN', openActions: 2 }])
    const lines = csv.trim().split('\r\n')
    expect(lines).toHaveLength(2)
    expect(lines[1]).toContain('Lost-time injury'); expect(lines[1]).toContain('Yes'); expect(lines[1]).toContain('"Fell, ""bruised"" arm"')
  })
  it('makes spreadsheet formulas safe', () => {
    expect(talksCsv([{ talkDate: '2026-12-02', topic: '=SUM(A1)', presenter: null, attendeeCount: 2, attendees: 'A\nB' }])).toContain("'=SUM(A1)")
    expect(talksCsv([{ talkDate: '2026-12-02', topic: 'PPE', presenter: null, attendeeCount: 2, attendees: 'A\nB' }])).toContain('A; B')
  })
  it('writes permits and inductions with state labels', () => {
    expect(permitsCsv([{ label: 'PTW-001', permitType: 'HOT_WORK', description: 'Welding', location: null, holderName: 'T', holderCompany: null, validFrom: '2026-12-01', validUntil: '2026-12-02', state: 'EXPIRED', closedOn: null }])).toContain('Hot work')
    expect(inductionsCsv([{ personName: 'T', company: null, inductedOn: '2026-12-01', validUntil: null, state: 'NONE', topics: null }])).toContain('No expiry')
  })
})
