// src/types/recruitmentAgency.types.ts — staff-facing types

export interface AgencyClient {
  id: string
  tradingName: string
  registrationNumber: string | null
  industry: string | null
  placementFeePct: number | null
  effectivePlacementFeePct: number
  guaranteePeriodDays: number | null
  contactName: string | null
  contactEmail: string | null
  contactPhone: string | null
  onboardedAt: string
  status: "ACTIVE" | "INACTIVE"
  notes: string | null
  createdAt: string
}

export interface Requisition {
  id: string
  clientId: string
  clientName: string
  requisitionNumber: string
  title: string
  description: string | null
  salaryMin: number | null
  salaryMax: number | null
  location: string | null
  employmentType: string
  status: "OPEN" | "FILLED" | "CANCELLED" | "ON_HOLD"
  targetStartDate: string | null
  notes: string | null
  candidateCount: number
  createdAt: string
}

export interface Candidate {
  id: string
  fullName: string
  email: string | null
  phone: string | null
  currentTitle: string | null
  currentEmployer: string | null
  skills: string | null
  source: string | null
  cvFileName: string | null
  hasCv: boolean
  notes: string | null
  status: "ACTIVE" | "PLACED" | "DO_NOT_CONTACT" | "ERASED"
  createdAt: string
  city: string | null
  province: string | null
  noticePeriod: NoticePeriod | null
  expectedSalary: number | null
  workAuthorisation: WorkAuthorisation | null
  yearsExperience: number | null
  highestQualification: string | null
}

export type NoticePeriod = "IMMEDIATE" | "ONE_WEEK" | "TWO_WEEKS" | "ONE_MONTH" | "TWO_MONTHS" | "THREE_MONTHS_PLUS"
export const NOTICE_LABEL: Record<NoticePeriod, string> = {
  IMMEDIATE: "Available now", ONE_WEEK: "1 week", TWO_WEEKS: "2 weeks", ONE_MONTH: "1 month", TWO_MONTHS: "2 months", THREE_MONTHS_PLUS: "3 months or more",
}
export type WorkAuthorisation = "SA_CITIZEN" | "PERMANENT_RESIDENT" | "WORK_PERMIT" | "NEEDS_PERMIT"
export const WORK_AUTH_LABEL: Record<WorkAuthorisation, string> = {
  SA_CITIZEN: "South African citizen", PERMANENT_RESIDENT: "Permanent resident", WORK_PERMIT: "Work permit", NEEDS_PERMIT: "Needs a work permit",
}

export interface Placement {
  id: string
  requisitionId: string
  requisitionTitle: string
  candidateId: string
  candidateName: string
  clientId: string
  stage: string
  offeredSalary: number | null
  placementFeeAmount: number | null
  placedAt: string | null
  guaranteeEndsAt: string | null
  notes: string | null
  createdAt: string
  consentOnFile?: boolean
  agreementOnFile?: boolean
  feePct?: number | null
  feeSource?: "AGREEMENT" | "CLIENT" | "AGENCY_DEFAULT" | "REPLACEMENT" | null
}

export interface StageHistory {
  id: string
  fromStage: string | null
  toStage: string
  notes: string | null
  changedAt: string
}

export interface AgencyInvoice {
  id: string
  invoiceNumber: string
  description: string
  invoiceDate: string
  dueDate: string
  subtotal: number
  vatAmount: number
  vatType?: string | null
  vatRate?: number | null
  total: number
  amountPaid: number
  balance: number
  status: "DRAFT" | "SENT" | "PARTIAL" | "PAID" | "OVERDUE" | "CREDITED"
  sentAt: string | null
  paidAt: string | null
  creditedAmount?: number
  refundDue?: number
  creditNoteRequired?: boolean
  creditNoteReason?: string | null
}

export interface CreditNote {
  id: string
  invoiceId: string
  creditNoteNumber: string
  reason: string
  subtotal: number
  vatAmount: number
  total: number
  issuedByName: string | null
  issuedAt: string
}

export interface PortalAccessGrant {
  id: string
  inviteEmail: string
  status: "PENDING" | "ACTIVE" | "REVOKED"
  invitedAt: string
  acceptedAt: string | null
  revokedAt: string | null
}

