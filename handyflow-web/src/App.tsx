import { BrowserRouter, Routes, Route, Navigate, useLocation } from "react-router-dom"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ThemeProvider } from "./theme/ThemeProvider"
import { billingRoutes }                from "./pages/billing/routes"
import { useAuthStore }                 from "./store/auth.store"
import { usePortalAuthStore }           from "./store/portalAuth.store"
import { FuelDetailRedirect } from "./pages/fuel/FuelDetailRedirect"
import VideoDockProvider                from './pages/clinic/VideoDockProvider'
import { useEffect } from "react"
import { lazyPage } from './lib/lazyPage'
import { ErrorBoundary, Part } from './components/ui/ErrorBoundary'
import { AskHost } from './components/ui/ConfirmDialog'
import { Toaster } from './components/ui/Toaster'
import { isSupportTab, SUPPORT_PATH } from './store/supportView'
import { prepareForOffline } from './lib/offlineParts'
import { SessionExpiryModal } from "./components/SessionExpiryModal"

const LoginPage = lazyPage(() => import('./pages/auth/LoginPage'), 'LoginPage')
const RegisterPage = lazyPage(() => import('./pages/auth/RegisterPage'), 'RegisterPage')
const SupportViewPage = lazyPage(() => import('./pages/support-view/SupportViewPage'), 'SupportViewPage')
const PrivacyPage = lazyPage(() => import('./pages/privacy/PrivacyPage'), 'PrivacyPage')
const LegalPage = lazyPage(() => import('./pages/legal/LegalPage'), 'LegalPage')
const MeasurePage = lazyPage(() => import('./pages/measures/MeasurePage'), 'MeasurePage')
const ReportsPage = lazyPage(() => import('./pages/measures/ReportsPage'), 'ReportsPage')
const DashboardPage = lazyPage(() => import('./pages/dashboard/DashboardPage'), 'DashboardPage')
const CrmPage = lazyPage(() => import('./pages/customers/CrmPage'), 'CrmPage')
const CustomerRecordPage = lazyPage(() => import('./pages/customers/CustomerRecordPage'), 'default')
const QuotesListPage = lazyPage(() => import('./pages/invoicing/QuotesListPage'), 'default')
const InvoicesListPage = lazyPage(() => import('./pages/invoicing/InvoicesListPage'), 'default')
const InvoiceDetailPage = lazyPage(() => import('./pages/invoicing/InvoiceDetailPage'), 'default')
const RecurringListPage = lazyPage(() => import('./pages/invoicing/RecurringListPage'), 'default')
const RecurringDetailPage = lazyPage(() => import('./pages/invoicing/RecurringDetailPage'), 'default')
const RetainersListPage = lazyPage(() => import('./pages/invoicing/RetainersListPage'), 'default')
const CreditNotesListPage = lazyPage(() => import('./pages/invoicing/CreditNotesListPage'), 'default')
const ReceiptsListPage = lazyPage(() => import('./pages/invoicing/ReceiptsListPage'), 'default')
const DebtorsPage = lazyPage(() => import('./pages/invoicing/DebtorsPage'), 'default')
const SalesReportPage = lazyPage(() => import('./pages/invoicing/SalesReportPage'), 'default')
const CustomerAccountPage = lazyPage(() => import('./pages/invoicing/CustomerAccountPage'), 'default')
const CreateQuotePage = lazyPage(() => import('./pages/invoicing/CreateQuotePage'), 'CreateQuotePage')
const CreateInvoicePage = lazyPage(() => import('./pages/invoicing/CreateQuotePage'), 'CreateInvoicePage')
const EditInvoicePage = lazyPage(() => import('./pages/invoicing/CreateQuotePage'), 'EditInvoicePage')
const EditQuotePage = lazyPage(() => import('./pages/invoicing/CreateQuotePage'), 'EditQuotePage')
const QuoteDetailPage = lazyPage(() => import('./pages/quotes/QuoteDetailPage'), 'QuoteDetailPage')
const PublicQuotePage = lazyPage(() => import('./pages/quotes-public/PublicQuotePage'), 'PublicQuotePage')
const CataloguePage = lazyPage(() => import('./pages/catalogue/CataloguePage'), 'CataloguePage')
const SecurityPage = lazyPage(() => import('./pages/security/SecurityPage'), 'SecurityPage')
const GuardProfilePage = lazyPage(() => import('./pages/security/GuardProfilePage'), 'default')
const ComplaintDetailPage = lazyPage(() => import('./pages/security/ComplaintDetailPage'), 'default')
const IncidentDetailPage = lazyPage(() => import('./pages/security/IncidentDetailPage'), 'default')
const SiteDetailPage = lazyPage(() => import('./pages/security/SiteDetailPage'), 'default')
const PatrolDetailPage = lazyPage(() => import('./pages/security/PatrolDetailPage'), 'default')
const AppShell = lazyPage(() => import('./components/shell/AppShell'), 'AppShell')
// NEW: closes "not added to App.tsx, redirects to saas".
const FuelPage = lazyPage(() => import('./pages/fuel/FuelPage'), 'FuelPage')
const FacilitiesPage = lazyPage(() => import('./pages/facilities/FacilitiesPage'), 'FacilitiesPage')
const FmPage = lazyPage(() => import('./pages/facilitiesmanagement/FmPage'), 'FmPage')
const InternalAuditPage = lazyPage(() => import('./pages/internal-audit/InternalAuditPage'), 'default')
const ExternalAuditPage = lazyPage(() => import('./pages/external-audit/ExternalAuditPage'), 'default')
const AuditorPracticePage = lazyPage(() => import('./pages/auditor-practice/AuditorPracticePage'), 'default')
const AuditPracticeRedirect = lazyPage(() => import('./pages/auditor-practice/AuditorPracticePage'), 'AuditPracticeRedirect')
const PropertyPage = lazyPage(() => import('./pages/property/PropertyPage'), 'PropertyPage')
const FleetPage = lazyPage(() => import('./pages/fleet/FleetPage'), 'FleetPage')
const VehicleProfilePage = lazyPage(() => import('./pages/fleet/VehicleProfilePage'), 'default')
const SettingsPage = lazyPage(() => import('./pages/settings/SettingsPage'), 'SettingsPage')
const PeopleImportPage = lazyPage(() => import('./pages/settings/PeopleImportPage'), 'PeopleImportPage')
const AccountingPage = lazyPage(() => import('./pages/accounting/AccountingPage'), 'AccountingPage')
const BookkeepingPage = lazyPage(() => import('./pages/bookkeeping/BookkeepingPage'), 'BookkeepingPage')
const BkPortalLoginPage = lazyPage(() => import('./pages/bookkeeping-portal/BkPortalLoginPage'), 'BkPortalLoginPage')
const BkPortalAcceptInvitePage = lazyPage(() => import('./pages/bookkeeping-portal/BkPortalAcceptInvitePage'), 'BkPortalAcceptInvitePage')
const BkPortalHomePage = lazyPage(() => import('./pages/bookkeeping-portal/BkPortalHomePage'), 'BkPortalHomePage')
const LpPortalLoginPage = lazyPage(() => import('./pages/legal-portal/LpPortalLoginPage'), 'LpPortalLoginPage')
const LpPortalAcceptInvitePage = lazyPage(() => import('./pages/legal-portal/LpPortalAcceptInvitePage'), 'LpPortalAcceptInvitePage')
const LpPortalHomePage = lazyPage(() => import('./pages/legal-portal/LpPortalHomePage'), 'LpPortalHomePage')
const FmPortalLoginPage = lazyPage(() => import('./pages/fm-portal/FmPortalLoginPage'), 'FmPortalLoginPage')
const FmPortalAcceptInvitePage = lazyPage(() => import('./pages/fm-portal/FmPortalAcceptInvitePage'), 'FmPortalAcceptInvitePage')
const FmPortalHomePage = lazyPage(() => import('./pages/fm-portal/FmPortalHomePage'), 'FmPortalHomePage')
const CsPortalLoginPage = lazyPage(() => import('./pages/cs-portal/CsPortalLoginPage'), 'CsPortalLoginPage')
const CsPortalForgotPasswordPage = lazyPage(() => import('./pages/cs-portal/CsPortalResetPages'), 'CsPortalForgotPasswordPage')
const CsPortalResetPasswordPage = lazyPage(() => import('./pages/cs-portal/CsPortalResetPages'), 'CsPortalResetPasswordPage')
const CsPortalAcceptInvitePage = lazyPage(() => import('./pages/cs-portal/CsPortalAcceptInvitePage'), 'CsPortalAcceptInvitePage')
const CsPortalHomePage = lazyPage(() => import('./pages/cs-portal/CsPortalHomePage'), 'CsPortalHomePage')
const InsurancePage = lazyPage(() => import('./pages/insurance/InsurancePage'), 'InsurancePage')
const PolicyRedirect = lazyPage(() => import('./pages/insurance/InsurancePage'), 'PolicyRedirect')
const BrokerPortalPage = lazyPage(() => import('./pages/insurance/BrokerPortalPage'), 'BrokerPortalPage')
const BrokerageClientPortalPage = lazyPage(() => import('./pages/insurance/BrokerageClientPortalPage'), 'BrokerageClientPortalPage')
const LegalPracticePage = lazyPage(() => import('./pages/legalpractice/LegalPracticePage'), 'LegalPracticePage')
const InsuranceBrokeragePage = lazyPage(() => import('./pages/insurance-brokerage/InsuranceBrokeragePage'), 'InsuranceBrokeragePage')
const BookingsPage = lazyPage(() => import('./pages/bookings/BookingsPage'), 'BookingsPage')
const HrPage = lazyPage(() => import('./pages/hr/HrPage'), 'HrPage')
const EmployeeRegistrationPage = lazyPage(() => import('./pages/hr/EmployeeRegistrationPage'), 'default')
const ClinicPage = lazyPage(() => import('./pages/clinic/ClinicPage'), 'ClinicPage')
const ConsultationWorkspacePage = lazyPage(() => import('./pages/clinic/ConsultationWorkspacePage'), 'default')
const EventsPage = lazyPage(() => import('./pages/events/EventsPage'), 'EventsPage')
const ContractingPage = lazyPage(() => import('./pages/contracting/ContractingPage'), 'default')
const SigningPage = lazyPage(() => import('./pages/contracting/SigningPage'), 'default')
const PropertySignPage = lazyPage(() => import('./pages/property/PropertySignPage'), 'default')
const ListingApplyPage = lazyPage(() => import('./pages/property-public/ListingApplyPage'), 'default')
const ContractorJobPage = lazyPage(() => import('./pages/property-public/ContractorJobPage'), 'default')
const TrustAuditPage = lazyPage(() => import('./pages/property-public/TrustAuditPage'), 'default')
const OwnerPortalLoginPage = lazyPage(() => import('./pages/property-owner/OwnerPortalPages'), 'OwnerPortalLoginPage')
const OwnerPortalAcceptPage = lazyPage(() => import('./pages/property-owner/OwnerPortalPages'), 'OwnerPortalAcceptPage')
const OwnerPortalHomePage = lazyPage(() => import('./pages/property-owner/OwnerPortalPages'), 'OwnerPortalHomePage')
const InterviewReplyPage = lazyPage(() => import('./pages/recruitment-agency-portal/InterviewReplyPage'), 'default')
const ConfirmationAnswerPage = lazyPage(() => import('./pages/confirmation-public/ConfirmationAnswerPage'), 'default')
const NegotiationPage = lazyPage(() => import('./pages/contracting/NegotiationPage'), 'default')
const VerifyContractPage = lazyPage(() => import('./pages/contracting/VerifyContractPage'), 'default')
const ExpensesPage = lazyPage(() => import('./pages/expenses/ExpensesPage'), 'ExpensesPage')
const AcceptInvitePage = lazyPage(() => import('./pages/auth/AcceptInvitePage'), 'AcceptInvitePage')
const CreativePage = lazyPage(() => import('./pages/creative/CreativePage'), 'CreativePage')
const DeskPage = lazyPage(() => import('./pages/desk/DeskPage'), 'DeskPage')
const DeskPortalSubmitPage = lazyPage(() => import('./pages/desk/DeskPortalSubmitPage'), 'DeskPortalSubmitPage')
const DeskPortalTrackPage = lazyPage(() => import('./pages/desk/DeskPortalTrackPage'), 'DeskPortalTrackPage')
const DeskPortalCataloguePage = lazyPage(() => import('./pages/desk/DeskPortalCataloguePage'), 'DeskPortalCataloguePage')
const DeskPortalKbPage = lazyPage(() => import('./pages/desk/DeskPortalKbPage'), 'DeskPortalKbPage')
const DeskPortalKbArticlePage = lazyPage(() => import('./pages/desk/DeskPortalKbPage'), 'DeskPortalKbArticlePage')
const TasksPage = lazyPage(() => import('./pages/tasks/TasksPage'), 'TasksPage')
const MarketingPage = lazyPage(() => import('./pages/marketing/MarketingPage'), 'MarketingPage')
const UnsubscribePage = lazyPage(() => import('./pages/marketing/UnsubscribePage'), 'default')
const SubscribePage = lazyPage(() => import('./pages/marketing/PublicMarketingPages'), 'SubscribePage')
const ConfirmPage = lazyPage(() => import('./pages/marketing/PublicMarketingPages'), 'ConfirmPage')
const PreferencesPage = lazyPage(() => import('./pages/marketing/PublicMarketingPages'), 'PreferencesPage')
const RecruiterPage = lazyPage(() => import('./pages/recruiter/RecruiterPage'), 'RecruiterPage')
const PosPage = lazyPage(() => import('./pages/pos/PosPage'), 'PosPage')
const AccountantPage = lazyPage(() => import('./pages/accountant/AccountantPage'), 'AccountantPage')
// NEW: closes "not added to App.tsx, redirects to saas" — the invite
// email's link (/accountant/portal/auth/accept-invite) was already
// hardcoded server-side; these are the pages it was always meant to
// point at.
const PortalLoginPage = lazyPage(() => import('./pages/accountant-portal/PortalLoginPage'), 'PortalLoginPage')
const PortalAcceptInvitePage = lazyPage(() => import('./pages/accountant-portal/PortalAcceptInvitePage'), 'PortalAcceptInvitePage')
const PortalForgotPasswordPage = lazyPage(() => import('./pages/accountant-portal/PortalPasswordPages'), 'PortalForgotPasswordPage')
const PortalResetPasswordPage = lazyPage(() => import('./pages/accountant-portal/PortalPasswordPages'), 'PortalResetPasswordPage')
const PortalHomePage = lazyPage(() => import('./pages/accountant-portal/PortalHomePage'), 'PortalHomePage')
const PortalClientDetailPage = lazyPage(() => import('./pages/accountant-portal/PortalClientDetailPage'), 'PortalClientDetailPage')
const CreativeApprovePage = lazyPage(() => import('./pages/creative/CreativeApprovePage'), 'CreativeApprovePage')
const PublicBookingPage = lazyPage(() => import('./pages/bookings-public/PublicBookingPage'), 'PublicBookingPage')
const PublicBookingManagePage = lazyPage(() => import('./pages/bookings-public/PublicBookingManagePage'), 'PublicBookingManagePage')
const CreativeDeliveryPage = lazyPage(() => import('./pages/creative/CreativeDeliveryPage'), 'CreativeDeliveryPage')
const CreativePortalPage = lazyPage(() => import('./pages/creative/CreativePortalPage'), 'CreativePortalPage')
const AccountsPayablePage = lazyPage(() => import('./pages/ap/AccountsPayablePage'), 'AccountsPayablePage')
const ProfilePage = lazyPage(() => import('./pages/settings/ProfilePage'), 'ProfilePage')
const CreateRecurringSchedulePage = lazyPage(() => import('./pages/invoicing/CreateRecurringSchedulePage'), 'CreateRecurringSchedulePage')
const CreateRetainerPage = lazyPage(() => import('./pages/invoicing/CreateRetainerPage'), 'CreateRetainerPage')
const SupplyChainPage = lazyPage(() => import('./pages/supply-chain/SupplyChainPage'), 'SupplyChainPage')

