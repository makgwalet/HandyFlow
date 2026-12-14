// src/pages/projects/safetyExport.ts
// CSV files of the safety registers, for auditors and the client's safety agent.
import { toCsv, type Cell } from '../invoicing/csv'
import { permitTypeLabel, stateLabel, typeLabel } from './safety'

interface IncidentRow { label: string; incidentType: string; occurredOn: string; location: string | null; description: string; injuredName: string | null; injuredCompany: string | null
  daysLost: number; reportable: boolean; reportedOn: string | null; reportReference: string | null; rootCause: string | null; status: string; openActions: number }
interface TalkRow { talkDate: string; topic: string; presenter: string | null; attendeeCount: number; attendees: string | null }
interface PermitRow { label: string; permitType: string; description: string; location: string | null; holderName: string; holderCompany: string | null; validFrom: string; validUntil: string; state: string; closedOn: string | null }
interface InductionRow { personName: string; company: string | null; inductedOn: string; validUntil: string | null; state: string; topics: string | null }

const yn = (b: boolean) => (b ? 'Yes' : 'No')

export const incidentsCsv = (rows: IncidentRow[]) => toCsv(
  ['Ref', 'Date', 'Type', 'Location', 'What happened', 'Injured', 'Their company', 'Days lost', 'Reportable', 'Date reported', 'Report reference', 'Root cause', 'Status', 'Open actions'],
  rows.map((i): Cell[] => [i.label, i.occurredOn, typeLabel(i.incidentType), i.location, i.description, i.injuredName, i.injuredCompany, i.daysLost, yn(i.reportable), i.reportedOn,
    i.reportReference, i.rootCause, i.status, i.openActions]))

export const talksCsv = (rows: TalkRow[]) => toCsv(['Date', 'Topic', 'Presenter', 'Attended', 'Attendees'],
  rows.map((t): Cell[] => [t.talkDate, t.topic, t.presenter, t.attendeeCount, (t.attendees ?? '').split(/\r?\n/).filter(Boolean).join('; ')]))

export const permitsCsv = (rows: PermitRow[]) => toCsv(['Ref', 'Type', 'Work', 'Location', 'Issued to', 'Company', 'Valid from', 'Valid until', 'State', 'Closed on'],
  rows.map((p): Cell[] => [p.label, permitTypeLabel(p.permitType), p.description, p.location, p.holderName, p.holderCompany, p.validFrom, p.validUntil, stateLabel(p.state), p.closedOn]))

export const inductionsCsv = (rows: InductionRow[]) => toCsv(['Person', 'Company', 'Inducted on', 'Valid until', 'State', 'Topics'],
  rows.map((s): Cell[] => [s.personName, s.company, s.inductedOn, s.validUntil, stateLabel(s.state), s.topics]))