// Stages, in pipeline order — used for the advance-stage dropdown and badge coloring
export const PLACEMENT_STAGES = [
  "SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED",
  "PLACED", "GUARANTEE_PERIOD", "COMPLETED",
] as const
// What the "Advance stage" list offers. PLACED opens the Mark placed form (it records the salary and the fee); the server refuses
// every other stage name, and refuses PLACED here, so nothing else is offered.
export const ADVANCE_STAGE_CHOICES = ["SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED", "PLACED"] as const
export const TERMINAL_STAGES = ["REJECTED_BY_CLIENT", "WITHDRAWN", "CANDIDATE_DECLINED", "FAILED_GUARANTEE", "COMPLETED"]

// ── Phase 1A: agreements, consent, submission settings ──────────────────────

export const AGREEMENT_TYPES: { value: string; label: string }[] = [
  { value: "TERMS_OF_BUSINESS", label: "Terms of business" },
  { value: "RETAINER", label: "Retainer" },
  { value: "EXCLUSIVE_MANDATE", label: "Exclusive mandate" },
  { value: "CONTINGENT_MANDATE", label: "Contingent mandate" },
]

export const CONSENT_PURPOSES: { value: string; label: string }[] = [
  { value: "SUBMISSION_TO_CLIENTS", label: "Send my CV and details to clients" },
  { value: "TALENT_DATABASE", label: "Keep my CV and details on file" },
]

export const CONSENT_SOURCES: { value: string; label: string }[] = [
  { value: "WRITTEN", label: "Signed form" },
  { value: "EMAIL", label: "Email" },
  { value: "ONLINE", label: "Online form" },
  { value: "VERBAL", label: "Verbal (note who and when)" },
]

export interface Agreement {
  id: string
  clientId: string
  agreementType: string
  title: string
  status: "DRAFT" | "ACTIVE" | "TERMINATED"
  inForce: boolean
  feePct: number | null
  guaranteeDays: number | null
  paymentTermsDays: number | null
  exclusive: boolean
  replacementTerms: string | null
  validFrom: string
  validTo: string | null
  signedOn: string | null
  signedByName: string | null
  notes: string | null
  terminatedAt: string | null
  terminationReason: string | null
  createdAt: string
  signedFileName: string | null
}

export interface AgreementInput {
  agreementType: string
  title: string
  feePct?: number | null
  guaranteeDays?: number | null
  paymentTermsDays?: number | null
  exclusive: boolean
  replacementTerms?: string | null
  validFrom: string
  validTo?: string | null
  signedOn?: string | null
  signedByName?: string | null
  notes?: string | null
}

export interface Consent {
  id: string
  purpose: string
  source: string
  statementVersion: string
  reference: string | null
  grantedOn: string
  expiresOn: string
  valid: boolean
  state: "VALID" | "EXPIRED" | "WITHDRAWN" | "NOT_YET_VALID"
  withdrawnAt: string | null
  withdrawalReason: string | null
  recordedByName: string | null
  createdAt: string
}

export interface ConsentStatement { version: string; statement: string; defaultMonths: number }

// ── Phase 1B: applications (candidates being considered for a role) ─────────

export type ApplicationStage = "APPLIED" | "SCREENING" | "SHORTLISTED" | "SUBMITTED" | "REJECTED" | "WITHDRAWN"

export const APPLICATION_SOURCES: { value: string; label: string }[] = [
  { value: "DATABASE", label: "Our database" },
  { value: "REFERRAL", label: "Referral" },
  { value: "LINKEDIN", label: "LinkedIn" },
  { value: "JOB_BOARD", label: "Job board" },
  { value: "OTHER", label: "Other" },
]

export interface Application {
  id: string
  requisitionId: string
  candidateId: string
  candidateName: string
  candidateTitle: string | null
  stage: ApplicationStage
  source: string | null
  screeningScore: number | null
  screeningNotes: string | null
  rejectionReason: string | null
  placementId: string | null
  createdAt: string
  updatedAt: string
}

export interface CandidateAccess {
  id: string
  inviteEmail: string
  status: "PENDING" | "ACTIVE" | "REVOKED"
  invitedAt: string
  acceptedAt: string | null
  revokedAt: string | null
}