// ── Payroll Bureau module ─────────────────────────────────────────────────────
const BureauApp = lazyPage(() => import('./pages/payroll-bureau/BureauApp'), 'BureauApp')
const PayrollBureauPortalLoginPage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalLoginPage'), 'PayrollBureauPortalLoginPage')
const PayrollBureauPortalAcceptInvitePage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalAcceptInvitePage'), 'PayrollBureauPortalAcceptInvitePage')
const PayrollBureauPortalEmployeeAcceptInvitePage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalEmployeeAcceptInvitePage'), 'PayrollBureauPortalEmployeeAcceptInvitePage')
const PayrollBureauPortalEmployeePage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalEmployeePage'), 'PayrollBureauPortalEmployeePage')
const PayrollBureauPortalHomePage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalHomePage'), 'PayrollBureauPortalHomePage')
const PayrollBureauPortalClientDetailPage = lazyPage(() => import('./pages/payroll-bureau-portal/PayrollBureauPortalClientDetailPage'), 'PayrollBureauPortalClientDetailPage')

// ── Projects module ────────────────────────────────────────────────────────────
const ProjectsPage = lazyPage(() => import('./pages/projects/ProjectsPage'), 'ProjectsPage')
const ClientPortalPage = lazyPage(() => import('./pages/projects/ClientPortalPage'), 'ClientPortalPage')
const SecuritySitePortalPage = lazyPage(() => import('./pages/security/ClientPortalPage'), 'default')
const ClientPortalLoginPage = lazyPage(() => import('./pages/projects/client-portal/ClientPortalLoginPage'), 'ClientPortalLoginPage')
const ClientPortalAcceptInvitePage = lazyPage(() => import('./pages/projects/client-portal/ClientPortalAcceptInvitePage'), 'ClientPortalAcceptInvitePage')
const ClientPortalHomePage = lazyPage(() => import('./pages/projects/client-portal/ClientPortalHomePage'), 'ClientPortalHomePage')
const ClientPortalProjectPage = lazyPage(() => import('./pages/projects/client-portal/ClientPortalProjectPage'), 'ClientPortalProjectPage')
const RecipientTransmittalPage = lazyPage(() => import('./pages/projects/RecipientTransmittalPage'), 'RecipientTransmittalPage')
const CollaboratorWorkspacePage = lazyPage(() => import('./pages/projects/CollaboratorWorkspacePage'), 'CollaboratorWorkspacePage')
const EarthMovingPage = lazyPage(() => import('./pages/earthmoving/EarthMovingPage'), 'EarthMovingPage')
const ForgotPasswordPage = lazyPage(() => import('./pages/auth/ForgotPasswordPage'), 'ForgotPasswordPage')
const ResetPasswordPage = lazyPage(() => import('./pages/auth/ResetPasswordPage'), 'ResetPasswordPage')
const VerifyEmailPage = lazyPage(() => import('./pages/auth/VerifyEmailPage'), 'VerifyEmailPage')
const VerifyDocumentPage = lazyPage(() => import('./pages/auth/VerifyDocumentPage'), 'VerifyDocumentPage')
const AccountLockedPage = lazyPage(() => import('./pages/auth/AccountLockedPage'), 'AccountLockedPage')
const CareersListPage = lazyPage(() => import('./pages/careers/CareersListPage'), 'CareersListPage')
const JobApplyPage = lazyPage(() => import('./pages/careers/JobApplyPage'), 'JobApplyPage')
const CreateVariableHoursContractPage = lazyPage(() => import('./pages/invoicing/CreateVariableHoursContractPage'), 'CreateVariableHoursContractPage')
const BookingAgencyPage = lazyPage(() => import('./pages/booking-agency/BookingAgencyPage'), 'BookingAgencyPage')
const RecruitmentAgencyPortalAcceptInvitePage = lazyPage(() => import('./pages/recruitment-agency-portal/RecruitmentAgencyPortalAcceptInvitePage'), 'RecruitmentAgencyPortalAcceptInvitePage')
const RecruitmentAgencyPortalClientDetailPage = lazyPage(() => import('./pages/recruitment-agency-portal/RecruitmentAgencyPortalClientDetailPage'), 'RecruitmentAgencyPortalClientDetailPage')
const RecruitmentAgencyPortalHomePage = lazyPage(() => import('./pages/recruitment-agency-portal/RecruitmentAgencyPortalHomePage'), 'RecruitmentAgencyPortalHomePage')
const RecruitmentAgencyPortalLoginPage = lazyPage(() => import('./pages/recruitment-agency-portal/RecruitmentAgencyPortalLoginPage'), 'RecruitmentAgencyPortalLoginPage')
const CandidatePortalAcceptInvitePage = lazyPage(() => import('./pages/recruitment-agency-portal/CandidatePortal'), 'CandidatePortalAcceptInvitePage')
const CandidatePortalHomePage = lazyPage(() => import('./pages/recruitment-agency-portal/CandidatePortal'), 'CandidatePortalHomePage')
const CandidatePortalLoginPage = lazyPage(() => import('./pages/recruitment-agency-portal/CandidatePortal'), 'CandidatePortalLoginPage')
const RecruitmentAgencyPage = lazyPage(() => import('./pages/recruitment-agency/RecruitmentAgencyShell'), 'RecruitmentAgencyPage')
const BookingAgencyPortalAcceptInvitePage = lazyPage(() => import('./pages/booking-agency-portal/BookingAgencyPortalAcceptInvitePage'), 'BookingAgencyPortalAcceptInvitePage')
const BookingAgencyPortalClientDetailPage = lazyPage(() => import('./pages/booking-agency-portal/BookingAgencyPortalClientDetailPage'), 'BookingAgencyPortalClientDetailPage')
const BookingAgencyPortalHomePage = lazyPage(() => import('./pages/booking-agency-portal/BookingAgencyPortalHomePage'), 'BookingAgencyPortalHomePage')
const BookingAgencyPortalLoginPage = lazyPage(() => import('./pages/booking-agency-portal/BookingAgencyPortalLoginPage'), 'BookingAgencyPortalLoginPage')
// NEW: the shared "needs attention" board — Stage 1 of the Financial
// Control & Assurance plan. Cross-module, tenant-wide, not scoped to
// any one module the way most routes below are — lives inside
// AppShell like every other staff page (needs the nav bar and
// ProtectedRoute), but isn't itself a subscribable module.
const ControlExceptionsPage = lazyPage(() => import('./pages/control-exceptions/ControlExceptionsPage'), 'ControlExceptionsPage')
const SoleApproverReportPage = lazyPage(() => import('./pages/audit-trail/SoleApproverReportPage'), 'SoleApproverReportPage')
// NEW: Stage 3 — external auditor portal. Same four-page shape as
// every other portal (login, accept-invite, home, detail), but
// tenant-scoped rather than client-scoped — see AuditorAccessGrant's
// own Javadoc for why.
const AuditorPortalLoginPage = lazyPage(() => import('./pages/auditor-portal/AuditorPortalLoginPage'), 'AuditorPortalLoginPage')
const AuditorPortalAcceptInvitePage = lazyPage(() => import('./pages/auditor-portal/AuditorPortalAcceptInvitePage'), 'AuditorPortalAcceptInvitePage')
const AuditorPortalHomePage = lazyPage(() => import('./pages/auditor-portal/AuditorPortalHomePage'), 'AuditorPortalHomePage')
const AuditorPortalTenantDetailPage = lazyPage(() => import('./pages/auditor-portal/AuditorPortalTenantDetailPage'), 'AuditorPortalTenantDetailPage')
const LegalCompliancePage = lazyPage(() => import('./pages/legalcompliance/LegalCompliancePage'), 'LegalCompliancePage')
const CompliancePage = lazyPage(() => import('./pages/compliancetender/CompliancePage'), 'default')
const TenderDetailPage = lazyPage(() => import('./pages/compliancetender/TenderDetailPage'), 'default')
const TenderPackagePage = lazyPage(() => import('./pages/compliancetender/TenderPackagePage'), 'default')
const TenderPricingPage = lazyPage(() => import('./pages/compliancetender/TenderPricingPage'), 'default')
const ClientTenderPricingPage = lazyPage(() => import('./pages/compliancetender/TenderPricingPage'), 'ClientTenderPricingPage')
const ComplianceServicesPage = lazyPage(() => import('./pages/complianceservices/ComplianceServicesPage'), 'default')
const ClientDetailPage = lazyPage(() => import('./pages/complianceservices/ClientDetailPage'), 'default')
const ClientTenderDetailPage = lazyPage(() => import('./pages/complianceservices/ClientTenderDetailPage'), 'default')
const DebtCollectionPage = lazyPage(() => import('./pages/debtcollection/DebtCollectionPage'), 'DebtCollectionPage')
const CollectionsAgencyPage = lazyPage(() => import('./pages/collectionsagency/CollectionsAgencyPage'), 'CollectionsAgencyPage')
const CollAgencyPortalAcceptInvitePage = lazyPage(() => import('./pages/collectionsagency-portal/CollAgencyPortalAcceptInvitePage'), 'CollAgencyPortalAcceptInvitePage')
const CollAgencyPortalClientDetailPage = lazyPage(() => import('./pages/collectionsagency-portal/CollAgencyPortalClientDetailPage'), 'CollAgencyPortalClientDetailPage')
const CollAgencyPortalHomePage = lazyPage(() => import('./pages/collectionsagency-portal/CollAgencyPortalHomePage'), 'CollAgencyPortalHomePage')
const CollAgencyPortalLoginPage = lazyPage(() => import('./pages/collectionsagency-portal/CollAgencyPortalLoginPage'), 'CollAgencyPortalLoginPage')
const WarehousingPage = lazyPage(() => import('./pages/warehousing/WarehousingPage'), 'default')
const WhsePortalAcceptInvitePage = lazyPage(() => import('./pages/warehousing-portal/WhsePortalAcceptInvitePage'), 'WhsePortalAcceptInvitePage')
const WhsePortalClientDetailPage = lazyPage(() => import('./pages/warehousing-portal/WhsePortalClientDetailPage'), 'WhsePortalClientDetailPage')
const WhsePortalHomePage = lazyPage(() => import('./pages/warehousing-portal/WhsePortalHomePage'), 'WhsePortalHomePage')
const WhsePortalLoginPage = lazyPage(() => import('./pages/warehousing-portal/WhsePortalLoginPage'), 'WhsePortalLoginPage')
const FuelPortalLoginPage = lazyPage(() => import('./pages/fuel-portal/FuelPortalLoginPage'), 'FuelPortalLoginPage')
const FuelPortalAcceptInvitePage = lazyPage(() => import('./pages/fuel-portal/FuelPortalAcceptInvitePage'), 'FuelPortalAcceptInvitePage')
const FuelPortalHomePage = lazyPage(() => import('./pages/fuel-portal/FuelPortalHomePage'), 'FuelPortalHomePage')
const SupplierPortalLoginPage = lazyPage(() => import('./pages/supplier-portal/SupplierPortalPages'), 'SupplierPortalLoginPage')
const SupplierPortalRegisterPage = lazyPage(() => import('./pages/supplier-portal/SupplierPortalPages'), 'SupplierPortalRegisterPage')
const SupplierPortalHomePage = lazyPage(() => import('./pages/supplier-portal/SupplierPortalPages'), 'SupplierPortalHomePage')
const SupplierPortalRfqPage = lazyPage(() => import('./pages/supplier-portal/SupplierPortalPages'), 'SupplierPortalRfqPage')
const PropPortalLoginPage = lazyPage(() => import('./pages/property-portal/PropPortalLoginPage'), 'PropPortalLoginPage')
const PropPortalAcceptInvitePage = lazyPage(() => import('./pages/property-portal/PropPortalAcceptInvitePage'), 'PropPortalAcceptInvitePage')
const PropPortalHomePage = lazyPage(() => import('./pages/property-portal/PropPortalHomePage'), 'PropPortalHomePage')
const TrainingPage = lazyPage(() => import('./pages/training/TrainingPage'), 'default')
const TrainProvPage = lazyPage(() => import('./pages/trainingprovider/TrainProvPage'), 'default')
const TrainProvPortalAcceptInvitePage = lazyPage(() => import('./pages/trainingprovider-portal/TrainProvPortalAcceptInvitePage'), 'TrainProvPortalAcceptInvitePage')
const TrainProvPortalHomePage = lazyPage(() => import('./pages/trainingprovider-portal/TrainProvPortalHomePage'), 'TrainProvPortalHomePage')
const TrainProvPortalLoginPage = lazyPage(() => import('./pages/trainingprovider-portal/TrainProvPortalLoginPage'), 'TrainProvPortalLoginPage')
const LearnerPortalLoginPage = lazyPage(() => import('./pages/trainingprovider-portal/LearnerPortalLoginPage'), 'LearnerPortalLoginPage')
const LearnerPortalAcceptInvitePage = lazyPage(() => import('./pages/trainingprovider-portal/LearnerPortalAcceptInvitePage'), 'LearnerPortalAcceptInvitePage')
const LearnerPortalHomePage = lazyPage(() => import('./pages/trainingprovider-portal/LearnerPortalHomePage'), 'LearnerPortalHomePage')
const AgriculturePage = lazyPage(() => import('./pages/agriculture/AgriculturePage'), 'default')

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, staleTime: 30_000 } },
})
// What one person loaded is never shown to the next one who signs in here.
useAuthStore.subscribe((now, before) => {
  if (now.user?.userId !== before.user?.userId || now.user?.tenantId !== before.user?.tenantId) queryClient.clear()
})


