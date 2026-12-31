// Made by scripts/api-types.mjs from the server's own code. Do not change it by hand.

/** What each address answers, without the {success, data} wrapper. */
export interface Replies {
  "GET /api/v1/marketing/analytics/campaigns/{id}": AnalyticsDtosCampaignMetrics | null
  "GET /api/v1/marketing/analytics/campaigns/{id}/links": AnalyticsDtosLinkStat[] | null
  "GET /api/v1/marketing/analytics/campaigns/{id}/recipients": { content: AnalyticsDtosRecipientRow[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "GET /api/v1/marketing/analytics/campaigns/{id}/recipients/export": Blob
  "GET /api/v1/marketing/analytics/campaigns/{id}/reconciliation": AnalyticsDtosReconciliation | null
  "POST /api/v1/marketing/analytics/campaigns/{id}/reconciliation/repair": AnalyticsDtosReconciliation | null
  "GET /api/v1/marketing/analytics/campaigns/{id}/timeline": AnalyticsDtosTimelinePoint[] | null
  "GET /api/v1/marketing/analytics/compare": AnalyticsDtosCampaignMetrics[] | null
  "GET /api/v1/marketing/analytics/dashboard": DashboardDtosDashboard | null
  "GET /api/v1/marketing/analytics/definitions": AnalyticsDtosMetricDefinition[] | null
  "GET /api/v1/marketing/analytics/overview": AnalyticsDtosOverview | null
  "GET /api/v1/marketing/attribution/campaigns/{id}/conversions": { content: AttributionDtosConversionRow[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "PUT /api/v1/marketing/attribution/campaigns/{id}/cost": unknown
  "POST /api/v1/marketing/attribution/conversions": AttributionDtosRecordResult | null
  "POST /api/v1/marketing/attribution/conversions/refund": AttributionDtosRecordResult | null
  "GET /api/v1/marketing/attribution/overview": AttributionDtosOverview | null
  "GET /api/v1/marketing/attribution/settings": AttributionDtosAttributionSettings | null
  "PUT /api/v1/marketing/attribution/settings": AttributionDtosAttributionSettings | null
  "GET /api/v1/marketing/blocks": StudioDtosBlockResponse[] | null
  "POST /api/v1/marketing/blocks": StudioDtosBlockResponse | null
  "DELETE /api/v1/marketing/blocks/{id}": unknown
  "PUT /api/v1/marketing/blocks/{id}": StudioDtosBlockResponse | null
  "GET /api/v1/marketing/campaigns": { content: CampaignResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/marketing/campaigns": CampaignResponse | null
  "GET /api/v1/marketing/campaigns/{id}": CampaignResponse | null
  "PUT /api/v1/marketing/campaigns/{id}": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/approve": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/cancel": CampaignResponse | null
  "GET /api/v1/marketing/campaigns/{id}/delivery-events": DeliveryEventResponse[] | null
  "POST /api/v1/marketing/campaigns/{id}/launch": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/pause": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/request-changes": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/submit": CampaignResponse | null
  "POST /api/v1/marketing/campaigns/{id}/test-send": StudioDtosTestSendResult | null
  "PUT /api/v1/marketing/campaigns/{id}/topic": CampaignResponse | null
  "GET /api/v1/marketing/campaigns/{id}/versions": StudioDtosCampaignVersionResponse[] | null
  "GET /api/v1/marketing/campaigns/{id}/versions/{version}": StudioDtosCampaignVersionResponse | null
  "POST /api/v1/marketing/campaigns/{id}/withdraw": CampaignResponse | null
  "GET /api/v1/marketing/contacts": { content: ContactPreferenceResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "GET /api/v1/marketing/contacts/export": Blob
  "POST /api/v1/marketing/contacts/import": ImportContactsResult | null
  "POST /api/v1/marketing/contacts/opt-in": ContactPreferenceResponse | null
  "POST /api/v1/marketing/contacts/sync-crm": number | null
  "GET /api/v1/marketing/contacts/{id}/consent-history": ConsentEvidenceResponse[] | null
  "POST /api/v1/marketing/content/lint": StudioDtosLintIssue[] | null
  "POST /api/v1/marketing/content/preview": StudioDtosContentPreviewResponse | null
  "GET /api/v1/marketing/deliverability": DeliverabilityDtosState | null
  "POST /api/v1/marketing/deliverability/check": DeliverabilityDtosResult | null
  "PUT /api/v1/marketing/deliverability/settings": DeliverabilityDtosState | null
  "GET /api/v1/marketing/forms": FormDtosFormResponse[] | null
  "POST /api/v1/marketing/forms": FormDtosFormResponse | null
  "GET /api/v1/marketing/forms/submissions/export": Blob
  "PUT /api/v1/marketing/forms/{id}": FormDtosFormResponse | null
  "POST /api/v1/marketing/forms/{id}/disable": FormDtosFormResponse | null
  "POST /api/v1/marketing/forms/{id}/enable": FormDtosFormResponse | null
  "GET /api/v1/marketing/journeys": JourneyDtosJourneyResponse[] | null
  "POST /api/v1/marketing/journeys": JourneyDtosJourneyResponse | null
  "GET /api/v1/marketing/journeys/{id}": JourneyDtosJourneyResponse | null
  "PUT /api/v1/marketing/journeys/{id}": JourneyDtosJourneyResponse | null
  "POST /api/v1/marketing/journeys/{id}/activate": JourneyDtosJourneyResponse | null
  "POST /api/v1/marketing/journeys/{id}/archive": JourneyDtosJourneyResponse | null
  "POST /api/v1/marketing/journeys/{id}/clone": JourneyDtosJourneyResponse | null
  "GET /api/v1/marketing/journeys/{id}/enrollments": { content: JourneyDtosEnrollmentRow[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/marketing/journeys/{id}/enrollments/{enrollmentId}/cancel": unknown
  "GET /api/v1/marketing/journeys/{id}/enrollments/{enrollmentId}/log": JourneyDtosLogEntry[] | null
  "POST /api/v1/marketing/journeys/{id}/pause": JourneyDtosJourneyResponse | null
  "GET /api/v1/marketing/journeys/{id}/preview-activation": JourneyDtosActivationPreview | null
  "POST /api/v1/marketing/journeys/{id}/resume": JourneyDtosJourneyResponse | null
  "POST /api/v1/marketing/journeys/{id}/resume-steps": Record<string, number> | null
  "PUT /api/v1/marketing/journeys/{id}/settings": JourneyDtosJourneyResponse | null
  "GET /api/v1/marketing/journeys/{id}/stats": JourneyDtosJourneyStats | null
  "GET /api/v1/marketing/notifications/approvers": string[] | null
  "PUT /api/v1/marketing/notifications/approvers": string[] | null
  "POST /api/v1/marketing/public/confirm/{token}": FormDtosConfirmResult | null
  "GET /api/v1/marketing/public/forms/{slug}": FormDtosPublicForm | null
  "POST /api/v1/marketing/public/forms/{slug}/submit": unknown
  "GET /api/v1/marketing/public/preferences/{token}": FormDtosPrefView | null
  "PUT /api/v1/marketing/public/preferences/{token}": FormDtosPrefView | null
  "GET /api/v1/marketing/segments": SegmentResponse[] | null
  "POST /api/v1/marketing/segments": SegmentResponse | null
  "POST /api/v1/marketing/segments/preview": AudiencePreviewResponse | null
  "DELETE /api/v1/marketing/segments/{id}": unknown
  "GET /api/v1/marketing/segments/{id}": SegmentResponse | null
  "PUT /api/v1/marketing/segments/{id}": SegmentResponse | null
  "GET /api/v1/marketing/segments/{id}/members": { content: SegmentMemberResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/marketing/segments/{id}/members": AddMembersResult | null
  "DELETE /api/v1/marketing/segments/{id}/members/{preferenceId}": unknown
  "POST /api/v1/marketing/segments/{id}/preview": AudiencePreviewResponse | null
  "POST /api/v1/marketing/segments/{id}/refresh": SegmentResponse | null
  "GET /api/v1/marketing/settings": StudioDtosMarketingSettings | null
  "PUT /api/v1/marketing/settings": StudioDtosMarketingSettings | null
  "GET /api/v1/marketing/summary": MarketingSummaryResponse | null
  "GET /api/v1/marketing/suppressions": { content: SuppressionResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/marketing/suppressions": SuppressionResponse | null
  "POST /api/v1/marketing/suppressions/{id}/lift": SuppressionResponse | null
  "GET /api/v1/marketing/templates": TemplateResponse[] | null
  "POST /api/v1/marketing/templates": TemplateResponse | null
  "PUT /api/v1/marketing/templates/{id}": TemplateResponse | null
  "GET /api/v1/marketing/topics": FormDtosTopicResponse[] | null
  "POST /api/v1/marketing/topics": FormDtosTopicResponse | null
  "DELETE /api/v1/marketing/topics/{id}": unknown
  "PUT /api/v1/marketing/topics/{id}": FormDtosTopicResponse | null
  "GET /api/v1/marketing/track/click/{campaignContactId}": unknown
  "GET /api/v1/marketing/track/open/{campaignContactId}": Blob
  "GET /api/v1/marketing/unsubscribe/{token}": unknown
  "POST /api/v1/marketing/unsubscribe/{token}": unknown
  "POST /api/v1/marketing/webhooks/sendgrid": unknown
  "POST /api/v1/marketing/webhooks/ses": unknown
  "POST /api/v1/marketing/webhooks/{provider}": Record<string, unknown>
}

export interface AddMembersResult {
  added: number
  alreadyMembers: number
  notFound: number
}

export interface AnalyticsDtosCampaignMetrics {
  id: string | null
  name: string | null
  status: string | null
  contentVersion: number
  createdAt: string | null
  sentAt: string | null
  targeted: number
  sent: number
  delivered: number
  bounced: number
  complained: number
  opened: number
  clicked: number
  unsubscribed: number
  failed: number
  suppressed: number
  pending: number
  openRate: number | null
  clickRate: number | null
  clickToOpenRate: number | null
  bounceRate: number | null
  complaintRate: number | null
  unsubscribeRate: number | null
  deliveryRate: number | null
  deliveryConfirmed: boolean
}

export interface AnalyticsDtosLinkStat {
  url: string | null
  uniqueClickers: number
  totalClicks: number
  lastClickedAt: string | null
}

export interface AnalyticsDtosMetricDefinition {
  key: string | null
  label: string | null
  definition: string | null
  caveat: string | null
}

export interface AnalyticsDtosOverview {
  days: number
  campaigns: number
  totals: AnalyticsDtosCampaignMetrics | null
  items: AnalyticsDtosCampaignMetrics[] | null
}

export interface AnalyticsDtosRecipientRow {
  id: string | null
  email: string | null
  name: string | null
  status: string | null
  deliveryStatus: string | null
  sentAt: string | null
  deliveredAt: string | null
  bouncedAt: string | null
  complainedAt: string | null
  openedAt: string | null
  clickedAt: string | null
  error: string | null
}

export interface AnalyticsDtosReconDiff {
  metric: string | null
  stored: number
  actual: number
}

export interface AnalyticsDtosReconciliation {
  campaignStatus: string | null
  inSync: boolean
  repairable: boolean
  diffs: AnalyticsDtosReconDiff[] | null
  notes: string[] | null
}

export interface AnalyticsDtosTimelinePoint {
  date: string | null
  opened: number
  clicked: number
}

export interface AttributionDtosAttributionSettings {
  windowDays: number
}

export interface AttributionDtosCampaignRevenue {
  id: string | null
  name: string | null
  kind: string | null
  sent: number
  clicked: number
  orders: number
  revenueCents: number
  revenuePerSentCents: number | null
  costCents: number | null
  roi: number | null
}

export interface AttributionDtosConversionRow {
  id: string | null
  kind: string | null
  emailMasked: string | null
  amountCents: number
  currency: string | null
  paidAt: string | null
  description: string | null
  source: string | null
  clickAt: string | null
}

export interface AttributionDtosDayRevenue {
  date: string | null
  revenueCents: number
  attributedCents: number
}

export interface AttributionDtosOverview {
  days: number
  currency: string | null
  windowDays: number
  totals: AttributionDtosTotals | null
  otherCurrencyCount: number
  campaigns: AttributionDtosCampaignRevenue[] | null
  series: AttributionDtosDayRevenue[] | null
}

export interface AttributionDtosRecordResult {
  recorded: boolean
  attributed: boolean
  campaignId: string | null
  campaignName: string | null
}

export interface AttributionDtosTotals {
  revenueCents: number
  orders: number
  attributedRevenueCents: number
  attributedOrders: number
}

export interface AudiencePreviewResponse {
  matched: number
  notOptedIn: number
  suppressed: number
  eligible: number
  sample: AudiencePreviewResponseSampleContact[] | null
}

export interface AudiencePreviewResponseSampleContact {
  name: string | null
  email: string | null
}

export interface CampaignResponse {
  id: string | null
  name: string | null
  channel: string | null
  templateId: string | null
  templateName: string | null
  subject: string | null
  audienceType: string | null
  segmentId: string | null
  segmentName: string | null
  status: string | null
  scheduledAt: string | null
  sentAt: string | null
  recipientCount: number
  sentCount: number
  bouncedCount: number
  unsubscribedCount: number
  openCount: number
  clickCount: number
  suppressedCount: number
  deliveredCount: number
  complainedCount: number
  failedCount: number
  fromName: string | null
  replyTo: string | null
  pauseReason: string | null
  createdAt: string | null
  reviewStatus: string | null
  contentVersion: number
  approvedVersion: number | null
  sentVersion: number | null
  submittedByName: string | null
  submittedAt: string | null
  submittedByMe: boolean
  reviewedByName: string | null
  reviewNote: string | null
  topicId: string | null
  topicName: string | null
}

export interface ConsentEvidenceResponse {
  id: string | null
  eventType: string | null
  channel: string | null
  purpose: string | null
  source: string | null
  evidenceText: string | null
  recordedBy: string | null
  createdAt: string | null
}

export interface ContactPreferenceResponse {
  id: string | null
  email: string | null
  name: string | null
  entityType: string | null
  entityId: string | null
  emailOptedIn: boolean
  emailOptedInAt: string | null
  emailOptedOutAt: string | null
  optInSource: string | null
  createdAt: string | null
  suppressed: boolean
}

export interface DashboardDtosDashboard {
  days: number
  current: DashboardDtosPeriod | null
  previous: DashboardDtosPeriod | null
  series: DashboardDtosDayPoint[] | null
  sources: DashboardDtosSourceCount[] | null
}

export interface DashboardDtosDayPoint {
  date: string | null
  sent: number
  opened: number
  clicked: number
}

export interface DashboardDtosPeriod {
  campaigns: number
  sent: number
  opened: number
  clicked: number
  unsubscribed: number
  openRate: number | null
  clickRate: number | null
  unsubscribeRate: number | null
}

export interface DashboardDtosSourceCount {
  source: string | null
  count: number
}

export interface DeliverabilityDtosCheck {
  id: string | null
  status: string | null
  title: string | null
  detail: string | null
  fix: string | null
}

export interface DeliverabilityDtosResult {
  domain: string | null
  checkedAt: string | null
  selectors: string[] | null
  checks: DeliverabilityDtosCheck[] | null
  pass: number
  warn: number
  fail: number
}

export interface DeliverabilityDtosState {
  domain: string | null
  selectors: string[] | null
  result: DeliverabilityDtosResult | null
}

export interface DeliveryEventResponse {
  id: string | null
  provider: string | null
  eventType: string | null
  email: string | null
  occurredAt: string | null
  outcome: string | null
  detail: string | null
  createdAt: string | null
}

export interface FormDtosConfirmResult {
  businessName: string | null
  alreadyConfirmed: boolean
  preferencesToken: string | null
}

export interface FormDtosFormResponse {
  id: string | null
  slug: string | null
  name: string | null
  title: string | null
  description: string | null
  buttonLabel: string | null
  consentText: string | null
  successMessage: string | null
  collectName: boolean
  topicIds: string[] | null
  status: string | null
  requests: number
  confirmed: number
  createdAt: string | null
}

export interface FormDtosPrefTopic {
  id: string | null
  name: string | null
  description: string | null
  subscribed: boolean
}

export interface FormDtosPrefView {
  businessName: string | null
  email: string | null
  name: string | null
  optedIn: boolean
  topics: FormDtosPrefTopic[] | null
}

export interface FormDtosPublicForm {
  slug: string | null
  businessName: string | null
  title: string | null
  description: string | null
  buttonLabel: string | null
  consentText: string | null
  collectName: boolean
  topics: FormDtosPublicTopic[] | null
}

export interface FormDtosPublicTopic {
  id: string | null
  name: string | null
  description: string | null
}

export interface FormDtosTopicResponse {
  id: string | null
  name: string | null
  description: string | null
  visible: boolean
  optedOut: number
  usedByActiveCampaigns: number
}

export interface ImportContactsResult {
  importId: string | null
  rows: number
  imported: number
  leftOut: ImportContactsResultLeftOut[] | null
}

export interface ImportContactsResultLeftOut {
  email: string | null
  reason: string | null
}

export interface JourneyDtosActivationPreview {
  enrollNow: number
  note: string | null
  issues: StudioDtosLintIssue[] | null
}

export interface JourneyDtosEnrollmentRow {
  id: string | null
  preferenceId: string | null
  email: string | null
  name: string | null
  status: string | null
  currentStep: number
  nextRunAt: string | null
  enrolledAt: string | null
  completedAt: string | null
  exitReason: string | null
  lastError: string | null
}

export interface JourneyDtosJourneyResponse {
  id: string | null
  name: string | null
  description: string | null
  triggerType: string | null
  segmentId: string | null
  segmentName: string | null
  status: string | null
  steps: JourneyDtosStepDto[] | null
  reentryDays: number | null
  minGapHours: number
  windowStartHour: number
  windowEndHour: number
  skipWeekends: boolean
  activatedAt: string | null
  activeCount: number
  completedCount: number
  exitedCount: number
  createdAt: string | null
  updatedAt: string | null
  topicId: string | null
  topicName: string | null
}

export interface JourneyDtosJourneyStats {
  enrollments: Record<string, number> | null
  steps: JourneyDtosStepStat[] | null
}

export interface JourneyDtosLogEntry {
  stepIndex: number
  stepType: string | null
  outcome: string | null
  detail: string | null
  at: string | null
}

export interface JourneyDtosStepDto {
  type: string | null
  name: string | null
  subject: string | null
  htmlBody: string | null
  fromName: string | null
  replyTo: string | null
  amount: number | null
  unit: string | null
  condition: string | null
  campaignId: string | null
  yesTo: number | null
  noTo: number | null
}

export interface JourneyDtosStepStat {
  index: number
  type: string | null
  summary: string | null
  campaignId: string | null
  campaignStatus: string | null
  pauseReason: string | null
  waiting: number
  metrics: AnalyticsDtosCampaignMetrics | null
}

export interface MarketingSummaryResponse {
  totalContacts: number
  optedInCount: number
  optedOutCount: number
  draftCampaigns: number
  sentCampaigns: number
  scheduledCampaigns: number
  queuePending: number
  activeSuppressions: number
  consentExceptions: number
}

export interface SegmentDefinition {
  match: string | null
  conditions: SegmentDefinitionCondition[] | null
}

export interface SegmentDefinitionCondition {
  field: string | null
  op: string | null
  values: string[] | null
}

export interface SegmentMemberResponse {
  preferenceId: string | null
  email: string | null
  name: string | null
  optedIn: boolean
  suppressed: boolean
  addedAt: string | null
}

export interface SegmentResponse {
  id: string | null
  name: string | null
  description: string | null
  type: string | null
  definition: SegmentDefinition | null
  lastCount: number | null
  lastCountedAt: string | null
  usedByActiveCampaigns: number
  createdAt: string | null
  updatedAt: string | null
}

export interface StudioDtosBlockResponse {
  id: string | null
  name: string | null
  category: string | null
  html: string | null
  updatedAt: string | null
}

export interface StudioDtosCampaignVersionResponse {
  version: number
  subject: string | null
  htmlBody: string | null
  fromName: string | null
  replyTo: string | null
  audienceType: string | null
  segmentId: string | null
  segmentName: string | null
  changeNote: string | null
  createdByName: string | null
  createdAt: string | null
}

export interface StudioDtosContentPreviewResponse {
  subject: string | null
  html: string | null
}

export interface StudioDtosLintIssue {
  level: string | null
  code: string | null
  message: string | null
}

export interface StudioDtosMarketingSettings {
  requireApproval: boolean
  allowSelfApproval: boolean
}

export interface StudioDtosRefused {
  email: string | null
  reason: string | null
}

export interface StudioDtosTestSendResult {
  sent: string[] | null
  refused: StudioDtosRefused[] | null
}

export interface SuppressionResponse {
  id: string | null
  email: string | null
  channel: string | null
  reason: string | null
  source: string | null
  note: string | null
  active: boolean
  createdAt: string | null
  liftedAt: string | null
  liftReason: string | null
}

export interface TemplateResponse {
  id: string | null
  name: string | null
  subject: string | null
  htmlBody: string | null
  previewText: string | null
  category: string | null
  createdAt: string | null
}