export interface RoleVisibility { requisitionId: string; visible: boolean; summary: string | null }

// ── Overview and reports ─────────────────────────────────────────────────────

export interface AttentionItem { kind: string; severity: "HIGH" | "MEDIUM" | "LOW"; title: string; detail: string; section: string; refId: string | null }

export interface AgencyDashboard {
  openRoles: number; quietRoles: number; applicationsToScreen: number; activeApplications: number; atClient: number
  inGuarantee: number; guaranteesEndingSoon: number
  placementsThisMonth: number; feesThisMonth: number
  outstanding: number; overdue: number; invoicesNeedingCredit: number
  consentsExpiring: number; agreementsExpiring: number; erasureRequests: number; replacementsOwed: number
  attention: AttentionItem[]
}

export interface PipelineCard {
  kind: "APPLICATION" | "PLACEMENT"; id: string; stage: string; candidateId: string; candidateName: string
  requisitionId: string; roleTitle: string; clientName: string; daysInStage: number; score: number | null; source: string | null; warning: string | null
}

export interface RoleRow {
  id: string; number: string; title: string; clientId: string; clientName: string; status: Requisition["status"]
  location: string | null; employmentType: string | null; applications: number; atClient: number; placed: number
  daysOpen: number; shownToCandidates: boolean; createdAt: string
}

export interface InvoiceRow extends AgencyInvoice { clientId: string; clientName: string; overdue: boolean; daysLate: number }

export interface ReportInfo { type: string; title: string; description: string; group: string; usesDates: boolean }
export interface ReportColumn { key: string; label: string; type: "TEXT" | "NUMBER" | "MONEY" | "PERCENT" | "DATE" }
export interface ReportTable { type: string; title: string; note: string; columns: ReportColumn[]; rows: (string | number | null)[][]; totals: (string | number | null)[] | null }

export interface Refund { id: string; invoiceId: string; amount: number; refundedOn: string; method: string; reference: string | null; recordedByName: string | null; createdAt: string }

export interface ErasureRequestRow {
  id: string; candidateId: string; candidateName: string; status: "PENDING" | "COMPLETED" | "REFUSED"; requestedAt: string; reason: string | null
  decidedAt: string | null; decidedByName: string | null; decisionNote: string | null; openApplications: number; liveEngagements: number; blocker: string | null
}

// ── Client profile ───────────────────────────────────────────────────────────

export type ContactRole = "HIRING_MANAGER" | "HR" | "FINANCE" | "DECISION_MAKER" | "OTHER"
export const CONTACT_ROLE_LABEL: Record<ContactRole, string> = {
  HIRING_MANAGER: "Hiring manager", HR: "HR", FINANCE: "Finance / accounts", DECISION_MAKER: "Decision maker", OTHER: "Other",
}

export interface ClientDetails {
  physicalAddress: string | null; city: string | null; province: string | null; postalCode: string | null
  website: string | null; businessFocus: string | null; companySize: string | null
  preferredContactMethod: string | null; accountOwnerName: string | null
}

export interface ClientContact {
  id: string; fullName: string; jobTitle: string | null; email: string | null; phone: string | null
  role: ContactRole; primary: boolean; receivesInvoices: boolean
}

export type InteractionKind = "CALL" | "EMAIL" | "MEETING" | "NOTE" | "OTHER"

export interface ClientInteraction {
  id: string; contactId: string | null; contactName: string | null; kind: InteractionKind; summary: string
  occurredAt: string; followUpOn: string | null; createdByName: string | null
}

export interface ClientSignal { level: "GOOD" | "WATCH" | "RISK" | "INFO"; text: string }

export interface ClientScorecard {
  rolesTotal: number; rolesOpen: number; rolesFilled: number; fillRatePct: number | null; avgDaysToFill: number | null
  submissions: number; interviews: number; offers: number; placements: number
  interviewRatePct: number | null; placementRatePct: number | null
  guaranteeFailures: number; guaranteeFailurePct: number | null
  billed: number; collected: number; outstanding: number; avgDaysToPay: number | null; overdueInvoices: number
  clientSince: string | null; isNew: boolean; daysSinceContact: number | null; followUpsDue: number
  topRejectionReasons: { reason: string; count: number }[]
  signals: ClientSignal[]
}