function ProtectedRoute({ children }: { children: React.ReactNode }) {
  // Who is signed in, not the token: right after a page load the token is still on its way, and every request waits for it (api/session.ts).
  const user = useAuthStore(s => s.user)
  useEffect(() => { if (user) prepareForOffline(user.permissions) }, [user])
  if (!user) return <Navigate to={isSupportTab() ? SUPPORT_PATH : '/login'} replace />
  return <>{children}</>
}

function RecruitmentAgencyPortalProtectedRoute({ children }: { children: React.ReactNode }) {
      const token = usePortalAuthStore(s => s.token)
      if (!token) return <Navigate to="/recruitment-agency/portal/login" replace />
      return <>{children}</>
    }

function CandidatePortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/recruitment-agency/candidate-portal/login" replace />
  return <>{children}</>
}

function BkPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/bookkeeping/portal/login" replace />
  return <>{children}</>
}

function LpPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/legal-practice/portal/login" replace />
  return <>{children}</>
}

function FmPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/facilitiesmanagement/portal/login" replace />
  return <>{children}</>
}

function TrainProvPortalProtectedRoute({ children, to }: { children: React.ReactNode; to: string }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to={to} replace />
  return <>{children}</>
}

function CsPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/compliance-services/portal/login" replace />
  return <>{children}</>
}

function BookingAgencyPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/booking-agency/portal/login" replace />
  return <>{children}</>
}

function ProjectClientPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/projects/client-portal/login" replace />
  return <>{children}</>
}

function PortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/accountant/portal/login" replace />
  return <>{children}</>
}

function PayrollBureauPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/payroll-bureau/portal/login" replace />
  return <>{children}</>
}

function CollAgencyPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/collections-agency/portal/login" replace />
  return <>{children}</>
}

function WhsePortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/warehousing/portal/login" replace />
  return <>{children}</>
}

function SupplierPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/supplier-portal/login" replace />
  return <>{children}</>
}

function FuelPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/fuel/portal/login" replace />
  return <>{children}</>
}

function PropPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/property/portal/login" replace />
  return <>{children}</>
}

// NEW: Stage 3. Uses the same shared usePortalAuthStore every other
// portal uses — same pre-existing caveat as those: logging into two
// different portal types in the same browser session would share one
// token slot. Not a new risk introduced here, just inherited.
function AuditorPortalProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = usePortalAuthStore(s => s.token)
  if (!token) return <Navigate to="/auditor/portal/login" replace />
  return <>{children}</>
}


/** Pages without the menu. The ones with it have their own boundary inside the shell, so that the menu stays when a module fails. */
function PageOfItsOwn({ children }: { children: React.ReactNode }) {
  return <Part name="This page" resetKey={useLocation().pathname}>{children}</Part>
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
      <BrowserRouter>
        <ErrorBoundary name="HandyFlow">
        <VideoDockProvider>
        <SessionExpiryModal />
        <PageOfItsOwn>
        <Routes>
{/* Public routes */}
          <Route path="/login"    element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/support-view" element={<SupportViewPage />} />
          <Route path="/terms"    element={<LegalPage type="TERMS" />} />
          <Route path="/privacy"  element={<LegalPage type="PRIVACY" />} />
          {/* Someone who was invited has no account yet, so this cannot be behind the sign-in */}
          <Route path="/invite/accept"             element={<AcceptInvitePage />} />
          <Route path="/forgot-password"           element={<ForgotPasswordPage />} />
          <Route path="/reset-password"            element={<ResetPasswordPage />} />
          <Route path="/verify-email"              element={<VerifyEmailPage />} />
          <Route path="/verify-document"           element={<VerifyDocumentPage />} />
          <Route path="/verify-contract"           element={<VerifyContractPage />} />
          <Route path="/account-locked"            element={<AccountLockedPage />} />

          <Route path="/projects/client-portal/login" element={<ClientPortalLoginPage />} />
          <Route path="/projects/client-portal/accept-invite" element={<ClientPortalAcceptInvitePage />} />
          <Route path="/projects/client-portal" element={<ProjectClientPortalProtectedRoute><ClientPortalHomePage /></ProjectClientPortalProtectedRoute>} />
          <Route path="/projects/client-portal/projects/:projectId" element={<ProjectClientPortalProtectedRoute><ClientPortalProjectPage /></ProjectClientPortalProtectedRoute>} />
          <Route path="/projects/portal/:token" element={<ClientPortalPage />} />
          <Route path="/insurance-broker/:token" element={<BrokerPortalPage />} />
          <Route path="/brokerage-client/:token" element={<BrokerageClientPortalPage />} />
          <Route path="/portal/:token" element={<ClientPortalPage />} />
          <Route path="/site-portal/:token" element={<SecuritySitePortalPage />} />
          <Route path="/secure/share/:token" element={<RecipientTransmittalPage />} />
          <Route path="/secure/workspace/:token" element={<CollaboratorWorkspacePage />} />

          <Route path="/accountant/portal/login"              element={<PortalLoginPage />} />
          <Route path="/accountant/portal/forgot-password"    element={<PortalForgotPasswordPage />} />
          <Route path="/accountant/portal/reset-password"     element={<PortalResetPasswordPage />} />
          <Route path="/accountant/portal/auth/accept-invite" element={<PortalAcceptInvitePage />} />
          <Route path="/accountant/portal" element={<PortalProtectedRoute><PortalHomePage /></PortalProtectedRoute>} />
          <Route path="/accountant/portal/clients/:clientId" element={<PortalProtectedRoute><PortalClientDetailPage /></PortalProtectedRoute>} />

          <Route path="/bookkeeping/portal/login" element={<BkPortalLoginPage />} />
          <Route path="/bookkeeping/portal/auth/accept-invite" element={<BkPortalAcceptInvitePage />} />
          <Route path="/bookkeeping/portal/home" element={<BkPortalProtectedRoute><BkPortalHomePage /></BkPortalProtectedRoute>} />
          <Route path="/legal-practice/portal/login" element={<LpPortalLoginPage />} />
          <Route path="/legal-practice/portal/auth/accept-invite" element={<LpPortalAcceptInvitePage />} />
          <Route path="/legal-practice/portal/home" element={<LpPortalProtectedRoute><LpPortalHomePage /></LpPortalProtectedRoute>} />
          <Route path="/facilitiesmanagement/portal/login" element={<FmPortalLoginPage />} />
          <Route path="/facilitiesmanagement/portal/auth/accept-invite" element={<FmPortalAcceptInvitePage />} />
          <Route path="/facilitiesmanagement/portal/home" element={<FmPortalProtectedRoute><FmPortalHomePage /></FmPortalProtectedRoute>} />
          <Route path="/compliance-services/portal/login" element={<CsPortalLoginPage />} />
          <Route path="/compliance-services/portal/auth/accept-invite" element={<CsPortalAcceptInvitePage />} />
          <Route path="/compliance-services/portal/auth/forgot-password" element={<CsPortalForgotPasswordPage />} />
          <Route path="/compliance-services/portal/auth/reset-password" element={<CsPortalResetPasswordPage />} />
          <Route path="/compliance-services/portal/home" element={<CsPortalProtectedRoute><CsPortalHomePage /></CsPortalProtectedRoute>} />
          <Route path="/recruitment-agency/candidate-portal/login" element={<CandidatePortalLoginPage />} />
          <Route path="/recruitment-agency/candidate-portal/accept-invite" element={<CandidatePortalAcceptInvitePage />} />
          <Route path="/recruitment-agency/candidate-portal" element={<CandidatePortalProtectedRoute><CandidatePortalHomePage /></CandidatePortalProtectedRoute>} />
          <Route path="/recruitment-agency/portal/login"              element={<RecruitmentAgencyPortalLoginPage />} />
            <Route path="/recruitment-agency/portal/auth/accept-invite" element={<RecruitmentAgencyPortalAcceptInvitePage />} />
            <Route path="/recruitment-agency/portal" element={<RecruitmentAgencyPortalProtectedRoute><RecruitmentAgencyPortalHomePage /></RecruitmentAgencyPortalProtectedRoute>} />
            <Route path="/recruitment-agency/portal/clients/:clientId" element={<RecruitmentAgencyPortalProtectedRoute><RecruitmentAgencyPortalClientDetailPage /></RecruitmentAgencyPortalProtectedRoute>} />

          <Route path="/payroll-bureau/portal/login"              element={<PayrollBureauPortalLoginPage />} />
          <Route path="/payroll-bureau/portal/auth/accept-invite" element={<PayrollBureauPortalAcceptInvitePage />} />
          <Route path="/payroll-bureau/portal/employee/accept-invite" element={<PayrollBureauPortalEmployeeAcceptInvitePage />} />
          <Route path="/payroll-bureau/portal/employee" element={<PayrollBureauPortalProtectedRoute><PayrollBureauPortalEmployeePage /></PayrollBureauPortalProtectedRoute>} />
          <Route path="/payroll-bureau/portal" element={<PayrollBureauPortalProtectedRoute><PayrollBureauPortalHomePage /></PayrollBureauPortalProtectedRoute>} />
          <Route path="/payroll-bureau/portal/clients/:clientId" element={<PayrollBureauPortalProtectedRoute><PayrollBureauPortalClientDetailPage /></PayrollBureauPortalProtectedRoute>} />

          <Route path="/booking-agency/portal/login"              element={<BookingAgencyPortalLoginPage />} />
          <Route path="/booking-agency/portal/auth/accept-invite" element={<BookingAgencyPortalAcceptInvitePage />} />
          <Route path="/booking-agency/portal" element={<BookingAgencyPortalProtectedRoute><BookingAgencyPortalHomePage /></BookingAgencyPortalProtectedRoute>} />
          <Route path="/booking-agency/portal/clients/:clientId" element={<BookingAgencyPortalProtectedRoute><BookingAgencyPortalClientDetailPage /></BookingAgencyPortalProtectedRoute>} />

          <Route path="/collections-agency/portal/login"              element={<CollAgencyPortalLoginPage />} />
          <Route path="/collections-agency/portal/auth/accept-invite" element={<CollAgencyPortalAcceptInvitePage />} />
          <Route path="/collections-agency/portal" element={<CollAgencyPortalProtectedRoute><CollAgencyPortalHomePage /></CollAgencyPortalProtectedRoute>} />
          <Route path="/collections-agency/portal/clients/:clientId" element={<CollAgencyPortalProtectedRoute><CollAgencyPortalClientDetailPage /></CollAgencyPortalProtectedRoute>} />

          // Client portal (public auth routes + an authenticated portal route,
          // matching the exact pattern already used for /warehousing/portal/*):
          <Route path="/training-provider/portal/login" element={<TrainProvPortalLoginPage />} />
          <Route path="/training-provider/portal/auth/accept-invite" element={<TrainProvPortalAcceptInvitePage />} />
          <Route path="/training-provider/portal" element={<TrainProvPortalProtectedRoute to="/training-provider/portal/login"><TrainProvPortalHomePage /></TrainProvPortalProtectedRoute>} />
          <Route path="/training-provider/portal/learner/login" element={<LearnerPortalLoginPage />} />
          <Route path="/training-provider/portal/learner/accept-invite" element={<LearnerPortalAcceptInvitePage />} />
          <Route path="/training-provider/portal/learner/home" element={<TrainProvPortalProtectedRoute to="/training-provider/portal/learner/login"><LearnerPortalHomePage /></TrainProvPortalProtectedRoute>} />

          <Route path="/warehousing/portal/login" element={<WhsePortalLoginPage />} />
          <Route path="/warehousing/portal/auth/accept-invite" element={<WhsePortalAcceptInvitePage />} />
          <Route path="/warehousing/portal" element={
              <WhsePortalProtectedRoute><WhsePortalHomePage /></WhsePortalProtectedRoute>
          } />
          <Route path="/warehousing/portal/clients/:clientId" element={
            <WhsePortalProtectedRoute><WhsePortalClientDetailPage /></WhsePortalProtectedRoute>
          } />

          <Route path="/supplier-portal/login" element={<SupplierPortalLoginPage />} />
          <Route path="/supplier-portal/register" element={<SupplierPortalRegisterPage />} />
          <Route path="/supplier-portal" element={<SupplierPortalProtectedRoute><SupplierPortalHomePage /></SupplierPortalProtectedRoute>} />
          <Route path="/supplier-portal/rfqs/:rfqId" element={<SupplierPortalProtectedRoute><SupplierPortalRfqPage /></SupplierPortalProtectedRoute>} />
          <Route path="/fuel/portal/login" element={<FuelPortalLoginPage />} />
          <Route path="/fuel/portal/auth/accept-invite" element={<FuelPortalAcceptInvitePage />} />
          <Route path="/fuel/portal" element={
            <FuelPortalProtectedRoute><FuelPortalHomePage /></FuelPortalProtectedRoute>
          } />

          {/* Property tenant portal — 3 routes only (no separate lease-
              detail route), per the agreed design: PropPortalHomePage
              does double duty as the list AND the detail view. */}
          <Route path="/property/portal/login" element={<PropPortalLoginPage />} />
          <Route path="/property/portal/auth/accept-invite" element={<PropPortalAcceptInvitePage />} />
          <Route path="/property/portal" element={
              <PropPortalProtectedRoute><PropPortalHomePage /></PropPortalProtectedRoute>
          } />
          <Route path="/property-owner/login" element={<OwnerPortalLoginPage />} />
          <Route path="/property-owner/accept" element={<OwnerPortalAcceptPage />} />
          <Route path="/property-owner" element={<OwnerPortalHomePage />} />

          {/* NEW: Stage 3 — external auditor portal. Tenant-scoped, not
              client-scoped — routes reflect that: /tenants/:tenantId,
              not /clients/:clientId. */}
          <Route path="/auditor/portal/login"              element={<AuditorPortalLoginPage />} />
          <Route path="/auditor/portal/auth/accept-invite" element={<AuditorPortalAcceptInvitePage />} />
          <Route path="/auditor/portal" element={<AuditorPortalProtectedRoute><AuditorPortalHomePage /></AuditorPortalProtectedRoute>} />
          <Route path="/auditor/portal/tenants/:tenantId" element={<AuditorPortalProtectedRoute><AuditorPortalTenantDetailPage /></AuditorPortalProtectedRoute>} />

          <Route path="/q/:token"                      element={<PublicQuotePage />} />
          <Route path="/book/:slug"                    element={<PublicBookingPage />} />
          <Route path="/booking/:token"                element={<PublicBookingManagePage />} />
          <Route path="/sign/:token"                   element={<SigningPage />} />
          <Route path="/sign/property/:token"          element={<PropertySignPage />} />
          <Route path="/apply/:token"                  element={<ListingApplyPage />} />
          <Route path="/job/:token"                    element={<ContractorJobPage />} />
          <Route path="/trust-audit/:token"            element={<TrustAuditPage />} />
          <Route path="/interview-reply/:token"        element={<InterviewReplyPage />} />
          <Route path="/confirm/:token"                element={<ConfirmationAnswerPage />} />
          <Route path="/negotiate/:token"              element={<NegotiationPage />} />
          <Route path="/creative/approve/:token"       element={<CreativeApprovePage />} />
          <Route path="/creative/delivery/:token"      element={<CreativeDeliveryPage />} />
          <Route path="/creative/portal/:token"        element={<CreativePortalPage />} />
          <Route path="/support/new/:tenantSlug"       element={<DeskPortalSubmitPage />} />
          <Route path="/support/catalogue/:tenantSlug" element={<DeskPortalCataloguePage />} />
          <Route path="/support/kb/:tenantSlug"        element={<DeskPortalKbPage />} />
          <Route path="/support/kb/:tenantSlug/:articleId" element={<DeskPortalKbArticlePage />} />
          <Route path="/support/:token"                element={<DeskPortalTrackPage />} />
          <Route path="/unsubscribe/:token"            element={<UnsubscribePage />} />
          <Route path="/subscribe/:slug"               element={<SubscribePage />} />
          <Route path="/confirm/:token"                element={<ConfirmPage />} />
          <Route path="/preferences/:token"            element={<PreferencesPage />} />

          <Route path="/careers/:tenantSlug"                element={<CareersListPage />} />
          <Route path="/careers/:tenantSlug/:jobSlug"       element={<JobApplyPage />} />

          {/* All module pages — inside AppShell (sidebar + top bar) */}
          <Route element={<ProtectedRoute><AppShell /></ProtectedRoute>}>
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/measures/:key" element={<MeasurePage />} />
            <Route path="/reports" element={<ReportsPage />} />
            <Route path="/customers/customers/:id/:tab?" element={<CustomerRecordPage />} />
            <Route path="/customers/:section?" element={<CrmPage />} />
            <Route path="/quotes"      element={<QuotesListPage />} />
            <Route path="/invoices"    element={<InvoicesListPage />} />
            <Route path="/invoices/new" element={<CreateInvoicePage />} />
            <Route path="/invoices/:id/edit" element={<EditInvoicePage />} />
            <Route path="/invoices/:id" element={<InvoiceDetailPage />} />
            <Route path="/retainers"   element={<RetainersListPage />} />
            <Route path="/credit-notes" element={<CreditNotesListPage />} />
            <Route path="/receipts" element={<ReceiptsListPage />} />
            <Route path="/billing/debtors" element={<DebtorsPage />} />
            <Route path="/billing/sales" element={<SalesReportPage />} />
            <Route path="/billing/accounts/:customerId" element={<CustomerAccountPage />} />
            <Route path="/quotes/new"  element={<CreateQuotePage />} />
            <Route path="/quotes/:id/edit" element={<EditQuotePage />} />
            <Route path="/quotes/:id"  element={<QuoteDetailPage />} />
            <Route path="/catalogue/:section?" element={<CataloguePage />} />
            {billingRoutes}
            <Route path="/security/guards/:guardId" element={<GuardProfilePage />} />
            <Route path="/security/complaints/:id" element={<ComplaintDetailPage />} />
            <Route path="/security/incidents/:id" element={<IncidentDetailPage />} />
            <Route path="/security/sites/:id" element={<SiteDetailPage />} />
            <Route path="/security/patrols/:id" element={<PatrolDetailPage />} />
            <Route path="/security/:section?" element={<SecurityPage />} />
            <Route path="/fuel/tanks/:id" element={<FuelDetailRedirect section="tanks" />} />
            <Route path="/fuel/deliveries/:id" element={<FuelDetailRedirect section="deliveries" />} />
            <Route path="/fuel/:section?" element={<FuelPage />} />
            <Route path="/facilities/:section?" element={<FacilitiesPage />} />
            <Route path="/facilitiesmanagement/:section?" element={<FmPage />} />
            <Route path="/internal-audit/:section/:engagementId" element={<InternalAuditPage />} />
            <Route path="/internal-audit/:section?" element={<InternalAuditPage />} />
            <Route path="/external-audit/:section?" element={<ExternalAuditPage />} />
            <Route path="/auditor-practice/:section?" element={<AuditorPracticePage />} />
            <Route path="/earthmoving/:section?" element={<EarthMovingPage />} />
            <Route path="/property/:section?" element={<PropertyPage />} />
            <Route path="/fleet/vehicles/:vehicleId" element={<VehicleProfilePage />} />
 <Route path="/fleet/:section?" element={<FleetPage />} />
            <Route path="/bookings/:section?" element={<BookingsPage />} />
            <Route path="/accounting/:section?" element={<AccountingPage />} />
            <Route path="/bookkeeping/:section?" element={<BookkeepingPage />} />
            <Route path="/legal-practice/:section?" element={<LegalPracticePage />} />
            <Route path="/insurance/policies/:policyId" element={<PolicyRedirect />} />
            <Route path="/insurance/:section?" element={<InsurancePage />} />
            <Route path="/insurance-brokerage/:section?" element={<InsuranceBrokeragePage />} />
            <Route path="/settings"    element={<SettingsPage />} />
            <Route path="/settings/privacy" element={<PrivacyPage />} />
            <Route path="/settings/people-import" element={<PeopleImportPage />} />
            <Route path="/hr/employees/new" element={<EmployeeRegistrationPage />} />
            <Route path="/hr/:section?" element={<HrPage />} />
            <Route path="/clinic/consult/:appointmentId" element={<ConsultationWorkspacePage />} />
            <Route path="/clinic/:section?" element={<ClinicPage />} />
            <Route path="/events/:section?" element={<EventsPage />} />
            <Route path="/contracts/:section?" element={<ContractingPage />} />
            <Route path="/expenses/:section?" element={<ExpensesPage />} />
            <Route path="/creative/:section?" element={<CreativePage />} />
            <Route path="/creative/:section/:jobId" element={<CreativePage />} />
            <Route path="/desk/tickets/:ticketId" element={<DeskPage />} />
            <Route path="/desk/:section?" element={<DeskPage />} />
            <Route path="/tasks/:section?" element={<TasksPage />} />
            <Route path="/marketing/:section?" element={<MarketingPage />} />
            <Route path="/recruiter/:section?" element={<RecruiterPage />} />
            <Route path="/pos/:section?" element={<PosPage />} />
            <Route path="/accountant/:section?" element={<AccountantPage />} />
            <Route path="/ap/:section?" element={<AccountsPayablePage />} />
            <Route path="/booking-agency"       element={<BookingAgencyPage />} />
            <Route path="/payroll-bureau"         element={<BureauApp />} />
            <Route path="/profile"                element={<ProfilePage />} />
            <Route path="/invoices/retainer/new"  element={<CreateRetainerPage />} />
            <Route path="/recurring/variable-hours/new" element={<CreateVariableHoursContractPage />} />
            <Route path="/recurring/new"          element={<CreateRecurringSchedulePage />} />
            <Route path="/recurring"              element={<RecurringListPage />} />
            <Route path="/recurring/:id"          element={<RecurringDetailPage />} />
            <Route path="/supply-chain/:section?" element={<SupplyChainPage />} />
            <Route path="/legalcompliance/:section?" element={<LegalCompliancePage />} />
            <Route path="/compliancetender/:section?" element={<CompliancePage />} />
            <Route path="/compliancetender/tenders/:id"  element={<TenderDetailPage />} />
            <Route path="/compliancetender/tenders/:id/pricing" element={<TenderPricingPage />} />
            <Route path="/compliancetender/tenders/:id/package" element={<TenderPackagePage />} />
            <Route path="/complianceservices/:section?" element={<ComplianceServicesPage />} />
            <Route path="/complianceservices/clients/:clientId"        element={<ClientDetailPage />} />
            <Route path="/complianceservices/tenders/:id"              element={<ClientTenderDetailPage />} />
            <Route path="/complianceservices/tenders/:id/pricing"      element={<ClientTenderPricingPage />} />
            <Route path="/audit-practice/:section?" element={<AuditPracticeRedirect />} />
            <Route path="/debtcollection/:section?" element={<DebtCollectionPage />} />
            <Route path="/recruitment-agency/:section?" element={<RecruitmentAgencyPage />} />
            <Route path="/collections-agency/:section?" element={<CollectionsAgencyPage />} />
            <Route path="/warehousing/:section?" element={<WarehousingPage />} />
            <Route path="/training/:section?" element={<TrainingPage />} />
            <Route path="/training-provider/:section?" element={<TrainProvPage />} />
            <Route path="/agriculture/:section?" element={<AgriculturePage />} />
            {/* NEW: shared "needs attention" board — see import comment above. */}
            <Route path="/control-exceptions"     element={<ControlExceptionsPage />} />
            <Route path="/self-approvals"         element={<SoleApproverReportPage />} />

            {/* ── Projects ── */}
            <Route path="/projects/:section?" element={<ProjectsPage />} />
          </Route>

          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
        </PageOfItsOwn>
        <AskHost />
        <Toaster />
        </VideoDockProvider>
        </ErrorBoundary>
      </BrowserRouter>
      </ThemeProvider>
    </QueryClientProvider>
  )
}
