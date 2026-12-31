// Made by scripts/api-types.mjs from the server's own code. Do not change it by hand.

/** What each address answers, without the {success, data} wrapper. */
export interface Replies {
  "GET /api/v1/fuel/account-statements/{accountId}": AccountStatementDtosStatement | null
  "GET /api/v1/fuel/adjustment-requests": FuelWholesaleDtosAdjustmentRequestView[] | null
  "POST /api/v1/fuel/adjustment-requests/{id}/approve": FuelWholesaleDtosAdjustmentRequestView | null
  "POST /api/v1/fuel/adjustment-requests/{id}/reject": FuelWholesaleDtosAdjustmentRequestView | null
  "POST /api/v1/fuel/adjustment-requests/{id}/withdraw": FuelWholesaleDtosAdjustmentRequestView | null
  "GET /api/v1/fuel/alert-recipients": AlertRecipientDtosTopic[] | null
  "PUT /api/v1/fuel/alert-recipients/{topic}": AlertRecipientDtosTopic | null
  "GET /api/v1/fuel/automation/ap-handoff": AutomationDtosApHandOff | null
  "PUT /api/v1/fuel/automation/ap-handoff": AutomationDtosApHandOff | null
  "GET /api/v1/fuel/automation/log": AutomationDtosLogView[] | null
  "GET /api/v1/fuel/automation/rules": AutomationDtosRuleView[] | null
  "POST /api/v1/fuel/automation/rules": AutomationDtosRuleView | null
  "DELETE /api/v1/fuel/automation/rules/{id}": unknown
  "PUT /api/v1/fuel/automation/rules/{id}": AutomationDtosRuleView | null
  "POST /api/v1/fuel/automation/run": AutomationDtosRunResult | null
  "GET /api/v1/fuel/automation/settings": AutomationDtosAutomationSettings | null
  "PUT /api/v1/fuel/automation/settings": AutomationDtosAutomationSettings | null
  "GET /api/v1/fuel/availability": AvailabilityResponse | null
  "GET /api/v1/fuel/changeover-rules": EligibilityDtosChangeoverRuleView[] | null
  "POST /api/v1/fuel/changeover-rules": EligibilityDtosChangeoverRuleView | null
  "DELETE /api/v1/fuel/changeover-rules/{id}": unknown
  "GET /api/v1/fuel/compliance": ComplianceResponse[] | null
  "POST /api/v1/fuel/compliance": ComplianceResponse | null
  "GET /api/v1/fuel/compliance/coverage": ComplianceLinkageDtosCoverage | null
  "GET /api/v1/fuel/compliance/evidence/{evidenceId}/file": Blob
  "POST /api/v1/fuel/compliance/evidence/{evidenceId}/supersede": ComplianceLinkageDtosEvidenceView | null
  "POST /api/v1/fuel/compliance/evidence/{evidenceId}/verify": ComplianceLinkageDtosEvidenceView | null
  "DELETE /api/v1/fuel/compliance/{id}": unknown
  "PUT /api/v1/fuel/compliance/{id}": ComplianceResponse | null
  "GET /api/v1/fuel/compliance/{id}/evidence": ComplianceLinkageDtosEvidenceView[] | null
  "POST /api/v1/fuel/compliance/{id}/evidence": ComplianceLinkageDtosEvidenceView | null
  "POST /api/v1/fuel/compliance/{id}/evidence/file": ComplianceLinkageDtosEvidenceView | null
  "POST /api/v1/fuel/compliance/{id}/renew": ComplianceResponse | null
  "GET /api/v1/fuel/contracts": ContractDtosContractView[] | null
  "POST /api/v1/fuel/contracts": ContractDtosContractView | null
  "GET /api/v1/fuel/contracts/{id}": ContractDtosContractView | null
  "PUT /api/v1/fuel/contracts/{id}": ContractDtosContractView | null
  "POST /api/v1/fuel/contracts/{id}/cancel": ContractDtosContractView | null
  "DELETE /api/v1/fuel/contracts/{id}/prices/{priceId}": ContractDtosContractView | null
  "PUT /api/v1/fuel/contracts/{id}/prices/{priceId}": ContractDtosContractView | null
  "GET /api/v1/fuel/cost-actuals": RouteCostDtosRouteCostReport | null
  "GET /api/v1/fuel/cost-actuals/by-customer": RouteCostAllocationDtosAllocationReport | null
  "POST /api/v1/fuel/cost-actuals/entries/{entryId}/void": RouteCostDtosCostEntryView | null
  "GET /api/v1/fuel/cost-actuals/routes/{routeId}/entries": RouteCostDtosCostEntryView[] | null
  "POST /api/v1/fuel/cost-actuals/routes/{routeId}/entries": RouteCostDtosCostEntryView | null
  "GET /api/v1/fuel/customer-accounts": CustomerAccountResponse[] | null
  "POST /api/v1/fuel/customer-accounts": CustomerAccountResponse | null
  "GET /api/v1/fuel/customer-accounts/{accountId}/portal-access": PortalDtosGrantResponse[] | null
  "POST /api/v1/fuel/customer-accounts/{accountId}/portal-access": PortalDtosGrantResponse | null
  "POST /api/v1/fuel/customer-accounts/{accountId}/portal-access/{grantId}/revoke": PortalDtosGrantResponse | null
  "GET /api/v1/fuel/customer-accounts/{id}": CustomerAccountResponse | null
  "PUT /api/v1/fuel/customer-accounts/{id}": CustomerAccountResponse | null
  "POST /api/v1/fuel/customer-accounts/{id}/credit-hold": CustomerAccountResponse | null
  "POST /api/v1/fuel/customer-accounts/{id}/sites": CustomerSiteResponse | null
  "DELETE /api/v1/fuel/customer-sites/{siteId}": unknown
  "PUT /api/v1/fuel/customer-sites/{siteId}": CustomerSiteResponse | null
  "GET /api/v1/fuel/customer-sites/{siteId}/access-rule": EligibilityDtosSiteRuleView | null
  "PUT /api/v1/fuel/customer-sites/{siteId}/access-rule": EligibilityDtosSiteRuleView | null
  "GET /api/v1/fuel/customer-sites/{siteId}/driver-approvals": EligibilityDtosDriverApprovalView[] | null
  "DELETE /api/v1/fuel/customer-sites/{siteId}/driver-approvals/{employeeId}": unknown
  "PUT /api/v1/fuel/customer-sites/{siteId}/driver-approvals/{employeeId}": EligibilityDtosDriverApprovalView | null
  "GET /api/v1/fuel/customer-sites/{siteId}/pod-exception": string | null
  "PUT /api/v1/fuel/customer-sites/{siteId}/pod-exception": string | null
  "GET /api/v1/fuel/dashboard-summary": FuelDashboardSummary | null
  "GET /api/v1/fuel/deliveries": { content: DeliveryResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/fuel/deliveries": DeliveryResponse | null
  "POST /api/v1/fuel/deliveries/{id}/allocate": DeliveryResponse | null
  "GET /api/v1/fuel/deliveries/{id}/arrival-check": ArrivalCheckDtosArrivalCheckView | null
  "POST /api/v1/fuel/deliveries/{id}/arrival-check/release": ArrivalCheckDtosArrivalCheckView | null
  "POST /api/v1/fuel/deliveries/{id}/cancel": DeliveryResponse | null
  "POST /api/v1/fuel/deliveries/{id}/complete": DeliveryResponse | null
  "POST /api/v1/fuel/deliveries/{id}/dispatch": DeliveryResponse | null
  "POST /api/v1/fuel/deliveries/{id}/eligibility": EligibilityDtosEligibilityResult | null
  "GET /api/v1/fuel/deliveries/{id}/evidence": FuelDistributionDtosEvidenceView[] | null
  "POST /api/v1/fuel/deliveries/{id}/evidence": FuelDistributionDtosEvidenceView | null
  "POST /api/v1/fuel/deliveries/{id}/evidence/file": FuelDistributionDtosEvidenceView | null
  "GET /api/v1/fuel/deliveries/{id}/exceptions": DeliveryExceptionDtosExceptionView[] | null
  "GET /api/v1/fuel/deliveries/{id}/execution": DeliveryExecutionDtosExecution | null
  "POST /api/v1/fuel/deliveries/{id}/failed-attempt": DeliveryExceptionDtosExceptionView | null
  "POST /api/v1/fuel/deliveries/{id}/loading": DeliveryResponse | null
  "POST /api/v1/fuel/deliveries/{id}/pod-exception/approve": PodDtosPodExceptionView | null
  "GET /api/v1/fuel/deliveries/{id}/pod-exceptions": PodDtosPodExceptionView[] | null
  "GET /api/v1/fuel/deliveries/{id}/receipt": Blob
  "GET /api/v1/fuel/deliveries/{id}/returns": LoadReturnDtosReturnView[] | null
  "POST /api/v1/fuel/deliveries/{id}/returns": LoadReturnDtosReturnView | null
  "POST /api/v1/fuel/deliveries/{id}/reverse": DeliveryResponse | null
  "PUT /api/v1/fuel/deliveries/{id}/window": unknown
  "GET /api/v1/fuel/depots": DepotResponse[] | null
  "POST /api/v1/fuel/depots": DepotResponse | null
  "PUT /api/v1/fuel/depots/{id}": DepotResponse | null
  "POST /api/v1/fuel/depots/{id}/deactivate": unknown
  "PUT /api/v1/fuel/depots/{id}/legal-entity": unknown
  "GET /api/v1/fuel/depots/{id}/supply-shares": ForecourtSupplyDtosShare[] | null
  "PUT /api/v1/fuel/depots/{id}/supply-shares": ForecourtSupplyDtosShare[] | null
  "GET /api/v1/fuel/dip-tolerance": DipToleranceDtosSetting | null
  "PUT /api/v1/fuel/dip-tolerance": DipToleranceDtosSetting | null
  "GET /api/v1/fuel/dispatches": { content: DispatchResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "GET /api/v1/fuel/dispatches/summary": ListSummaryDtosDispatchSummary | null
  "GET /api/v1/fuel/dispatches/usage-report": Blob
  "GET /api/v1/fuel/dispatches/{id}/approval-status": ApprovalRequestResponse | null
  "POST /api/v1/fuel/dispatches/{id}/reverse": DispatchResponse | null
  "GET /api/v1/fuel/division-sales": DivisionSalesDtosReport | null
  "GET /api/v1/fuel/driver/evidence/{id}/file": Blob
  "GET /api/v1/fuel/driver/loads": DeliveryResponse[] | null
  "GET /api/v1/fuel/driver/loads/{id}/arrival-check": ArrivalCheckDtosArrivalCheckView | null
  "POST /api/v1/fuel/driver/loads/{id}/arrival-check": ArrivalCheckDtosArrivalCheckView | null
  "POST /api/v1/fuel/driver/loads/{id}/complete": DeliveryResponse | null
  "POST /api/v1/fuel/driver/loads/{id}/dispatch": DeliveryResponse | null
  "GET /api/v1/fuel/driver/loads/{id}/evidence": FuelDistributionDtosEvidenceView[] | null
  "POST /api/v1/fuel/driver/loads/{id}/evidence": FuelDistributionDtosEvidenceView | null
  "POST /api/v1/fuel/driver/loads/{id}/evidence/file": FuelDistributionDtosEvidenceView | null
  "POST /api/v1/fuel/driver/loads/{id}/failed-attempt": DeliveryExceptionDtosExceptionView | null
  "GET /api/v1/fuel/drivers": DriverResponse[] | null
  "GET /api/v1/fuel/eligibility/overrides": EligibilityDtosOverrideView[] | null
  "GET /api/v1/fuel/eligibility/settings": EligibilityDtosEligibilitySettings | null
  "PUT /api/v1/fuel/eligibility/settings": EligibilityDtosEligibilitySettings | null
  "GET /api/v1/fuel/enquiries": EnquiryDtosEnquiryResponse[] | null
  "POST /api/v1/fuel/enquiries": EnquiryDtosEnquiryResponse | null
  "PUT /api/v1/fuel/enquiries/{id}": EnquiryDtosEnquiryResponse | null
  "POST /api/v1/fuel/enquiries/{id}/cancel": EnquiryDtosEnquiryResponse | null
  "POST /api/v1/fuel/enquiries/{id}/lost": EnquiryDtosEnquiryResponse | null
  "POST /api/v1/fuel/enquiries/{id}/quote": EnquiryDtosEnquiryResponse | null
  "GET /api/v1/fuel/evidence/{id}/file": Blob
  "POST /api/v1/fuel/evidence/{id}/supersede": FuelDistributionDtosEvidenceView[] | null
  "POST /api/v1/fuel/evidence/{id}/verify": FuelDistributionDtosEvidenceView | null
  "POST /api/v1/fuel/forecourt/adjustments/{id}/approve": ForecourtDtosAdjustmentView | null
  "POST /api/v1/fuel/forecourt/adjustments/{id}/reject": ForecourtDtosAdjustmentView | null
  "POST /api/v1/fuel/forecourt/adjustments/{id}/withdraw": ForecourtDtosAdjustmentView | null
  "GET /api/v1/fuel/forecourt/imports": PosImportDtosImportView[] | null
  "GET /api/v1/fuel/forecourt/imports/aliases": PosImportDtosAliasView[] | null
  "POST /api/v1/fuel/forecourt/imports/aliases": PosImportDtosAliasView | null
  "DELETE /api/v1/fuel/forecourt/imports/aliases/{id}": unknown
  "GET /api/v1/fuel/forecourt/imports/keys": PosImportDtosKeyView[] | null
  "POST /api/v1/fuel/forecourt/imports/keys": PosImportDtosCreatedKey | null
  "POST /api/v1/fuel/forecourt/imports/keys/{id}/revoke": PosImportDtosKeyView | null
  "GET /api/v1/fuel/forecourt/imports/{id}": PosImportDtosImportView | null
  "POST /api/v1/fuel/forecourt/imports/{id}/accept": PosImportDtosImportView | null
  "POST /api/v1/fuel/forecourt/imports/{id}/reject": PosImportDtosImportView | null
  "GET /api/v1/fuel/forecourt/imports/{id}/transactions": PosImportDtosShiftTransactions | null
  "GET /api/v1/fuel/forecourt/pumps": ForecourtDtosPumpResponse[] | null
  "POST /api/v1/fuel/forecourt/pumps": ForecourtDtosPumpResponse | null
  "DELETE /api/v1/fuel/forecourt/pumps/{id}": unknown
  "PUT /api/v1/fuel/forecourt/pumps/{id}": ForecourtDtosPumpResponse | null
  "GET /api/v1/fuel/forecourt/shifts": ForecourtDtosShiftResponse[] | null
  "POST /api/v1/fuel/forecourt/shifts": ForecourtDtosShiftResponse | null
  "POST /api/v1/fuel/forecourt/shifts/by-request/{openRequestId}/close": ForecourtDtosShiftResponse | null
  "GET /api/v1/fuel/forecourt/shifts/{id}": ForecourtDtosShiftResponse | null
  "GET /api/v1/fuel/forecourt/shifts/{id}/adjustments": ForecourtDtosAdjustmentView[] | null
  "POST /api/v1/fuel/forecourt/shifts/{id}/adjustments": ForecourtDtosAdjustmentView | null
  "POST /api/v1/fuel/forecourt/shifts/{id}/close": ForecourtDtosShiftResponse | null
  "POST /api/v1/fuel/forecourt/shifts/{id}/reverse": ForecourtDtosShiftResponse | null
  "POST /api/v1/fuel/forecourt/shifts/{id}/review": ForecourtDtosShiftResponse | null
  "GET /api/v1/fuel/forecourt/summary": ForecourtDtosForecourtSummary | null
  "GET /api/v1/fuel/forecourt/supply-report": ForecourtSupplyDtosReport | null
  "GET /api/v1/fuel/forecourt/supply-report/dispatch-matching": ForecourtSupplyDtosMatchingReport | null
  "POST /api/v1/fuel/forecourt/supply-report/dispatch-matching": unknown
  "DELETE /api/v1/fuel/forecourt/supply-report/dispatch-matching/{matchId}": unknown
  "GET /api/v1/fuel/forecourt/supply-report/reconciliation": ForecourtSupplyDtosReconciliation | null
  "GET /api/v1/fuel/forecourt/tanks/{id}/reconciliation": FuelRetailDtosTankReconciliation | null
  "GET /api/v1/fuel/gauge-imports": GaugeImportDtosGaugeView[] | null
  "GET /api/v1/fuel/gauge-imports/aliases": GaugeImportDtosAliasView[] | null
  "POST /api/v1/fuel/gauge-imports/aliases": GaugeImportDtosAliasView | null
  "DELETE /api/v1/fuel/gauge-imports/aliases/{id}": unknown
  "GET /api/v1/fuel/gauge-imports/keys": PosImportDtosKeyView[] | null
  "POST /api/v1/fuel/gauge-imports/keys": PosImportDtosCreatedKey | null
  "POST /api/v1/fuel/gauge-imports/keys/{id}/revoke": PosImportDtosKeyView | null
  "POST /api/v1/fuel/gauge-imports/{id}/accept": GaugeImportDtosGaugeView | null
  "POST /api/v1/fuel/gauge-imports/{id}/reject": GaugeImportDtosGaugeView | null
  "GET /api/v1/fuel/group-report": GroupReportDtosReport | null
  "GET /api/v1/fuel/import-auto-accept": AutoAcceptDtosSetting | null
  "PUT /api/v1/fuel/import-auto-accept": AutoAcceptDtosSetting | null
  "GET /api/v1/fuel/import-auto-accept/log": ShiftControlDtosAutoAcceptLogView[] | null
  "POST /api/v1/fuel/import/pos-shifts": PosImportDtosIngestResult | null
  "POST /api/v1/fuel/import/pos-transactions": PosImportDtosTransactionIngestResult | null
  "POST /api/v1/fuel/import/tank-gauges": PosImportDtosIngestResult | null
  "GET /api/v1/fuel/invoicing/attempts": FuelInvoiceAttemptDtosAttemptView[] | null
  "POST /api/v1/fuel/invoicing/attempts/{id}/release": FuelInvoiceAttemptDtosAttemptView | null
  "POST /api/v1/fuel/invoicing/attempts/{id}/relink": FuelInvoiceAttemptDtosAttemptView | null
  "POST /api/v1/fuel/invoicing/invoice": InvoiceCreatedResponse | null
  "GET /api/v1/fuel/invoicing/queue": InvoiceQueueLine[] | null
  "GET /api/v1/fuel/invoicing/queue/page": ListPagereffueldtoInvoiceQueueLine | null
  "GET /api/v1/fuel/landed-cost": LandedCostDtosReport | null
  "GET /api/v1/fuel/ledger": { content: MovementResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "GET /api/v1/fuel/legal-entities": FuelProfileDtosLegalEntityResponse[] | null
  "POST /api/v1/fuel/legal-entities": FuelProfileDtosLegalEntityResponse | null
  "DELETE /api/v1/fuel/legal-entities/{id}": unknown
  "PUT /api/v1/fuel/legal-entities/{id}": FuelProfileDtosLegalEntityResponse | null
  "GET /api/v1/fuel/load-returns/outstanding": LoadReturnDtosOutstanding[] | null
  "GET /api/v1/fuel/margin-report": FuelMarginReportResponse | null
  "GET /api/v1/fuel/me/access": FuelAccessDtosAccessSummary | null
  "DELETE /api/v1/fuel/me/push-token": unknown
  "PUT /api/v1/fuel/me/push-token": unknown
  "GET /api/v1/fuel/offline/conflicts": FuelOfflineConflictServiceConflict[] | null
  "GET /api/v1/fuel/offline/conflicts/policy": PushDtosOfflinePolicy | null
  "PUT /api/v1/fuel/offline/conflicts/policy": PushDtosOfflinePolicy | null
  "POST /api/v1/fuel/offline/conflicts/{id}/resolve": boolean | null
  "GET /api/v1/fuel/operating-profile": FuelProfileDtosProfileView | null
  "POST /api/v1/fuel/operating-profile/activate": FuelProfileDtosProfileView | null
  "POST /api/v1/fuel/operating-profile/divisions/{division}/activate": FuelProfileDtosProfileView | null
  "POST /api/v1/fuel/operating-profile/divisions/{division}/deactivate": FuelProfileDtosProfileView | null
  "PUT /api/v1/fuel/operating-profile/wizard": FuelProfileDtosProfileView | null
  "GET /api/v1/fuel/orders": { content: OrderResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/fuel/orders": OrderResponse | null
  "GET /api/v1/fuel/orders/{id}": OrderResponse | null
  "PUT /api/v1/fuel/orders/{id}": OrderResponse | null
  "POST /api/v1/fuel/orders/{id}/cancel": OrderResponse | null
  "POST /api/v1/fuel/orders/{id}/confirm": OrderResponse | null
  "GET /api/v1/fuel/orders/{id}/credit-check": CreditCheckResponse | null
  "POST /api/v1/fuel/orders/{id}/deliveries": DeliveryResponse | null
  "GET /api/v1/fuel/orders/{id}/history": EnquiryDtosOrderHistory | null
  "GET /api/v1/fuel/planning": PlanningResponse | null
  "GET /api/v1/fuel/portal/accounts": PortalDtosAccountSummary[] | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/deliveries": PortalDtosDeliveryView[] | null
  "POST /api/v1/fuel/portal/accounts/{accountId}/order-requests": PortalDtosOrderView | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/orders": PortalDtosOrderView[] | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/sites": PortalDtosSiteSummary[] | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/truck-stop/availability": StayRequestDtosPortalAvailability | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/truck-stop/stay-requests": StayRequestDtosPortalStayRequestView[] | null
  "POST /api/v1/fuel/portal/accounts/{accountId}/truck-stop/stay-requests": StayRequestDtosPortalStayRequestView | null
  "POST /api/v1/fuel/portal/accounts/{accountId}/truck-stop/stay-requests/{requestId}/cancel": StayRequestDtosPortalStayRequestView | null
  "GET /api/v1/fuel/portal/accounts/{accountId}/truck-stop/stays": StayRequestDtosPortalStayView[] | null
  "POST /api/v1/fuel/portal/auth/login": PortalDtosAuthResponse | null
  "POST /api/v1/fuel/portal/auth/register": PortalDtosAuthResponse | null
  "GET /api/v1/fuel/prices": PriceResponse[] | null
  "POST /api/v1/fuel/prices": PriceResponse | null
  "GET /api/v1/fuel/prices/resolve": ResolvedPriceResponse | null
  "POST /api/v1/fuel/prices/{id}/end": unknown
  "GET /api/v1/fuel/purchase-orders": PurchaseOrderResponse[] | null
  "POST /api/v1/fuel/purchase-orders": PurchaseOrderResponse | null
  "GET /api/v1/fuel/purchase-orders/page": ListPagereffueldtoPurchaseOrderResponse | null
  "DELETE /api/v1/fuel/purchase-orders/{id}": unknown
  "PUT /api/v1/fuel/purchase-orders/{id}": PurchaseOrderResponse | null
  "POST /api/v1/fuel/purchase-orders/{id}/cancel": PurchaseOrderResponse | null
  "POST /api/v1/fuel/purchase-orders/{id}/close-short": PurchaseOrderResponse | null
  "GET /api/v1/fuel/purchase-orders/{id}/match": PurchaseOrderMatchResponse | null
  "POST /api/v1/fuel/purchase-orders/{id}/place": PurchaseOrderResponse | null
  "GET /api/v1/fuel/push/overdue-policy": PushDtosOverduePolicy | null
  "PUT /api/v1/fuel/push/overdue-policy": PushDtosOverduePolicy | null
  "GET /api/v1/fuel/push/preferences": Record<string, boolean> | null
  "PUT /api/v1/fuel/push/preferences": Record<string, boolean> | null
  "GET /api/v1/fuel/push/recent": Record<string, unknown>[] | null
  "GET /api/v1/fuel/receipts": { content: ReceiptResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "GET /api/v1/fuel/receipts/summary": ListSummaryDtosReceiptSummary | null
  "GET /api/v1/fuel/receipts/{id}/freight": FreightAdjustmentDtosReceiptFreightView | null
  "POST /api/v1/fuel/receipts/{id}/freight": FreightAdjustmentDtosReceiptFreightView | null
  "POST /api/v1/fuel/receipts/{id}/reverse": ReceiptResponse | null
  "GET /api/v1/fuel/report-basis": FuelSettingsDtosReportBasis | null
  "PUT /api/v1/fuel/report-basis": FuelSettingsDtosReportBasis | null
  "GET /api/v1/fuel/requisitions": RequisitionDtosRequisitionView[] | null
  "POST /api/v1/fuel/requisitions": RequisitionDtosRequisitionView | null
  "PUT /api/v1/fuel/requisitions/{id}": RequisitionDtosRequisitionView | null
  "POST /api/v1/fuel/requisitions/{id}/cancel": RequisitionDtosRequisitionView | null
  "POST /api/v1/fuel/requisitions/{id}/convert": RequisitionDtosRequisitionView | null
  "POST /api/v1/fuel/requisitions/{id}/submit": RequisitionDtosRequisitionView | null
  "GET /api/v1/fuel/reservations": { content: ReservationResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/fuel/reservations": ReservationResponse | null
  "POST /api/v1/fuel/reservations/{id}/release": ReservationResponse | null
  "GET /api/v1/fuel/routes": RouteDtosRouteView[] | null
  "POST /api/v1/fuel/routes": RouteDtosRouteView | null
  "GET /api/v1/fuel/routes/{id}": RouteDtosRouteView | null
  "POST /api/v1/fuel/routes/{id}/cancel": RouteDtosRouteView | null
  "PUT /api/v1/fuel/routes/{id}/stop-order": RouteDtosRouteView | null
  "POST /api/v1/fuel/routes/{id}/stops": RouteDtosRouteView | null
  "DELETE /api/v1/fuel/routes/{id}/stops/{deliveryId}": RouteDtosRouteView | null
  "GET /api/v1/fuel/routes/{id}/suggested-order": RouteDtosSuggestedOrder | null
  "GET /api/v1/fuel/scopes": ScopeDtosUserScope[] | null
  "GET /api/v1/fuel/scopes/me": ScopeDtosMyScope | null
  "PUT /api/v1/fuel/scopes/users/{userId}": ScopeDtosUserScope | null
  "GET /api/v1/fuel/settings": FuelSettingsDtosSettingsResponse | null
  "PUT /api/v1/fuel/settings": FuelSettingsDtosSettingsResponse | null
  "GET /api/v1/fuel/settings/arrival-check": ArrivalCheckDtosArrivalPolicy | null
  "PUT /api/v1/fuel/settings/arrival-check": ArrivalCheckDtosArrivalPolicy | null
  "GET /api/v1/fuel/settings/controls": FuelWholesaleDtosControlsResponse | null
  "PUT /api/v1/fuel/settings/controls": FuelWholesaleDtosControlsResponse | null
  "PUT /api/v1/fuel/settings/emergency-contact": FuelSettingsDtosEmergencyContact | null
  "GET /api/v1/fuel/settings/enforcement": EnforcementDtosControlState[] | null
  "GET /api/v1/fuel/settings/enforcement-readiness": EnforcementDtosReadiness | null
  "PUT /api/v1/fuel/settings/enforcement/{control}": EnforcementDtosControlState | null
  "GET /api/v1/fuel/settings/enforcement/{control}/blockers": EnforcementDtosBlockers | null
  "GET /api/v1/fuel/settings/enforcement/{control}/observations": EnforcementDtosObservation[] | null
  "GET /api/v1/fuel/settings/pod-policy": PodDtosPodPolicy | null
  "PUT /api/v1/fuel/settings/pod-policy": PodDtosPodPolicy | null
  "GET /api/v1/fuel/shift-controls": ShiftControlDtosControls | null
  "DELETE /api/v1/fuel/shift-controls/overrides": unknown
  "PUT /api/v1/fuel/shift-controls/overrides": ShiftControlDtosOverrideView | null
  "PUT /api/v1/fuel/shift-controls/repeat-policy": ShiftControlDtosPolicy | null
  "GET /api/v1/fuel/supplier-invoices": SupplierInvoiceDtosInvoiceResponse[] | null
  "POST /api/v1/fuel/supplier-invoices": SupplierInvoiceDtosInvoiceResponse | null
  "GET /api/v1/fuel/supplier-invoices/candidates": SupplierInvoiceDtosReceiptLine[] | null
  "GET /api/v1/fuel/supplier-invoices/{id}": SupplierInvoiceDtosInvoiceResponse | null
  "POST /api/v1/fuel/supplier-invoices/{id}/approve": SupplierInvoiceDtosInvoiceResponse | null
  "POST /api/v1/fuel/supplier-invoices/{id}/reject": SupplierInvoiceDtosInvoiceResponse | null
  "POST /api/v1/fuel/supplier-invoices/{id}/send-to-ap": SupplierInvoiceDtosInvoiceResponse | null
  "GET /api/v1/fuel/suppliers": SupplierResponse[] | null
  "POST /api/v1/fuel/suppliers": SupplierResponse | null
  "PUT /api/v1/fuel/suppliers/{id}": SupplierResponse | null
  "POST /api/v1/fuel/suppliers/{id}/approve": SupplierResponse | null
  "GET /api/v1/fuel/suppliers/{id}/statement": Blob
  "POST /api/v1/fuel/suppliers/{id}/suspend": SupplierResponse | null
  "GET /api/v1/fuel/suppliers/{supplierId}/bank-accounts": SupplierBankDtosBankAccountView[] | null
  "POST /api/v1/fuel/suppliers/{supplierId}/bank-accounts": SupplierBankDtosBankAccountView | null
  "POST /api/v1/fuel/suppliers/{supplierId}/bank-accounts/{id}/reject": SupplierBankDtosBankAccountView | null
  "GET /api/v1/fuel/suppliers/{supplierId}/bank-accounts/{id}/reveal": SupplierBankDtosRevealedAccount | null
  "POST /api/v1/fuel/suppliers/{supplierId}/bank-accounts/{id}/verify": SupplierBankDtosBankAccountView | null
  "POST /api/v1/fuel/suppliers/{supplierId}/bank-accounts/{id}/withdraw": SupplierBankDtosBankAccountView | null
  "GET /api/v1/fuel/tankers": TankerResponse[] | null
  "POST /api/v1/fuel/tankers": TankerResponse | null
  "GET /api/v1/fuel/tankers/fleet-vehicles": FleetVehicleOption[] | null
  "DELETE /api/v1/fuel/tankers/{id}": unknown
  "PUT /api/v1/fuel/tankers/{id}": TankerResponse | null
  "GET /api/v1/fuel/tankers/{id}/compartment-loads": CompartmentLoadView[] | null
  "GET /api/v1/fuel/tankers/{id}/compartment-ratings": EligibilityDtosCompartmentRatingView[] | null
  "GET /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/cleanings": EligibilityDtosCleaningView[] | null
  "POST /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/cleanings": EligibilityDtosCleaningView | null
  "GET /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/cleanings/{cleaningId}/certificate": Blob
  "POST /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/cleanings/{cleaningId}/certificate": EligibilityDtosCleaningView | null
  "POST /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/cleanings/{cleaningId}/verify": EligibilityDtosCleaningView | null
  "PUT /api/v1/fuel/tankers/{id}/compartments/{compartmentId}/rating": EligibilityDtosCompartmentRatingView | null
  "GET /api/v1/fuel/tankers/{id}/specs": EligibilityDtosTankerSpecsView | null
  "PUT /api/v1/fuel/tankers/{id}/specs": EligibilityDtosTankerSpecsView | null
  "GET /api/v1/fuel/tanks": TankResponse[] | null
  "POST /api/v1/fuel/tanks": TankResponse | null
  "GET /api/v1/fuel/tanks/utilization-forecast": TankUtilizationForecastResponse[] | null
  "GET /api/v1/fuel/tanks/{id}": TankResponse | null
  "PUT /api/v1/fuel/tanks/{id}": TankResponse | null
  "POST /api/v1/fuel/tanks/{id}/adjust": FuelWholesaleDtosAdjustOutcome | null
  "POST /api/v1/fuel/tanks/{id}/deactivate": unknown
  "GET /api/v1/fuel/tanks/{id}/dip-readings": { content: DipReadingResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/fuel/tanks/{id}/dip-readings": DipReadingResponse | null
  "POST /api/v1/fuel/tanks/{id}/dispatch": DispatchResponse | null
  "PUT /api/v1/fuel/tanks/{id}/placement": TankResponse | null
  "POST /api/v1/fuel/tanks/{id}/receive": ReceiptResponse | null
  "GET /api/v1/fuel/tanks/{id}/reconciliation-report": Blob
  "GET /api/v1/fuel/tanks/{id}/reorder-suggestion": ReorderSuggestionResponse | null
  "GET /api/v1/fuel/transfers": { content: TransferResponse[]; totalElements: number; totalPages: number; number: number; size: number; numberOfElements?: number; first?: boolean; last?: boolean; empty?: boolean } | null
  "POST /api/v1/fuel/transfers": TransferResponse | null
  "GET /api/v1/fuel/truck-stop/account-statements/{accountId}": AccountStatementDtosStatement | null
  "GET /api/v1/fuel/truck-stop/available-services": TruckStopDtosServiceOption[] | null
  "GET /api/v1/fuel/truck-stop/bays": StayDtosBayView[] | null
  "POST /api/v1/fuel/truck-stop/bays": StayDtosBayView | null
  "PUT /api/v1/fuel/truck-stop/bays/{id}/active": StayDtosBayView | null
  "GET /api/v1/fuel/truck-stop/fleet-vehicles": FleetVehicleOption[] | null
  "GET /api/v1/fuel/truck-stop/offerings": TruckStopDtosOfferingResponse[] | null
  "POST /api/v1/fuel/truck-stop/offerings": TruckStopDtosOfferingResponse | null
  "GET /api/v1/fuel/truck-stop/offerings/{id}/slots": TruckStopDtosSlot[] | null
  "PUT /api/v1/fuel/truck-stop/offerings/{id}/status": TruckStopDtosOfferingResponse | null
  "GET /api/v1/fuel/truck-stop/parking-settings": StayDtosSettingsView | null
  "PUT /api/v1/fuel/truck-stop/parking-settings": StayDtosSettingsView | null
  "GET /api/v1/fuel/truck-stop/reservations": TruckStopDtosReservationResponse[] | null
  "POST /api/v1/fuel/truck-stop/reservations": TruckStopDtosReservationResponse | null
  "POST /api/v1/fuel/truck-stop/reservations/{id}/cancel": TruckStopDtosReservationResponse | null
  "POST /api/v1/fuel/truck-stop/reservations/{id}/complete": TruckStopDtosReservationResponse | null
  "POST /api/v1/fuel/truck-stop/reservations/{id}/no-show": TruckStopDtosReservationResponse | null
  "GET /api/v1/fuel/truck-stop/stay-requests": StayRequestDtosStaffStayRequestView[] | null
  "POST /api/v1/fuel/truck-stop/stay-requests/{id}/approve": StayRequestDtosStaffStayRequestView | null
  "POST /api/v1/fuel/truck-stop/stay-requests/{id}/decline": StayRequestDtosStaffStayRequestView | null
  "GET /api/v1/fuel/truck-stop/stays": StayDtosStayView[] | null
  "POST /api/v1/fuel/truck-stop/stays": StayDtosStayView | null
  "GET /api/v1/fuel/truck-stop/stays/capacity": StayDtosCapacityView | null
  "GET /api/v1/fuel/truck-stop/stays/occupancy": StayDtosOccupancy | null
  "PUT /api/v1/fuel/truck-stop/stays/{id}/account": StayDtosStayView | null
  "PUT /api/v1/fuel/truck-stop/stays/{id}/bay": StayDtosStayView | null
  "POST /api/v1/fuel/truck-stop/stays/{id}/cancel": StayDtosStayView | null
  "POST /api/v1/fuel/truck-stop/stays/{id}/check-in": StayDtosStayView | null
  "POST /api/v1/fuel/truck-stop/stays/{id}/check-out": StayDtosStayView | null
  "PUT /api/v1/fuel/truck-stop/stays/{id}/departure": StayDtosStayView | null
  "POST /api/v1/fuel/truck-stop/stays/{id}/invoice": StayDtosStayView | null
  "POST /api/v1/fuel/truck-stop/stays/{id}/no-show": StayDtosStayView | null
  "GET /api/v1/fuel/truck-stop/tabs": TabDtosTabView[] | null
  "POST /api/v1/fuel/truck-stop/tabs": TabDtosTabView | null
  "GET /api/v1/fuel/truck-stop/tabs/takings": TabDtosTakingsReport | null
  "GET /api/v1/fuel/truck-stop/tabs/vat": TabDtosVatInfo | null
  "PUT /api/v1/fuel/truck-stop/tabs/{id}/account": TabDtosTabView | null
  "POST /api/v1/fuel/truck-stop/tabs/{id}/charge": TabDtosTabView | null
  "POST /api/v1/fuel/truck-stop/tabs/{id}/invoice": TabDtosTabView | null
  "POST /api/v1/fuel/truck-stop/tabs/{id}/lines": TabDtosTabView | null
  "DELETE /api/v1/fuel/truck-stop/tabs/{id}/lines/{lineId}": TabDtosTabView | null
  "POST /api/v1/fuel/truck-stop/tabs/{id}/settle": TabDtosTabView | null
  "POST /api/v1/fuel/truck-stop/tabs/{id}/void": TabDtosTabView | null
  "GET /api/v1/fuel/variances": FuelDistributionDtosVarianceList | null
  "POST /api/v1/fuel/variances/{id}/close": FuelDistributionDtosVarianceView | null
  "POST /api/v1/fuel/variances/{id}/investigate": FuelDistributionDtosVarianceView | null
}

export interface AccountStatementDtosInvoiceStanding {
  invoiceId: string | null
  invoiceNumber: string | null
  status: string | null
  issuedAt: string | null
  total: number | null
  paid: number | null
  credited: number | null
  outstanding: number | null
}

export interface AccountStatementDtosLine {
  date: string | null
  kind: string | null
  sourceId: string | null
  vehicleRegistration: string | null
  description: string | null
  amount: number | null
  invoiceState: string | null
  invoiceNumber: string | null
  invoiceId: string | null
}

export interface AccountStatementDtosStatement {
  accountId: string | null
  from: string | null
  to: string | null
  lines: AccountStatementDtosLine[] | null
  total: number | null
  invoiced: number | null
  notInvoiced: number | null
  division: string | null
  invoices: AccountStatementDtosInvoiceStanding[] | null
  invoicedWithVat: number | null
  paid: number | null
  credited: number | null
  outstanding: number | null
  settlementKnown: boolean
}

export interface AlertRecipientDtosTopic {
  topic: string | null
  label: string | null
  userIds: string[] | null
  excludeAdmins: boolean
  adminsByDefault: boolean
}

export interface ApprovalRequestResponse {
  id: string | null
  module: string | null
  entityType: string | null
  entityId: string | null
  status: string | null
  approvalMode: string | null
  submittedBy: string | null
  submittedAt: string | null
  completedAt: string | null
  resubmittedFromId: string | null
  steps: ApprovalStepResponse[] | null
}

export interface ApprovalStepResponse {
  id: string | null
  approvalRequestId: string | null
  stepOrder: number
  approverType: string | null
  approverValue: string | null
  approverName: string | null
  status: string | null
  actedBy: string | null
  actedAt: string | null
  comment: string | null
  publicToken: string | null
}

export interface ArrivalCheckDtosArrivalCheckView {
  deliveryId: string | null
  allowed: boolean
  findings: EligibilityDtosFinding[] | null
  checkedAt: string | null
  checkId: string | null
  status: string | null
  freshHours: number | null
  expiresAt: string | null
  releasedAt: string | null
}

export interface ArrivalCheckDtosArrivalPolicy {
  freshHours: number
  defaultFreshHours: number
  enforced: boolean
}

export interface AutoAcceptDtosSetting {
  shiftsEnabled: boolean
  gaugesEnabled: boolean
  gaugeMaxDifferenceLitres: number | null
}

export interface AutomationDtosApHandOff {
  enabled: boolean
}

export interface AutomationDtosAutomationSettings {
  alertOverduePurchaseOrders: boolean
  varianceReviewDays: number | null
}

export interface AutomationDtosLogView {
  id: string | null
  ruleId: string | null
  tankName: string | null
  outcome: string | null
  detail: string | null
  requisitionId: string | null
  ranAt: string | null
}

export interface AutomationDtosRuleView {
  id: string | null
  tankId: string | null
  tankName: string | null
  fuelType: string | null
  currentLitres: number | null
  supplierId: string | null
  supplierName: string | null
  reorderBelowLitres: number | null
  orderLitres: number | null
  estimatedPrice: number | null
  enabled: boolean
  belowLevel: boolean
  lastCheckedAt: string | null
  lastDraftedAt: string | null
}

export interface AutomationDtosRunResult {
  checked: number
  drafted: number
  alreadyOpen: number
  failed: number
  requisitionNumbers: string[] | null
}

export interface AvailabilityResponse {
  tanks: AvailabilityResponseTankLine[] | null
  depots: AvailabilityResponseDepotLine[] | null
}

export interface AvailabilityResponseDepotLine {
  depotId: string | null
  depotName: string | null
  fuelType: string | null
  physical: number | null
  reserved: number | null
  safetyStock: number | null
  availableToPromise: number | null
}

export interface AvailabilityResponseTankLine {
  tankId: string | null
  tankName: string | null
  fuelType: string | null
  depotId: string | null
  physical: number | null
  reserved: number | null
  safetyStock: number | null
  availableToPromise: number | null
  ledgerBalance: number | null
  ledgerMatches: boolean
}

export interface CompartmentLoadView {
  deliveryId: string | null
  status: string | null
  scheduledAt: string | null
  customerName: string | null
  fuelType: string | null
  compartmentId: string | null
  litres: number | null
}

export interface ComplianceLinkageDtosCoverage {
  entities: ComplianceLinkageDtosCoverageRow[] | null
  unlinkedLicences: number
  sites: ComplianceLinkageDtosSiteCoverageRow[] | null
}

export interface ComplianceLinkageDtosCoverageRow {
  legalEntityId: string | null
  name: string | null
  valid: number
  expiring: number
  expired: number
  activities: string[] | null
}

export interface ComplianceLinkageDtosEvidenceView {
  id: string | null
  itemId: string | null
  fileRef: string | null
  note: string | null
  capturedBy: string | null
  capturedAt: string | null
  status: string | null
  supersededReason: string | null
  fileStored: boolean
  contentType: string | null
  fileSizeBytes: number | null
  fileName: string | null
  verifiedBy: string | null
  verifiedAt: string | null
}

export interface ComplianceLinkageDtosSiteCoverageRow {
  depotId: string | null
  name: string | null
  legalEntityId: string | null
  legalEntityName: string | null
  valid: number
  expiring: number
  expired: number
  activities: string[] | null
}

export interface ComplianceResponse {
  id: string | null
  itemType: string | null
  title: string | null
  referenceNo: string | null
  subjectType: string | null
  subjectId: string | null
  subjectLabel: string | null
  issuedOn: string | null
  expiresOn: string | null
  notes: string | null
  status: string | null
  daysToExpiry: number
  legalEntityId: string | null
  legalEntityName: string | null
  licensedActivity: string | null
  issuingAuthority: string | null
  evidenceCount: number
  depotId: string | null
  depotName: string | null
  detailsHidden: boolean
}

export interface ContractDtosContractView {
  id: string | null
  accountId: string | null
  customerName: string | null
  contractNumber: string | null
  title: string | null
  startDate: string | null
  endDate: string | null
  fuelType: string | null
  committedLitres: number | null
  terms: string | null
  status: string | null
  cancelledReason: string | null
  deliveredLitres: number | null
  percentOfCommitment: number | null
  litresRemaining: number | null
  daysLeft: number | null
  linkedPrices: number
  prices: ContractDtosLinkedPrice[] | null
  createdAt: string | null
}

export interface ContractDtosLinkedPrice {
  priceId: string | null
  fuelType: string | null
  pricePerLitre: number | null
  minLitres: number | null
  validFrom: string | null
  validTo: string | null
  approvalStatus: string | null
  live: boolean
  fromLitres: number | null
  inEffect: boolean
}

export interface CreditCheckResponse {
  creditLimit: number | null
  invoicesOutstanding: number | null
  deliveredNotInvoiced: number | null
  otherOpenOrders: number | null
  thisOrder: number | null
  exposureAfter: number | null
  withinLimit: boolean
  onCreditHold: boolean
}

export interface CustomerAccountResponse {
  id: string | null
  crmCustomerId: string | null
  customerName: string | null
  customerType: string | null
  creditLimit: number | null
  paymentTermsDays: number
  creditHold: boolean
  creditHoldReason: string | null
  licenceNumber: string | null
  notes: string | null
  siteCount: number
  sites: CustomerSiteResponse[] | null
  createdAt: string | null
}

export interface CustomerSiteResponse {
  id: string | null
  accountId: string | null
  name: string | null
  address: string | null
  contactName: string | null
  contactPhone: string | null
  deliveryInstructions: string | null
  operatingHours: string | null
  distanceKm: number | null
  latitude: number | null
  longitude: number | null
}

export interface DeliveryExceptionDtosExceptionView {
  id: string | null
  deliveryId: string | null
  kind: string | null
  reasonCode: string | null
  note: string | null
  litresReturned: number | null
  rescheduledTo: string | null
  attemptNumber: number
  recordedBy: string | null
  recordedAt: string | null
}

export interface DeliveryExecutionDtosEvent {
  at: string | null
  type: string | null
  text: string | null
  severity: string | null
}

export interface DeliveryExecutionDtosExecution {
  deliveryId: string | null
  status: string | null
  driverName: string | null
  vehicleReg: string | null
  receiverName: string | null
  signedOnBehalf: boolean
  litresOrdered: number | null
  litresLoaded: number | null
  litresDelivered: number | null
  meterStart: number | null
  meterEnd: number | null
  failedAttempts: number
  events: DeliveryExecutionDtosEvent[] | null
}

export interface DeliveryResponse {
  id: string | null
  tankId: string | null
  customerId: string | null
  deliveryAddress: Record<string, string> | null
  fuelType: string | null
  litresOrdered: number | null
  litresDelivered: number | null
  pricePerLitre: number | null
  totalAmount: number | null
  status: string | null
  scheduledAt: string | null
  deliveredAt: string | null
  driverName: string | null
  vehicleReg: string | null
  receiverName: string | null
  receiverIdBadge: string | null
  meterReadingStart: number | null
  meterReadingEnd: number | null
  receiptNumber: string | null
  receiptGeneratedAt: string | null
  signedOnBehalf: boolean
  onBehalfOf: string | null
  createdAt: string | null
  reversedAt: string | null
  reversalReason: string | null
  siteId: string | null
  orderId: string | null
  loadedLitres: number | null
  sealNumbers: string | null
  invoiceState: string | null
  invoiceId: string | null
  invoiceNumber: string | null
  invoiceError: string | null
  tankerId: string | null
  driverEmployeeId: string | null
  windowStart: string | null
  windowEnd: string | null
  failedAttempts: number
  routeId: string | null
  routeSequence: number | null
}

export interface DepotResponse {
  id: string | null
  name: string | null
  code: string | null
  address: string | null
  active: boolean
  tankCount: number
  createdAt: string | null
  supplyingDepotId: string | null
}

export interface DipReadingResponse {
  id: string | null
  tankId: string | null
  readAt: string | null
  actualLitres: number | null
  calculatedLitres: number | null
  varianceLitres: number | null
  negativeVariance: boolean
  readBy: string | null
  createdAt: string | null
}

export interface DipToleranceDtosSetting {
  toleranceLitres: number | null
  tolerancePct: number | null
  smsLitres: number | null
  smsPct: number | null
}

export interface DispatchResponse {
  id: string | null
  tankId: string | null
  vehicleId: string | null
  assetId: string | null
  customerId: string | null
  recipientName: string | null
  litresDispensed: number | null
  pricePerLitre: number | null
  dispatchedAt: string | null
  odometerReading: number | null
  hoursReading: number | null
  authorisedBy: string | null
  levelBefore: number | null
  levelAfter: number | null
  createdAt: string | null
  reversedAt: string | null
  reversalReason: string | null
  destinationDepotId: string | null
  transferId: string | null
  costPerLitreAtSale: number | null
}

export interface DivisionSalesDtosReport {
  from: string | null
  to: string | null
  previousFrom: string | null
  previousTo: string | null
  moneyShown: boolean
  divisions: DivisionSalesDtosRow[] | null
  total: DivisionSalesDtosRow | null
}

export interface DivisionSalesDtosRow {
  division: string | null
  label: string | null
  count: number
  litres: number | null
  revenue: number | null
  dailyRevenue: number[] | null
  previousCount: number
  previousLitres: number | null
  previousRevenue: number | null
}

export interface DriverResponse {
  id: string | null
  name: string | null
  jobTitle: string | null
  phone: string | null
}

export interface EligibilityDtosApprovedTankerView {
  tankerId: string | null
  registration: string | null
}

export interface EligibilityDtosChangeoverRuleView {
  id: string | null
  fromFuel: string | null
  toFuel: string | null
  note: string | null
}

export interface EligibilityDtosCleaningView {
  id: string | null
  compartmentId: string | null
  cleanedAt: string | null
  method: string | null
  certificateRef: string | null
  evidenceNote: string | null
  recordedBy: string | null
  fileStored: boolean
  fileName: string | null
  contentType: string | null
  fileSizeBytes: number | null
  verifiedBy: string | null
  verifiedAt: string | null
}

export interface EligibilityDtosCompartmentRatingView {
  compartmentId: string | null
  number: number
  capacityLitres: number | null
  fuelTypes: string[] | null
  lastCargo: string | null
  lastCargoAt: string | null
  lastCleanedAt: string | null
}

export interface EligibilityDtosDriverApprovalView {
  employeeId: string | null
  driverName: string | null
  status: string | null
  inductionDate: string | null
  inductionExpiry: string | null
  trainingRef: string | null
  trainingExpiry: string | null
  conditions: string | null
  state: string | null
}

export interface EligibilityDtosEligibilityResult {
  findings: EligibilityDtosFinding[] | null
}

export interface EligibilityDtosEligibilitySettings {
  requireCompartmentRating: boolean
  requireVerifiedCleaning: boolean | null
}

export interface EligibilityDtosFinding {
  code: string | null
  severity: EligibilityDtosSeverity | null
  message: string | null
}

export interface EligibilityDtosOverrideView {
  id: string | null
  deliveryId: string | null
  tankerId: string | null
  tankerRegistration: string | null
  driverEmployeeId: string | null
  findings: string | null
  reason: string | null
  approvedBy: string | null
  approvedByName: string | null
  createdAt: string | null
}

export type EligibilityDtosSeverity = "BLOCK" | "REVIEW" | "INFO"

export interface EligibilityDtosSiteRuleView {
  siteId: string | null
  hasRule: boolean
  maxCapacityLitres: number | null
  maxGvmKg: number | null
  maxLengthM: number | null
  maxWidthM: number | null
  maxHeightM: number | null
  approvedTypes: string[] | null
  accessNotes: string | null
  approvedTankers: EligibilityDtosApprovedTankerView[] | null
  requireApprovedDrivers: boolean
  requiredTraining: string | null
}

export interface EligibilityDtosTankerSpecsView {
  tankerId: string | null
  registration: string | null
  tankerType: string | null
  gvmKg: number | null
  lengthM: number | null
  widthM: number | null
  heightM: number | null
}

export interface EnforcementDtosBlockers {
  control: string | null
  target: string | null
  allowed: boolean
  blockers: string[] | null
}

export interface EnforcementDtosControlState {
  control: string | null
  state: string | null
  pilotDepotIds: string[] | null
  reason: string | null
  stateSince: string | null
  version: number
  changedBy: string | null
  observationsLast7Days: number
  nextStates: string[] | null
}

export interface EnforcementDtosObservation {
  deliveryId: string | null
  message: string | null
  at: string | null
}

export interface EnforcementDtosReadiness {
  days: number
  arrivalCheckEnforced: boolean
  podPolicyEnforced: boolean
  delivered: number
  wouldRefuseNoReceiver: number
  wouldRefuseNoArrivalCheck: number
  wouldRefuseNoSignature: number
}

export interface EnquiryDtosAcceptance {
  revisionNo: number
  acceptedBy: string | null
  channel: string | null
  reference: string | null
  acceptedOn: string | null
  recordedBy: string | null
  recordedAt: string | null
}

export interface EnquiryDtosEnquiryResponse {
  id: string | null
  enquiryNumber: string | null
  accountId: string | null
  accountName: string | null
  contactName: string | null
  contactPhone: string | null
  contactEmail: string | null
  fuelType: string | null
  litres: number | null
  requestedDate: string | null
  source: string | null
  status: string | null
  quoteOrderId: string | null
  quoteOrderNumber: string | null
  decisionReason: string | null
  notes: string | null
  createdAt: string | null
  decidedAt: string | null
}

export interface EnquiryDtosOrderHistory {
  revisions: EnquiryDtosRevision[] | null
  acceptance: EnquiryDtosAcceptance | null
}

export interface EnquiryDtosRevision {
  revisionNo: number
  siteId: string | null
  fuelType: string | null
  litres: number | null
  pricePerLitre: number | null
  requestedDate: string | null
  quoteValidUntil: string | null
  customerReference: string | null
  notes: string | null
  recordedBy: string | null
  recordedAt: string | null
  priceChange: number | null
}

export interface FleetVehicleOption {
  id: string | null
  registration: string | null
  label: string | null
  linkedTankerRegistration: string | null
}

export interface ForecourtDtosAdjustmentView {
  id: string | null
  shiftId: string | null
  kind: string | null
  amount: number | null
  reason: string | null
  status: string | null
  recordedBy: string | null
  recordedAt: string | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
}

export interface ForecourtDtosForecourtSummary {
  days: number
  shifts: number
  litres: number | null
  sales: number | null
  variance: number | null
  flaggedShifts: number
  byFuel: ForecourtDtosFuelTotal[] | null
}

export interface ForecourtDtosFuelTotal {
  fuelType: string | null
  litres: number | null
  sales: number | null
}

export interface ForecourtDtosPumpResponse {
  id: string | null
  name: string | null
  tankId: string | null
  tankName: string | null
  fuelType: string | null
  pricePerLitre: number | null
  lastMeter: number | null
  active: boolean
  onShift: boolean
  dispenserLabel: string | null
  nozzleNumber: number | null
}

export interface ForecourtDtosReadingResponse {
  pumpId: string | null
  pumpName: string | null
  fuelType: string | null
  openingMeter: number | null
  openingGap: number | null
  closingMeter: number | null
  testLitres: number | null
  litresSold: number | null
  pricePerLitre: number | null
  salesValue: number | null
}

export interface ForecourtDtosShiftResponse {
  id: string | null
  shiftNumber: string | null
  attendantName: string | null
  status: string | null
  openedAt: string | null
  closedAt: string | null
  cash: number | null
  card: number | null
  account: number | null
  other: number | null
  expected: number | null
  litresSold: number | null
  variance: number | null
  varianceReason: string | null
  notes: string | null
  reverseReason: string | null
  readings: ForecourtDtosReadingResponse[] | null
  fleetCard: number | null
  adjustments: number | null
  tolerance: number | null
  reviewStatus: string | null
  reviewNote: string | null
  reviewedAt: string | null
  providerOpenedAt: string | null
  providerClosedAt: string | null
}

export interface ForecourtSupplyDtosForecourt {
  depotId: string | null
  name: string | null
  shifts: number
  litresSold: number | null
  salesValue: number | null
}

export interface ForecourtSupplyDtosForecourtMatching {
  depotId: string | null
  name: string | null
  matched: ForecourtSupplyDtosMatched[] | null
  openDispatches: ForecourtSupplyDtosOpenDispatch[] | null
  openReceipts: ForecourtSupplyDtosOpenReceipt[] | null
  dispatchedLitres: number | null
  receivedLitres: number | null
}

export interface ForecourtSupplyDtosInbound {
  depotId: string | null
  name: string | null
  supplierId: string | null
  supplierName: string | null
  fromSupplierDepot: number | null
  fromOtherDepots: number | null
  fromSuppliers: number | null
  totalIn: number | null
  supplierDepotSharePct: number | null
  litresSold: number | null
}

export interface ForecourtSupplyDtosLinkedReceipt {
  matchId: string | null
  receiptId: string | null
  receivedAt: string | null
  litres: number | null
  deliveryNote: string | null
}

export interface ForecourtSupplyDtosMatched {
  dispatchId: string | null
  dispatchedAt: string | null
  fromTank: string | null
  fuelType: string | null
  litresDispatched: number | null
  litresReceived: number | null
  difference: number | null
  receipts: ForecourtSupplyDtosLinkedReceipt[] | null
  byTransfer: boolean
}

export interface ForecourtSupplyDtosMatchingReport {
  from: string | null
  to: string | null
  forecourts: ForecourtSupplyDtosForecourtMatching[] | null
}

export interface ForecourtSupplyDtosOpenDispatch {
  dispatchId: string | null
  dispatchedAt: string | null
  fromTank: string | null
  fuelType: string | null
  litres: number | null
}

export interface ForecourtSupplyDtosOpenReceipt {
  receiptId: string | null
  receivedAt: string | null
  tank: string | null
  fuelType: string | null
  litres: number | null
  deliveryNote: string | null
}

export interface ForecourtSupplyDtosReconciliation {
  from: string | null
  to: string | null
  forecourts: ForecourtSupplyDtosInbound[] | null
  totalIn: number | null
  totalSold: number | null
  shiftBasis: ForecourtSupplyDtosShiftBasis | null
}

export interface ForecourtSupplyDtosReport {
  from: string | null
  to: string | null
  moneyShown: boolean
  suppliers: ForecourtSupplyDtosSupplier[] | null
  totalLitres: number | null
  totalSales: number | null
  readingsLeftOut: number
  shiftBasis: ForecourtSupplyDtosShiftBasis | null
}

export interface ForecourtSupplyDtosShare {
  supplyingDepotId: string | null
  name: string | null
  percentage: number | null
}

export interface ForecourtSupplyDtosShiftBasis {
  basis: string | null
  timezone: string | null
  systemTimeFallbacks: number
}

export interface ForecourtSupplyDtosSupplier {
  supplierId: string | null
  name: string | null
  unassigned: boolean
  forecourts: ForecourtSupplyDtosForecourt[] | null
  litresSold: number | null
  salesValue: number | null
}

export interface FreightAdjustmentDtosFreightAdjustmentView {
  id: string | null
  amount: number | null
  note: string | null
  litresInTank: number | null
  absorbedAmount: number | null
  unabsorbedAmount: number | null
  costBefore: number | null
  costAfter: number | null
  createdAt: string | null
  createdBy: string | null
}

export interface FreightAdjustmentDtosReceiptFreightView {
  receiptId: string | null
  freightTotal: number | null
  landedPricePerLitre: number | null
  adjustments: FreightAdjustmentDtosFreightAdjustmentView[] | null
}

export interface FuelAccessDtosAccessSummary {
  legacyMode: boolean
  activeDivisions: string[] | null
  scope: ScopeDtosMyScope | null
  emergencyContact: FuelSettingsDtosEmergencyContact | null
}

export interface FuelDashboardSummary {
  today: string | null
  monthLitres: number | null
  monthDispatches: number
  monthReceipts: number
  dailyLitres: number[] | null
  negativeVarianceReadings: number
  openDeliveries: number
  inTransitDeliveries: number
  overdueDeliveries: number
  nextDeliveries: FuelDashboardSummaryNextDelivery[] | null
}

export interface FuelDashboardSummaryNextDelivery {
  id: string | null
  status: string | null
  fuelType: string | null
  litresOrdered: number | null
  scheduledAt: string | null
}

export interface FuelDistributionDtosEvidenceView {
  id: string | null
  deliveryId: string | null
  kind: string | null
  fileRef: string | null
  latitude: number | null
  longitude: number | null
  accuracyM: number | null
  note: string | null
  capturedAt: string | null
  capturedBy: string | null
  status: string | null
  supersededReason: string | null
  verifiedBy: string | null
  verifiedAt: string | null
  locked: boolean
  fileStored: boolean
  contentType: string | null
  fileSizeBytes: number | null
}

export interface FuelDistributionDtosVarianceList {
  toleranceSet: boolean
  variances: FuelDistributionDtosVarianceView[] | null
}

export interface FuelDistributionDtosVarianceView {
  id: string | null
  deliveryId: string | null
  receiptNumber: string | null
  driverName: string | null
  vehicleReg: string | null
  loadedLitres: number | null
  deliveredLitres: number | null
  varianceLitres: number | null
  variancePct: number | null
  tolerancePct: number | null
  status: string | null
  decision: string | null
  note: string | null
  reviewedBy: string | null
  reviewedAt: string | null
  detectedAt: string | null
}

export type FuelDivision = "WHOLESALE_SUPPLY" | "DISTRIBUTION" | "RETAIL_FORECOURT" | "TRUCK_STOP"

export interface FuelInvoiceAttemptDtosAttemptView {
  id: string | null
  customerId: string | null
  customerName: string | null
  status: string | null
  needsAttention: boolean
  receiptNumbers: string[] | null
  deliveryCount: number
  invoiceId: string | null
  invoiceNumber: string | null
  error: string | null
  attemptedBy: string | null
  startedAt: string | null
  finishedAt: string | null
  resolvedBy: string | null
  resolvedAt: string | null
  resolutionNote: string | null
}

export interface FuelMarginLineResponse {
  sourceType: string | null
  id: string | null
  tankId: string | null
  occurredAt: string | null
  litres: number | null
  pricePerLitre: number | null
  costPerLitreAtSale: number | null
  revenue: number | null
  cost: number | null
  margin: number | null
  marginPercent: number | null
  recipientLabel: string | null
}

export interface FuelMarginReportResponse {
  fromDate: string | null
  toDate: string | null
  totalRevenue: number | null
  totalCostOfRevenueGenerating: number | null
  totalMargin: number | null
  marginPercent: number | null
  totalInternalLitres: number | null
  totalInternalCost: number | null
  transactionsWithoutCostData: number
  lines: FuelMarginLineResponse[] | null
}

export interface FuelOfflineConflictServiceConflict {
  id: string | null
  kind: string | null
  clientRequestId: string | null
  entityId: string | null
  userId: string | null
  reason: string | null
  capturedAt: string | null
  createdAt: string | null
  status: string | null
}

export interface FuelProfileDtosChecklistItem {
  key: string | null
  label: string | null
  done: boolean
}

export interface FuelProfileDtosDivisionView {
  division: FuelDivision | null
  label: string | null
  active: boolean
  activatedAt: string | null
  deactivatedAt: string | null
  deactivationReason: string | null
}

export interface FuelProfileDtosLegalEntityResponse {
  id: string | null
  name: string | null
  registrationNo: string | null
  taxNo: string | null
  vatNo: string | null
  address: string | null
  status: string | null
  depotCount: number
}

export interface FuelProfileDtosProfileView {
  status: string | null
  legacyMode: boolean
  businessSize: string | null
  orgStructure: string | null
  wizardStep: number
  wizardAnswers: string | null
  activeDivisions: FuelDivision[] | null
  divisions: FuelProfileDtosDivisionView[] | null
  checklist: FuelProfileDtosChecklistItem[] | null
}

export interface FuelRetailDtosMovementLine {
  label: string | null
  litres: number | null
  count: number
}

export interface FuelRetailDtosTankReconciliation {
  ready: boolean
  message: string | null
  tankId: string | null
  tankName: string | null
  fuelType: string | null
  fromDipAt: string | null
  fromDipLitres: number | null
  toDipAt: string | null
  toDipLitres: number | null
  movements: FuelRetailDtosMovementLine[] | null
  expectedLitres: number | null
  varianceLitres: number | null
  throughputLitres: number | null
  variancePct: number | null
  meterLitres: number | null
  ledgerForecourtLitres: number | null
  meterVsLedgerLitres: number | null
  tolerancePct: number | null
  outsideTolerance: boolean
}

export interface FuelSettingsDtosEmergencyContact {
  name: string | null
  phone: string | null
}

export interface FuelSettingsDtosReportBasis {
  useProviderTimes: boolean
  timezone: string | null
}

export interface FuelSettingsDtosSettingsResponse {
  driverCostPerHour: number | null
  vehicleCostPerKm: number | null
  fixedCostPerDelivery: number | null
  overheadPctOfRevenue: number | null
  defaultTripHours: number | null
  poOverTolerancePct: number | null
  ratesConfigured: boolean
}

export interface FuelWholesaleDtosAdjustOutcome {
  pendingApproval: boolean
  movement: MovementResponse | null
  request: FuelWholesaleDtosAdjustmentRequestView | null
}

export interface FuelWholesaleDtosAdjustmentRequestView {
  id: string | null
  tankId: string | null
  tankName: string | null
  litres: number | null
  reason: string | null
  status: string | null
  requestedBy: string | null
  requestedAt: string | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
}

export interface FuelWholesaleDtosControlsResponse {
  requireSupplierApproval: boolean
  adjustmentThresholdLitres: number | null
  varianceTolerancePct: number | null
  cashVarianceTolerance: number | null
  requireSeparateCloser: boolean
  priceChangeApprovalPct: number | null
  minMarginPct: number | null
  licenceBlockingActivities: string[] | null
}

export interface GaugeImportDtosAliasView {
  id: string | null
  source: string | null
  alias: string | null
  tankId: string | null
  tankName: string | null
  createdAt: string | null
}

export interface GaugeImportDtosGaugeView {
  id: string | null
  source: string | null
  externalId: string | null
  status: string | null
  receivedAt: string | null
  problems: string[] | null
  tankLabel: string | null
  tankId: string | null
  tankName: string | null
  litres: number | null
  readAt: string | null
  senderName: string | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
  dipReadingId: string | null
}

export interface GroupReportDtosReport {
  from: string | null
  to: string | null
  previousFrom: string | null
  previousTo: string | null
  moneyShown: boolean
  entities: GroupReportDtosRow[] | null
  total: GroupReportDtosRow | null
  deliveriesLeftOut: number
  shiftBasis: ForecourtSupplyDtosShiftBasis | null
}

export interface GroupReportDtosRow {
  legalEntityId: string | null
  name: string | null
  unassigned: boolean
  deliveries: number
  litres: number | null
  revenue: number | null
  margin: number | null
  deliveriesWithoutCost: number
  previousDeliveries: number
  previousLitres: number | null
  previousRevenue: number | null
  previousMargin: number | null
  stockLitres: number | null
  stockValue: number | null
  tanksWithoutCost: number
  openVariances: number
  forecourtLitres: number | null
  forecourtSales: number | null
  forecourtShifts: number
}

export interface InvoiceCreatedResponse {
  invoiceId: string | null
  invoiceNumber: string | null
  subtotal: number | null
  vatTotal: number | null
  total: number | null
  deliveries: number
}

export interface InvoiceQueueLine {
  deliveryId: string | null
  receiptNumber: string | null
  customerId: string | null
  customerName: string | null
  fuelType: string | null
  litresDelivered: number | null
  pricePerLitre: number | null
  totalAmount: number | null
  deliveredAt: string | null
  invoiceState: string | null
  invoiceError: string | null
}

export interface LandedCostDtosReport {
  from: string | null
  to: string | null
  routesWithDeliveries: number
  routesLeftOut: number
  routes: LandedCostDtosRouteRow[] | null
  total: LandedCostDtosRollup | null
  byTanker: LandedCostDtosRollup[] | null
  byDepot: LandedCostDtosRollup[] | null
}

export interface LandedCostDtosRollup {
  key: string | null
  label: string | null
  routes: number
  litres: number | null
  revenue: number | null
  productCost: number | null
  transportCost: number | null
  landedCost: number | null
  landedPerLitre: number | null
  marginPerLitre: number | null
  margin: number | null
}

export interface LandedCostDtosRouteRow {
  routeId: string | null
  routeDate: string | null
  label: string | null
  tankerRegistration: string | null
  deliveredStops: number
  litres: number | null
  revenue: number | null
  productCost: number | null
  transportCost: number | null
  landedCost: number | null
  productPerLitre: number | null
  transportPerLitre: number | null
  landedPerLitre: number | null
  revenuePerLitre: number | null
  marginPerLitre: number | null
  margin: number | null
  complete: boolean
  flags: string[] | null
}

export interface ListPagereffueldtoInvoiceQueueLine {
  items: InvoiceQueueLine[] | null
  nextCursor: string | null
  total: number | null
}

export interface ListPagereffueldtoPurchaseOrderResponse {
  items: PurchaseOrderResponse[] | null
  nextCursor: string | null
  total: number | null
}

export interface ListSummaryDtosDispatchSummary {
  month: string | null
  count: number
  reversedCount: number
  litres: number | null
  uniqueRecipients: number
}

export interface ListSummaryDtosReceiptSummary {
  count: number
  reversedCount: number
  litres: number | null
  cost: number | null
}

export interface LoadReturnDtosOutstanding {
  deliveryId: string | null
  customerName: string | null
  vehicleReg: string | null
  driverName: string | null
  loadedLitres: number | null
  declaredReturned: number | null
  confirmedBack: number | null
  outstanding: number | null
  lastAttemptAt: string | null
}

export interface LoadReturnDtosReturnView {
  id: string | null
  deliveryId: string | null
  tankId: string | null
  tankName: string | null
  litres: number | null
  note: string | null
  recordedBy: string | null
  recordedAt: string | null
}

export interface MovementResponse {
  id: string | null
  tankId: string | null
  movementType: string | null
  litresDelta: number | null
  balanceAfter: number | null
  sourceType: string | null
  sourceId: string | null
  reason: string | null
  createdBy: string | null
  createdAt: string | null
}

export interface OrderResponse {
  id: string | null
  orderNumber: string | null
  accountId: string | null
  customerId: string | null
  customerName: string | null
  siteId: string | null
  siteName: string | null
  fuelType: string | null
  litresOrdered: number | null
  pricePerLitre: number | null
  value: number | null
  status: string | null
  requestedDate: string | null
  quoteValidUntil: string | null
  tankId: string | null
  tankName: string | null
  litresDelivered: number | null
  litresScheduled: number | null
  litresRemaining: number | null
  creditOverrideReason: string | null
  cancelReason: string | null
  customerReference: string | null
  notes: string | null
  createdAt: string | null
  deliveries: DeliveryResponse[] | null
}

export interface PlanningResponse {
  date: string | null
  loads: PlanningResponsePlanLoad[] | null
  tankers: PlanningResponseTankerDay[] | null
}

export interface PlanningResponsePlanLoad {
  deliveryId: string | null
  status: string | null
  scheduledAt: string | null
  customerId: string | null
  customerName: string | null
  fuelType: string | null
  litres: number | null
  tankerId: string | null
  tankerRegistration: string | null
  driverEmployeeId: string | null
  driverName: string | null
  allocated: boolean
  windowStart: string | null
  windowEnd: string | null
  failedAttempts: number
  routeId: string | null
  routeSequence: number | null
}

export interface PlanningResponseTankerDay {
  tankerId: string | null
  registration: string | null
  capacity: number | null
  loads: number
  litres: number | null
}

export interface PodDtosPodExceptionView {
  id: string | null
  deliveryId: string | null
  type: string | null
  reason: string | null
  status: string | null
  approvedBy: string | null
  approvedAt: string | null
  usedAt: string | null
  evidenceCount: number
}

export interface PodDtosPodPolicy {
  enforced: boolean
  allowedExceptions: string[] | null
}

export interface PortalDtosAccountSummary {
  accountId: string | null
  customerName: string | null
  paymentTermsDays: number
}

export interface PortalDtosAuthResponse {
  token: string | null
  userId: string | null
  email: string | null
  fullName: string | null
}

export interface PortalDtosDeliveryView {
  id: string | null
  deliveredAt: string | null
  orderNumber: string | null
  siteName: string | null
  fuelType: string | null
  litres: number | null
  pricePerLitre: number | null
  total: number | null
  receiptNumber: string | null
}

export interface PortalDtosGrantResponse {
  id: string | null
  inviteEmail: string | null
  status: string | null
  invitedAt: string | null
  acceptedAt: string | null
  revokedAt: string | null
}

export interface PortalDtosOrderView {
  id: string | null
  orderNumber: string | null
  siteName: string | null
  fuelType: string | null
  litresOrdered: number | null
  pricePerLitre: number | null
  value: number | null
  status: string | null
  requestedDate: string | null
  customerReference: string | null
  litresDelivered: number | null
  litresRemaining: number | null
  createdAt: string | null
}

export interface PortalDtosSiteSummary {
  id: string | null
  name: string | null
}

export interface PosImportDtosAliasView {
  id: string | null
  source: string | null
  alias: string | null
  pumpId: string | null
  pumpName: string | null
  createdAt: string | null
}

export interface PosImportDtosCreatedKey {
  key: PosImportDtosKeyView | null
  apiKey: string | null
}

export interface PosImportDtosImportView {
  id: string | null
  source: string | null
  externalId: string | null
  status: string | null
  receivedAt: string | null
  problems: string[] | null
  shift: PosImportDtosIncomingShift | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
  shiftId: string | null
}

export interface PosImportDtosIncomingReading {
  pumpName: string | null
  openingMeter: number | null
  closingMeter: number | null
  testLitres: number | null
}

export interface PosImportDtosIncomingShift {
  source: string | null
  externalId: string | null
  attendantName: string | null
  openedAt: string | null
  closedAt: string | null
  cash: number | null
  card: number | null
  account: number | null
  other: number | null
  fleetCard: number | null
  notes: string | null
  readings: PosImportDtosIncomingReading[] | null
}

export interface PosImportDtosIngestResult {
  importId: string | null
  status: string | null
  duplicate: boolean
  problems: string[] | null
}

export interface PosImportDtosKeyView {
  id: string | null
  name: string | null
  keyPrefix: string | null
  createdAt: string | null
  lastUsedAt: string | null
  revokedAt: string | null
}

export interface PosImportDtosShiftTransactions {
  transactions: PosImportDtosTransactionView[] | null
  summary: PosImportDtosTransactionSummary | null
}

export interface PosImportDtosTransactionIngestResult {
  shiftExternalId: string | null
  results: PosImportDtosTransactionOutcome[] | null
}

export interface PosImportDtosTransactionOutcome {
  externalId: string | null
  outcome: string | null
  problems: string[] | null
}

export interface PosImportDtosTransactionSummary {
  sales: number
  salesLitres: number | null
  salesAmount: number | null
  refundsAmount: number | null
  voidsAmount: number | null
  netAmount: number | null
  netByTender: Record<string, number> | null
  meterLitres: number | null
  litresDifference: number | null
  notApplied: number
}

export interface PosImportDtosTransactionView {
  id: string | null
  externalId: string | null
  kind: string | null
  originalExternalId: string | null
  pumpLabel: string | null
  litres: number | null
  amount: number | null
  tender: string | null
  occurredAt: string | null
  reason: string | null
  status: string | null
  problems: string[] | null
  adjustmentId: string | null
}

export interface PriceResponse {
  id: string | null
  fuelType: string | null
  accountId: string | null
  customerName: string | null
  pricePerLitre: number | null
  minLitres: number | null
  validFrom: string | null
  validTo: string | null
  note: string | null
  live: boolean
  approvalStatus: string | null
  approvalReason: string | null
  previousPricePerLitre: number | null
  changePct: number | null
  costPerLitreAtEntry: number | null
  marginPct: number | null
}

export interface PurchaseOrderMatchResponse {
  order: PurchaseOrderResponse | null
  receivedValue: number | null
  valueVariance: number | null
  litresVariance: number | null
  receipts: PurchaseOrderMatchResponseLine[] | null
}

export interface PurchaseOrderMatchResponseLine {
  receiptId: string | null
  receivedAt: string | null
  tankId: string | null
  litres: number | null
  pricePerLitre: number | null
  priceVariance: number | null
  totalCost: number | null
  deliveryNote: string | null
  invoiceRef: string | null
  reversed: boolean
  priceDiffers: boolean
}

export interface PurchaseOrderResponse {
  id: string | null
  poNumber: string | null
  supplierId: string | null
  supplierName: string | null
  fuelType: string | null
  litresOrdered: number | null
  litresReceived: number | null
  litresOutstanding: number | null
  pricePerLitre: number | null
  orderValue: number | null
  status: string | null
  expectedDate: string | null
  overdue: boolean
  cancelReason: string | null
  closeReason: string | null
  notes: string | null
  approvalNote: string | null
}

export interface PushDtosOfflinePolicy {
  maxAgeHours: number
  clockSkewMinutes: number
}

export interface PushDtosOverduePolicy {
  graceMinutes: number
  escalationMinutes: number
}

export interface ReceiptResponse {
  id: string | null
  tankId: string | null
  supplierId: string | null
  litresReceived: number | null
  pricePerLitre: number | null
  totalCost: number | null
  receivedAt: string | null
  deliveryNote: string | null
  invoiceRef: string | null
  levelBefore: number | null
  levelAfter: number | null
  createdAt: string | null
  reversedAt: string | null
  reversalReason: string | null
  freightAmount: number | null
  freightNote: string | null
  landedPricePerLitre: number | null
}

export interface ReorderSuggestionResponse {
  tankId: string | null
  tankName: string | null
  capacityLitres: number | null
  currentLitres: number | null
  suggestedLitres: number | null
  lastSupplierId: string | null
  lastSupplierName: string | null
  lastPricePerLitre: number | null
}

export interface RequisitionDtosRequisitionView {
  id: string | null
  reqNumber: string | null
  status: string | null
  fuelType: string | null
  litres: number | null
  tankId: string | null
  supplierId: string | null
  supplierName: string | null
  estimatedPrice: number | null
  estimatedValue: number | null
  neededBy: string | null
  reason: string | null
  requestedBy: string | null
  approvalNote: string | null
  purchaseOrderId: string | null
  purchaseOrderNumber: string | null
  cancelReason: string | null
  createdAt: string | null
}

export interface ReservationResponse {
  id: string | null
  tankId: string | null
  litres: number | null
  customerId: string | null
  referenceType: string | null
  referenceId: string | null
  status: string | null
  expiresAt: string | null
  note: string | null
  createdAt: string | null
  closedAt: string | null
}

export interface ResolvedPriceResponse {
  pricePerLitre: number | null
  source: string | null
  priceId: string | null
  minLitres: number | null
}

export interface RouteCostAllocationDtosAllocationReport {
  from: string | null
  to: string | null
  method: RouteCostAllocationDtosMethod | null
  routesAllocated: number
  routesSkipped: number
  fallbackRoutes: number
  allocatedTotal: number | null
  customers: RouteCostAllocationDtosCustomerShare[] | null
}

export interface RouteCostAllocationDtosCustomerShare {
  customerId: string | null
  customerName: string | null
  routes: number
  stops: number
  litres: number | null
  allocated: number | null
  costPerLitre: number | null
}

export type RouteCostAllocationDtosMethod = "LITRES" | "STOPS" | "DISTANCE"

export interface RouteCostDtosCostEntryView {
  id: string | null
  routeId: string | null
  category: string | null
  amount: number | null
  quantity: number | null
  unit: string | null
  note: string | null
  status: string | null
  voidReason: string | null
  recordedBy: string | null
  recordedAt: string | null
}

export interface RouteCostDtosRollup {
  key: string | null
  label: string | null
  routes: number
  reconciledRoutes: number
  litres: number | null
  estimate: number | null
  comparableActual: number | null
  variance: number | null
  actualTotal: number | null
  actualCostPerLitre: number | null
}

export interface RouteCostDtosRouteCostReport {
  from: string | null
  to: string | null
  ratesSet: boolean
  unreconciledRoutes: number
  routes: RouteCostDtosRouteCostRow[] | null
  byTanker: RouteCostDtosRollup[] | null
  byDepot: RouteCostDtosRollup[] | null
}

export interface RouteCostDtosRouteCostRow {
  routeId: string | null
  routeDate: string | null
  label: string | null
  tankerRegistration: string | null
  driverName: string | null
  state: string | null
  stops: number
  deliveredCount: number
  litresDelivered: number | null
  estimateVehicle: number | null
  estimateDriver: number | null
  estimateTotal: number | null
  actualVehicle: number | null
  actualDriver: number | null
  actualTolls: number | null
  actualOther: number | null
  actualTotal: number | null
  variance: number | null
  variancePct: number | null
  actualCostPerLitre: number | null
  reconciled: boolean
  flags: string[] | null
}

export interface RouteDtosRouteView {
  id: string | null
  routeDate: string | null
  label: string | null
  status: string | null
  state: string | null
  tankerId: string | null
  tankerRegistration: string | null
  driverEmployeeId: string | null
  driverName: string | null
  capacityLitres: number | null
  plannedLitres: number | null
  stopCount: number
  deliveredCount: number
  cancelReason: string | null
  stops: RouteDtosStopView[] | null
}

export interface RouteDtosStopView {
  deliveryId: string | null
  sequence: number
  customerId: string | null
  customerName: string | null
  fuelType: string | null
  litres: number | null
  status: string | null
  scheduledAt: string | null
  windowStart: string | null
  windowEnd: string | null
  failedAttempts: number
}

export interface RouteDtosSuggestedOrder {
  routeId: string | null
  method: string | null
  changed: boolean
  currentKm: number | null
  suggestedKm: number | null
  savingKm: number | null
  stops: RouteDtosSuggestedStop[] | null
  sitesWithoutPoint: string[] | null
  note: string | null
}

export interface RouteDtosSuggestedStop {
  deliveryId: string | null
  sequence: number
  previousSequence: number
  customerName: string | null
  status: string | null
  movable: boolean
  moved: boolean
  windowStart: string | null
  windowEnd: string | null
  hasPoint: boolean
}

export interface ScopeDtosMyScope {
  restricted: boolean
  divisions: string[] | null
  depotIds: string[] | null
}

export interface ScopeDtosUserScope {
  userId: string | null
  divisions: string[] | null
  depotIds: string[] | null
}

export interface ShiftControlDtosAutoAcceptLogView {
  id: string | null
  shiftId: string | null
  shiftNumber: string | null
  attendantName: string | null
  varianceAmount: number | null
  toleranceApplied: number | null
  actor: string | null
  acceptedAt: string | null
}

export interface ShiftControlDtosControls {
  overrides: ShiftControlDtosOverrideView[] | null
  policy: ShiftControlDtosPolicy | null
}

export interface ShiftControlDtosOverrideView {
  scope: string | null
  key: string | null
  label: string | null
  amount: number | null
}

export interface ShiftControlDtosPolicy {
  repeatCount: number | null
  repeatDays: number | null
}

export interface StayDtosBayView {
  id: string | null
  name: string | null
  active: boolean
}

export interface StayDtosCapacityView {
  from: string | null
  bays: number | null
  nights: StayDtosNightView[] | null
  overstays: StayDtosOverstayView[] | null
}

export interface StayDtosNightView {
  date: string | null
  used: number
  arrivals: number
  departures: number
  free: number | null
}

export interface StayDtosOccupancy {
  date: string | null
  inYard: number
  arrivals: number
  departures: number
  bays: number | null
  free: number | null
}

export interface StayDtosOverstayView {
  id: string | null
  vehicleRegistration: string | null
  plannedDeparture: string | null
  daysOver: number
}

export interface StayDtosSettingsView {
  nightlyRate: number | null
  bays: number | null
}

export interface StayDtosStayView {
  id: string | null
  vehicleRegistration: string | null
  driverName: string | null
  driverPhone: string | null
  arrivalDate: string | null
  departureDate: string | null
  actualDepartureDate: string | null
  status: string | null
  ratePerNight: number | null
  nights: number
  amount: number | null
  note: string | null
  cancelledReason: string | null
  overstaying: boolean
  checkedInAt: string | null
  checkedOutAt: string | null
  accountId: string | null
  invoiceState: string | null
  invoiceNumber: string | null
  invoiceError: string | null
  bayId: string | null
  fleetVehicleId: string | null
}

export interface StayRequestDtosPortalAvailability {
  nightlyRate: number | null
  open: boolean
  nights: StayRequestDtosPortalNight[] | null
}

export interface StayRequestDtosPortalNight {
  date: string | null
  freeBays: number | null
}

export interface StayRequestDtosPortalStayRequestView {
  id: string | null
  vehicleRegistration: string | null
  driverName: string | null
  driverPhone: string | null
  arrivalDate: string | null
  departureDate: string | null
  nights: number
  status: string | null
  note: string | null
  decisionNote: string | null
  createdAt: string | null
}

export interface StayRequestDtosPortalStayView {
  id: string | null
  vehicleRegistration: string | null
  driverName: string | null
  arrivalDate: string | null
  departureDate: string | null
  nights: number
  status: string | null
  ratePerNight: number | null
  amount: number | null
  invoiceNumber: string | null
}

export interface StayRequestDtosStaffStayRequestView {
  id: string | null
  accountId: string | null
  customerName: string | null
  requestedByEmail: string | null
  vehicleRegistration: string | null
  driverName: string | null
  driverPhone: string | null
  arrivalDate: string | null
  departureDate: string | null
  nights: number
  status: string | null
  note: string | null
  decisionNote: string | null
  stayId: string | null
  createdAt: string | null
  decidedAt: string | null
}

export interface SupplierBankDtosBankAccountView {
  id: string | null
  supplierId: string | null
  accountHolder: string | null
  bankName: string | null
  branchCode: string | null
  accountNumberMasked: string | null
  accountType: string | null
  status: string | null
  reason: string | null
  proposedBy: string | null
  proposedAt: string | null
  decidedBy: string | null
  decidedAt: string | null
  decisionNote: string | null
}

export interface SupplierBankDtosRevealedAccount {
  id: string | null
  accountNumber: string | null
}

export interface SupplierInvoiceDtosInvoiceResponse {
  id: string | null
  supplierId: string | null
  supplierName: string | null
  purchaseOrderId: string | null
  poNumber: string | null
  invoiceNumber: string | null
  invoiceDate: string | null
  dueDate: string | null
  litres: number | null
  pricePerLitre: number | null
  otherCharges: number | null
  vatAmount: number | null
  totalAmount: number | null
  status: string | null
  matchStatus: string | null
  decisionReason: string | null
  notes: string | null
  capturedAt: string | null
  decidedAt: string | null
  litresReceived: number | null
  receiptValue: number | null
  litresVariance: number | null
  goodsValue: number | null
  valueVariance: number | null
  priceVsPo: number | null
  issues: string[] | null
  receipts: SupplierInvoiceDtosReceiptLine[] | null
  apBillId: string | null
  apHandedOffAt: string | null
}

export interface SupplierInvoiceDtosReceiptLine {
  receiptId: string | null
  receivedAt: string | null
  litres: number | null
  pricePerLitre: number | null
  totalCost: number | null
  deliveryNote: string | null
  reversed: boolean
}

export interface SupplierResponse {
  id: string | null
  name: string | null
  contactName: string | null
  contactPhone: string | null
  contactEmail: string | null
  accountNumber: string | null
  createdAt: string | null
  approvalStatus: string | null
  statusReason: string | null
}

export interface TabDtosLineView {
  id: string | null
  offeringId: string | null
  description: string | null
  quantity: number | null
  unitPrice: number | null
  amount: number | null
}

export interface TabDtosMethodTakings {
  method: string | null
  tabs: number
  exVat: number | null
}

export interface TabDtosTabView {
  id: string | null
  vehicleRegistration: string | null
  driverName: string | null
  accountId: string | null
  status: string | null
  paymentMethod: string | null
  openedAt: string | null
  settledAt: string | null
  voidReason: string | null
  invoiceState: string | null
  invoiceNumber: string | null
  invoiceError: string | null
  lines: TabDtosLineView[] | null
  total: number | null
  fleetVehicleId: string | null
}

export interface TabDtosTakingsDay {
  date: string | null
  takings: TabDtosMethodTakings[] | null
  takingsExVat: number | null
  chargedTabs: number
  chargedExVat: number | null
}

export interface TabDtosTakingsReport {
  from: string | null
  to: string | null
  timezone: string | null
  days: TabDtosTakingsDay[] | null
  totals: TabDtosMethodTakings[] | null
  takingsExVat: number | null
  chargedTabs: number
  chargedExVat: number | null
}

export interface TabDtosVatInfo {
  registered: boolean
  ratePercent: number | null
}

export interface TankResponse {
  id: string | null
  name: string | null
  fuelType: string | null
  capacityLitres: number | null
  currentLitres: number | null
  fillPercentage: number | null
  low: boolean
  location: string | null
  createdAt: string | null
  lowThresholdPct: number | null
}

export interface TankUtilizationForecastResponse {
  tankId: string | null
  tankName: string | null
  avgDailyLitres: number | null
  daysUntilEmpty: number | null
  projectedEmptyDate: string | null
  lookbackDays: number
  hasSufficientData: boolean
}

export interface TankerResponse {
  id: string | null
  registration: string | null
  name: string | null
  active: boolean
  totalCapacity: number | null
  compartments: TankerResponseCompartmentResponse[] | null
  openLoads: number
  fleetVehicleId: string | null
  fleetVehicleLabel: string | null
  fleetSuggestionId: string | null
  fleetSuggestionLabel: string | null
}

export interface TankerResponseCompartmentResponse {
  id: string | null
  number: number
  capacityLitres: number | null
}

export interface TransferResponse {
  id: string | null
  fromTankId: string | null
  toTankId: string | null
  litres: number | null
  reason: string | null
  createdAt: string | null
  reversedAt: string | null
}

export interface TruckStopDtosOfferingResponse {
  id: string | null
  bookingsServiceId: string | null
  serviceName: string | null
  kind: string | null
  depotId: string | null
  active: boolean
  durationMinutes: number
  price: number | null
  resources: TruckStopDtosResource[] | null
  serviceMissing: boolean
}

export interface TruckStopDtosReservationResponse {
  id: string | null
  offeringId: string | null
  kind: string | null
  serviceName: string | null
  bookingId: string | null
  bookingNumber: string | null
  vehicleRegistration: string | null
  driverName: string | null
  driverPhone: string | null
  resourceName: string | null
  date: string | null
  start: string | null
  end: string | null
  status: string | null
  price: number | null
}

export interface TruckStopDtosResource {
  id: string | null
  name: string | null
}

export interface TruckStopDtosServiceOption {
  id: string | null
  name: string | null
  durationMinutes: number
  price: number | null
}

export interface TruckStopDtosSlot {
  start: string | null
  end: string | null
  label: string | null
}