export interface ClientPlacementRow {
  placementId: string
  requisitionId: string
  roleTitle: string
  candidateId: string
  candidateName: string
  stage: string
  offeredSalary: number | null
  feeAmount: number | null
  placedAt: string | null
  guaranteeEndsAt: string | null
  invoiceId: string | null
  invoiceNumber: string | null
  invoiceStatus: string | null
  invoiceTotal: number | null
  outstanding: number | null
}

export interface ClientProfileData {
  client: AgencyClient
  details: ClientDetails
  contacts: ClientContact[]
  scorecard: ClientScorecard
  recentActivity: ClientInteraction[]
}

// ── Candidate profile ────────────────────────────────────────────────────────

export interface CandidateProfileData {
  candidate: Candidate
  summary: string | null
  linkedinUrl: string | null
  willingToRelocate: boolean
  workPermitExpiresOn: string | null
  completeness: { pct: number; missing: string[] }
  warnings: string[]
  applications: { id: string; requisitionId: string; roleTitle: string; clientName: string; stage: string; appliedAt: string; rejectionReason: string | null }[]
  placements: { id: string; requisitionId: string; roleTitle: string; clientName: string; stage: string; submittedAt: string | null; placedAt: string | null }[]
  consents: { purpose: string; grantedOn: string; expiresOn: string; status: "ACTIVE" | "EXPIRED" | "WITHDRAWN" }[]
  activity: { at: string; text: string }[]
}

// ── Role brief and advert check ──────────────────────────────────────────────

export interface AdvertFinding { level: "BLOCK" | "WARN" | "INFO"; field: string; text: string }
export interface AdvertCheck { hasBlocks: boolean; findings: AdvertFinding[]; readinessPct: number; missing: string[] }

export interface RequisitionBrief {
  requirements: string | null; mustHaveSkills: string | null; niceToHaveSkills: string | null
  minExperienceYears: number | null; minQualification: string | null; salaryPeriod: "MONTH" | "YEAR" | "HOUR"
  benefits: string | null; workArrangement: "ONSITE" | "HYBRID" | "REMOTE" | null; province: string | null
  contractMonths: number | null; headcount: number; hiringContactId: string | null; closingDate: string | null
  probationMonths: number | null; reportsTo: string | null; workHours: string | null
  designatedGroupPreference: boolean; eeStatement: string | null; inherentRequirements: string | null
  vettingChecks: string | null; foreignNationalsConsidered: boolean
}

export interface RequisitionBriefData {
  requisition: Requisition; brief: RequisitionBrief; check: AdvertCheck
  wordingConfirmedBy: string | null; wordingConfirmedAt: string | null; advertPreview: string
}

export const SA_PROVINCES = ["Eastern Cape", "Free State", "Gauteng", "KwaZulu-Natal", "Limpopo", "Mpumalanga", "Northern Cape", "North West", "Western Cape"]

export interface RoleMatch {
  candidateId: string; fullName: string; currentTitle: string | null; city: string | null; yearsExperience: number | null
  noticePeriod: string | null; skills: string | null; hasCv: boolean; score: number
  matchedMust: string[]; missingMust: string[]; reasons: string[]; warnings: string[]
}
export interface RoleMatches { requisitionId: string; title: string; hasCriteria: boolean; considered: number; alreadyOnRole: number; matches: RoleMatch[] }

export type InterviewKind = "PHONE" | "VIDEO" | "IN_PERSON"
export type InterviewStatus = "SCHEDULED" | "DONE" | "CANCELLED" | "NO_SHOW"
export const INTERVIEW_KIND_LABEL: Record<InterviewKind, string> = { PHONE: "Phone", VIDEO: "Video call", IN_PERSON: "In person" }

export interface Interview {
  id: string
  requisitionId: string
  roleTitle: string
  candidateId: string
  candidateName: string
  round: number
  kind: InterviewKind
  scheduledAt: string
  durationMinutes: number
  location: string | null
  interviewer: string | null
  status: InterviewStatus
  outcomeNotes: string | null
  bookedBy: string | null
  candidateHasEmail: boolean
  inviteSentAt: string | null
  reminderSentAt: string | null
  candidateHasPhone: boolean
  smsSentAt: string | null
  candidateResponse: "CONFIRMED" | "DECLINED" | null
  candidateResponseAt: string | null
  candidateResponseNote: string | null
  result: InterviewResult | null
}

export type Recommendation = "STRONG_YES" | "YES" | "MAYBE" | "NO"
export const RECOMMENDATION_LABEL: Record<Recommendation, string> = { STRONG_YES: "Strong yes", YES: "Yes", MAYBE: "Maybe", NO: "No" }
export interface CriterionScore { name: string; score: number }
export interface InterviewResult {
  rating: number; recommendation: Recommendation; criteria: CriterionScore[]; criteriaAverage: number | null
  recordedAt: string | null; recordedBy: string | null
}
export interface InterviewResultInput { rating: number; recommendation: Recommendation; criteria: CriterionScore[] }

/** What a candidate sees behind the reply link in their email or text. */
export interface PublicInterview {
  candidateFirstName: string
  agencyName: string | null
  agencyEmail: string | null
  agencyPhone: string | null
  roleTitle: string | null
  when: string
  durationMinutes: number
  how: string
  interviewer: string | null
  status: string
  canAnswer: boolean
  response: "CONFIRMED" | "DECLINED" | null
}

export interface BookedInterview { interview: Interview; clashes: string[]; emailNote: string | null }

export interface BookInterviewInput {
  candidateId: string
  round?: number
  kind: InterviewKind
  scheduledAt: string
  durationMinutes?: number
  location?: string
  interviewer?: string
  sendInvite?: boolean
}

export type MessageChannel = "PHONE" | "EMAIL" | "WHATSAPP" | "SMS" | "IN_PERSON" | "OTHER"
export const MESSAGE_CHANNEL_LABEL: Record<MessageChannel, string> = { PHONE: "Phone", EMAIL: "Email", WHATSAPP: "WhatsApp", SMS: "SMS", IN_PERSON: "In person", OTHER: "Other" }

export interface CandidateMessage {
  id: string
  requisitionId: string | null
  roleTitle: string | null
  channel: MessageChannel
  direction: "SENT" | "RECEIVED"
  summary: string
  occurredAt: string
  loggedBy: string | null
}

export interface SavedSearch {
  id: string
  name: string
  city: string | null
  province: string | null
  notice: string | null
  workAuth: string | null
  minYears: number | null
  hasCv: boolean
  skills: string | null
  savedBy: string | null
}

/** What was read from a CV. Nothing is saved until a person applies it. */
export interface CvSuggestions {
  fullName: string | null
  email: string | null
  phone: string | null
  linkedinUrl: string | null
  city: string | null
  province: string | null
  highestQualification: string | null
  yearsExperience: number | null
  currentTitle: string | null
  currentEmployer: string | null
  skills: string[]
  note: string | null
}

// ── Temp staffing ────────────────────────────────────────────────────────────

export interface TempAssignment {
  id: string
  clientId: string
  clientName: string
  candidateId: string
  candidateName: string
  roleTitle: string
  startDate: string
  endDate: string | null
  payRate: number
  billRate: number
  overtimeAfterHours: number
  overtimePayMultiplier: number
  overtimeBillMultiplier: number
  sundayPayMultiplier: number
  sundayBillMultiplier: number
  holidayPayMultiplier: number
  holidayBillMultiplier: number
  status: "ACTIVE" | "ENDED"
  notes: string | null
  createdAt: string
}

export interface TempAssignmentInput {
  clientId: string
  candidateId: string
  roleTitle: string
  startDate: string
  endDate: string | null
  payRate: number
  billRate: number
  overtimeAfterHours: number
  overtimePayMultiplier: number
  overtimeBillMultiplier: number
  sundayPayMultiplier: number
  sundayBillMultiplier: number
  holidayPayMultiplier: number
  holidayBillMultiplier: number
  notes: string | null
}

export type TimesheetStatus = "DRAFT" | "SUBMITTED" | "APPROVED" | "REJECTED"

export interface Timesheet {
  id: string
  assignmentId: string
  weekStart: string
  hours: number[]
  totalHours: number
  regularHours: number
  overtimeHours: number
  payAmount: number
  billAmount: number
  sundayHours: number
  holidayHours: number
  dayKinds: ("NORMAL" | "SUNDAY" | "HOLIDAY")[]
  extraHolidays: boolean[]
  amountsFinal: boolean
  status: TimesheetStatus
  notes: string | null
  submittedAt: string | null
  decidedByName: string | null
  decidedAt: string | null
  rejectReason: string | null
  invoiceId: string | null
  clientResponse: "CONFIRMED" | "DISPUTED" | null
  clientResponseName: string | null
  clientResponseAt: string | null
  clientComment: string | null
}

export interface PendingTimesheet { timesheet: Timesheet; candidateName: string; clientName: string; roleTitle: string }

export interface ClientBillable { clientId: string; clientName: string; weeks: number; hours: number; billAmount: number; payAmount: number; margin: number }

export interface TempInvoiceRow { invoiceId: string; invoiceNumber: string; clientId: string; clientName: string; invoiceDate: string; total: number; status: string; weeks: number }

// ── Assessments ──────────────────────────────────────────────────────────────

export type AssessmentKind = "SKILLS_TEST" | "PSYCHOMETRIC" | "REFERENCE_CHECK" | "QUALIFICATION_CHECK" | "CRIMINAL_CHECK" | "CREDIT_CHECK" | "MEDICAL" | "OTHER"
export const ASSESSMENT_KIND_LABEL: Record<AssessmentKind, string> = {
  SKILLS_TEST: "Skills test", PSYCHOMETRIC: "Psychometric", REFERENCE_CHECK: "Reference check", QUALIFICATION_CHECK: "Qualification check",
  CRIMINAL_CHECK: "Criminal record check", CREDIT_CHECK: "Credit check", MEDICAL: "Medical", OTHER: "Other",
}
export type AssessmentResult = "PASS" | "FAIL" | "INCONCLUSIVE"

export interface Assessment {
  id: string; candidateId: string; requisitionId: string | null; roleTitle: string | null
  kind: AssessmentKind; title: string; provider: string | null; assessedOn: string
  status: "PENDING" | "COMPLETED"; result: AssessmentResult | null
  score: number | null; maxScore: number | null; percent: number | null
  notes: string | null; hasFile: boolean; fileName: string | null; recordedByName: string | null; createdAt: string
}

export interface AssessmentInput {
  requisitionId: string | null; kind: AssessmentKind; title: string; provider: string | null; assessedOn: string
  status: "PENDING" | "COMPLETED"; result: AssessmentResult | null; score: number | null; maxScore: number | null; notes: string | null
}

// Client feedback on a candidate
export type FeedbackVerdict = "PROCEED" | "HOLD" | "REJECT"
export const FEEDBACK_VERDICT_LABEL: Record<FeedbackVerdict, string> = { PROCEED: "Wants to proceed", HOLD: "On hold", REJECT: "Does not want" }
export interface ClientFeedback {
  id: string; placementId: string; candidateId: string; requisitionId: string; roleTitle: string | null; clientId: string; clientName: string | null
  interviewId: string | null; verdict: FeedbackVerdict; rating: number | null; comment: string | null; givenByName: string
  source: "RECRUITER" | "CLIENT_PORTAL"; recordedByName: string | null; createdAt: string
}
export interface ClientFeedbackInput { placementId: string; interviewId: string | null; verdict: FeedbackVerdict; rating: number | null; comment: string | null; givenByName: string }

// Candidate timeline
export type TimelineKind = "CANDIDATE" | "APPLICATION" | "PLACEMENT" | "INTERVIEW" | "ASSESSMENT" | "MESSAGE" | "FEEDBACK"
export interface TimelineEvent { at: string; kind: TimelineKind; title: string; detail: string | null; roleTitle: string | null }
export interface CandidateTimeline { events: TimelineEvent[]; total: number }
export const TIMELINE_KIND_LABEL: Record<TimelineKind, string> = {
  CANDIDATE: "Candidate", APPLICATION: "Applications", PLACEMENT: "Put forward", INTERVIEW: "Interviews", ASSESSMENT: "Assessments", MESSAGE: "Messages", FEEDBACK: "Client feedback",
}
