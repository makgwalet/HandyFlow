import { BrowserRouter, Routes, Route, Navigate } from "react-router-dom"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { ThemeProvider } from "./theme/ThemeProvider"
import { LoginPage }                    from "./pages/auth/LoginPage"
import { RegisterPage }                 from "./pages/auth/RegisterPage"
import { LegalPage }                    from "./pages/legal/LegalPage"
import { DashboardPage }                from "./pages/dashboard/DashboardPage"
import { CrmPage }                      from "./pages/customers/CrmPage"
import CustomerRecordPage            from "./pages/customers/CustomerRecordPage"
import QuotesListPage                  from "./pages/invoicing/QuotesListPage"
import InvoicesListPage                from "./pages/invoicing/InvoicesListPage"
import InvoiceDetailPage               from "./pages/invoicing/InvoiceDetailPage"
import RecurringListPage               from "./pages/invoicing/RecurringListPage"
import RecurringDetailPage             from "./pages/invoicing/RecurringDetailPage"
import RetainersListPage               from "./pages/invoicing/RetainersListPage"
import CreditNotesListPage             from "./pages/invoicing/CreditNotesListPage"
import ReceiptsListPage                from "./pages/invoicing/ReceiptsListPage"
import DebtorsPage                     from "./pages/invoicing/DebtorsPage"
import SalesReportPage                 from "./pages/invoicing/SalesReportPage"
import CustomerAccountPage             from "./pages/invoicing/CustomerAccountPage"
import { CreateQuotePage, CreateInvoicePage, EditInvoicePage, EditQuotePage } from "./pages/invoicing/CreateQuotePage"
import { QuoteDetailPage }              from "./pages/quotes/QuoteDetailPage"
import { PublicQuotePage }              from "./pages/quotes-public/PublicQuotePage"
import { CataloguePage }                from "./pages/catalogue/CataloguePage"
import { billingRoutes }                from "./pages/billing/routes"
import { SecurityPage }                 from "./pages/security/SecurityPage"
import GuardProfilePage                 from "./pages/security/GuardProfilePage"
import ComplaintDetailPage              from "./pages/security/ComplaintDetailPage"
import IncidentDetailPage               from "./pages/security/IncidentDetailPage"
import SiteDetailPage                   from "./pages/security/SiteDetailPage"
import PatrolDetailPage                 from "./pages/security/PatrolDetailPage"
import { AppShell }                     from "./components/shell/AppShell"
import { useAuthStore }                 from "./store/auth.store"
// NEW: closes "not added to App.tsx, redirects to saas".
import { usePortalAuthStore }           from "./store/portalAuth.store"
import { FuelPage }                     from "./pages/fuel/FuelPage"
import { FuelDetailRedirect } from "./pages/fuel/FuelDetailRedirect"
import { FacilitiesPage }               from "./pages/facilities/FacilitiesPage"
import { FmPage }                       from "./pages/facilitiesmanagement/FmPage"
import InternalAuditPage                from "./pages/internal-audit/InternalAuditPage"
import ExternalAuditPage from "./pages/external-audit/ExternalAuditPage"
import AuditorPracticePage, { AuditPracticeRedirect } from "./pages/auditor-practice/AuditorPracticePage"
import { PropertyPage }                 from "./pages/property/PropertyPage"
import { FleetPage }                    from "./pages/fleet/FleetPage"
import VehicleProfilePage from "./pages/fleet/VehicleProfilePage"
import { SettingsPage }                 from './pages/settings/SettingsPage'
import { PeopleImportPage } from './pages/settings/PeopleImportPage'
import { AccountingPage }               from './pages/accounting/AccountingPage'
import { BookkeepingPage }              from "./pages/bookkeeping/BookkeepingPage"
import { BkPortalLoginPage } from "./pages/bookkeeping-portal/BkPortalLoginPage"
import { BkPortalAcceptInvitePage } from "./pages/bookkeeping-portal/BkPortalAcceptInvitePage"
import { BkPortalHomePage } from "./pages/bookkeeping-portal/BkPortalHomePage"
import { LpPortalLoginPage } from "./pages/legal-portal/LpPortalLoginPage"
import { LpPortalAcceptInvitePage } from "./pages/legal-portal/LpPortalAcceptInvitePage"
import { LpPortalHomePage } from "./pages/legal-portal/LpPortalHomePage"
import { FmPortalLoginPage } from "./pages/fm-portal/FmPortalLoginPage"
import { FmPortalAcceptInvitePage } from "./pages/fm-portal/FmPortalAcceptInvitePage"
import { FmPortalHomePage } from "./pages/fm-portal/FmPortalHomePage"
import { CsPortalLoginPage } from "./pages/cs-portal/CsPortalLoginPage"
import { CsPortalForgotPasswordPage, CsPortalResetPasswordPage } from "./pages/cs-portal/CsPortalResetPages"
import { CsPortalAcceptInvitePage } from "./pages/cs-portal/CsPortalAcceptInvitePage"
import { CsPortalHomePage } from "./pages/cs-portal/CsPortalHomePage"
import { InsurancePage, PolicyRedirect } from "./pages/insurance/InsurancePage"
import { BrokerPortalPage } from "./pages/insurance/BrokerPortalPage"
import { BrokerageClientPortalPage } from "./pages/insurance/BrokerageClientPortalPage"
import { LegalPracticePage } from "./pages/legalpractice/LegalPracticePage"
import { InsuranceBrokeragePage } from "./pages/insurance-brokerage/InsuranceBrokeragePage"
import { BookingsPage }                 from './pages/bookings/BookingsPage'
import { HrPage }                       from './pages/hr/HrPage'
import EmployeeRegistrationPage         from './pages/hr/EmployeeRegistrationPage'
import { ClinicPage }                   from './pages/clinic/ClinicPage'
import ConsultationWorkspacePage        from './pages/clinic/ConsultationWorkspacePage'
import VideoDockProvider                from './pages/clinic/VideoDockProvider'
import { EventsPage }                   from './pages/events/EventsPage'
import ContractingPage                  from './pages/contracting/ContractingPage'
import SigningPage                      from './pages/contracting/SigningPage'
import PropertySignPage from "./pages/property/PropertySignPage"
import ListingApplyPage from "./pages/property-public/ListingApplyPage"
import ContractorJobPage from "./pages/property-public/ContractorJobPage"
import TrustAuditPage from "./pages/property-public/TrustAuditPage"
import { OwnerPortalLoginPage, OwnerPortalAcceptPage, OwnerPortalHomePage } from "./pages/property-owner/OwnerPortalPages"
import InterviewReplyPage              from './pages/recruitment-agency-portal/InterviewReplyPage'
import ConfirmationAnswerPage          from './pages/confirmation-public/ConfirmationAnswerPage'
import NegotiationPage                 from './pages/contracting/NegotiationPage'
import VerifyContractPage              from './pages/contracting/VerifyContractPage'
import { ExpensesPage }                 from './pages/expenses/ExpensesPage'
import { AcceptInvitePage }             from './pages/auth/AcceptInvitePage'
import { CreativePage }                 from './pages/creative/CreativePage'
import { DeskPage }                     from './pages/desk/DeskPage'
import { DeskPortalSubmitPage }         from './pages/desk/DeskPortalSubmitPage'
import { DeskPortalTrackPage }          from './pages/desk/DeskPortalTrackPage'
import { DeskPortalCataloguePage }      from './pages/desk/DeskPortalCataloguePage'
import { DeskPortalKbPage, DeskPortalKbArticlePage } from './pages/desk/DeskPortalKbPage'
import { TasksPage }                    from './pages/tasks/TasksPage'
import { MarketingPage }                from './pages/marketing/MarketingPage'
import UnsubscribePage                  from './pages/marketing/UnsubscribePage'
import { SubscribePage, ConfirmPage, PreferencesPage } from './pages/marketing/PublicMarketingPages'
import { RecruiterPage }                from './pages/recruiter/RecruiterPage'
import { PosPage }                      from './pages/pos/PosPage'
import { AccountantPage }               from "./pages/accountant/AccountantPage"
// NEW: closes "not added to App.tsx, redirects to saas" — the invite
// email's link (/accountant/portal/auth/accept-invite) was already
// hardcoded server-side; these are the pages it was always meant to
// point at.
import { PortalLoginPage }              from "./pages/accountant-portal/PortalLoginPage"
import { PortalAcceptInvitePage }       from "./pages/accountant-portal/PortalAcceptInvitePage"
import { PortalForgotPasswordPage, PortalResetPasswordPage } from "./pages/accountant-portal/PortalPasswordPages"
import { PortalHomePage }               from "./pages/accountant-portal/PortalHomePage"
import { PortalClientDetailPage }       from "./pages/accountant-portal/PortalClientDetailPage"
import { CreativeApprovePage }          from "./pages/creative/CreativeApprovePage"
import { PublicBookingPage }           from "./pages/bookings-public/PublicBookingPage"
import { PublicBookingManagePage }     from "./pages/bookings-public/PublicBookingManagePage"
import { CreativeDeliveryPage }         from "./pages/creative/CreativeDeliveryPage"
import { CreativePortalPage }           from "./pages/creative/CreativePortalPage"
import { AccountsPayablePage }          from "./pages/ap/AccountsPayablePage"
import { ProfilePage }                  from "./pages/settings/ProfilePage"
import { CreateRecurringSchedulePage }  from "./pages/invoicing/CreateRecurringSchedulePage"
import { CreateRetainerPage }           from "./pages/invoicing/CreateRetainerPage"
import { SupplyChainPage }              from "./pages/supply-chain/SupplyChainPage"

// ── Payroll Bureau module ─────────────────────────────────────────────────────
import { BureauApp }                           from "./pages/payroll-bureau/BureauApp"
import { PayrollBureauPortalLoginPage }         from "./pages/payroll-bureau-portal/PayrollBureauPortalLoginPage"
import { PayrollBureauPortalAcceptInvitePage }  from "./pages/payroll-bureau-portal/PayrollBureauPortalAcceptInvitePage"
import { PayrollBureauPortalEmployeeAcceptInvitePage } from "./pages/payroll-bureau-portal/PayrollBureauPortalEmployeeAcceptInvitePage"
import { PayrollBureauPortalEmployeePage }  from "./pages/payroll-bureau-portal/PayrollBureauPortalEmployeePage"
import { PayrollBureauPortalHomePage }          from "./pages/payroll-bureau-portal/PayrollBureauPortalHomePage"
import { PayrollBureauPortalClientDetailPage }  from "./pages/payroll-bureau-portal/PayrollBureauPortalClientDetailPage"

// ── Projects module ────────────────────────────────────────────────────────────
import { ProjectsPage }     from "./pages/projects/ProjectsPage"
import { ClientPortalPage }  from "./pages/projects/ClientPortalPage"
import SecuritySitePortalPage from "./pages/security/ClientPortalPage"
import { ClientPortalLoginPage }        from "./pages/projects/client-portal/ClientPortalLoginPage"
import { ClientPortalAcceptInvitePage } from "./pages/projects/client-portal/ClientPortalAcceptInvitePage"
import { ClientPortalHomePage }         from "./pages/projects/client-portal/ClientPortalHomePage"
import { ClientPortalProjectPage }      from "./pages/projects/client-portal/ClientPortalProjectPage"
import { RecipientTransmittalPage }   from "./pages/projects/RecipientTransmittalPage"
import { CollaboratorWorkspacePage }  from "./pages/projects/CollaboratorWorkspacePage"
import { EarthMovingPage } from "./pages/earthmoving/EarthMovingPage"
import { ForgotPasswordPage } from "./pages/auth/ForgotPasswordPage"
import { ResetPasswordPage } from "./pages/auth/ResetPasswordPage"
import { VerifyEmailPage } from "./pages/auth/VerifyEmailPage"
import { VerifyDocumentPage } from "./pages/auth/VerifyDocumentPage"
import { AccountLockedPage } from "./pages/auth/AccountLockedPage"
import { SessionExpiryModal } from "./components/SessionExpiryModal"
import { CareersListPage } from "./pages/careers/CareersListPage"
import { JobApplyPage }    from "./pages/careers/JobApplyPage"
import { CreateVariableHoursContractPage } from "./pages/invoicing/CreateVariableHoursContractPage"
import { BookingAgencyPage } from "./pages/booking-agency/BookingAgencyPage"
import { RecruitmentAgencyPortalAcceptInvitePage } from "./pages/recruitment-agency-portal/RecruitmentAgencyPortalAcceptInvitePage"
import { RecruitmentAgencyPortalClientDetailPage } from "./pages/recruitment-agency-portal/RecruitmentAgencyPortalClientDetailPage"
import { RecruitmentAgencyPortalHomePage } from "./pages/recruitment-agency-portal/RecruitmentAgencyPortalHomePage"
import { RecruitmentAgencyPortalLoginPage } from "./pages/recruitment-agency-portal/RecruitmentAgencyPortalLoginPage"
import { CandidatePortalAcceptInvitePage, CandidatePortalHomePage, CandidatePortalLoginPage } from "./pages/recruitment-agency-portal/CandidatePortal"
import { RecruitmentAgencyPage } from "./pages/recruitment-agency/RecruitmentAgencyShell"
import { BookingAgencyPortalAcceptInvitePage } from "./pages/booking-agency-portal/BookingAgencyPortalAcceptInvitePage"
import { BookingAgencyPortalClientDetailPage } from "./pages/booking-agency-portal/BookingAgencyPortalClientDetailPage"
import { BookingAgencyPortalHomePage } from "./pages/booking-agency-portal/BookingAgencyPortalHomePage"
import { BookingAgencyPortalLoginPage } from "./pages/booking-agency-portal/BookingAgencyPortalLoginPage"
// NEW: the shared "needs attention" board — Stage 1 of the Financial
// Control & Assurance plan. Cross-module, tenant-wide, not scoped to
// any one module the way most routes below are — lives inside
// AppShell like every other staff page (needs the nav bar and
// ProtectedRoute), but isn't itself a subscribable module.
import { ControlExceptionsPage } from "./pages/control-exceptions/ControlExceptionsPage"
import { SoleApproverReportPage } from "./pages/audit-trail/SoleApproverReportPage"
// NEW: Stage 3 — external auditor portal. Same four-page shape as
// every other portal (login, accept-invite, home, detail), but
// tenant-scoped rather than client-scoped — see AuditorAccessGrant's
// own Javadoc for why.
import { AuditorPortalLoginPage } from "./pages/auditor-portal/AuditorPortalLoginPage"
import { AuditorPortalAcceptInvitePage } from "./pages/auditor-portal/AuditorPortalAcceptInvitePage"
import { AuditorPortalHomePage } from "./pages/auditor-portal/AuditorPortalHomePage"
import { AuditorPortalTenantDetailPage } from "./pages/auditor-portal/AuditorPortalTenantDetailPage"
import { LegalCompliancePage } from "./pages/legalcompliance/LegalCompliancePage"
import CompliancePage from "./pages/compliancetender/CompliancePage"
import TenderDetailPage from "./pages/compliancetender/TenderDetailPage"
import TenderPackagePage from "./pages/compliancetender/TenderPackagePage"
import TenderPricingPage, { ClientTenderPricingPage } from "./pages/compliancetender/TenderPricingPage"
import ComplianceServicesPage from "./pages/complianceservices/ComplianceServicesPage"
import ClientDetailPage from "./pages/complianceservices/ClientDetailPage"
import ClientTenderDetailPage from "./pages/complianceservices/ClientTenderDetailPage"
import { DebtCollectionPage } from "./pages/debtcollection/DebtCollectionPage"
import { CollectionsAgencyPage } from "./pages/collectionsagency/CollectionsAgencyPage"
import { CollAgencyPortalAcceptInvitePage } from "./pages/collectionsagency-portal/CollAgencyPortalAcceptInvitePage"
import { CollAgencyPortalClientDetailPage } from "./pages/collectionsagency-portal/CollAgencyPortalClientDetailPage"
import { CollAgencyPortalHomePage } from "./pages/collectionsagency-portal/CollAgencyPortalHomePage"
import { CollAgencyPortalLoginPage } from "./pages/collectionsagency-portal/CollAgencyPortalLoginPage"
import WarehousingPage from "./pages/warehousing/WarehousingPage"
import { WhsePortalAcceptInvitePage } from "./pages/warehousing-portal/WhsePortalAcceptInvitePage"
import { WhsePortalClientDetailPage } from "./pages/warehousing-portal/WhsePortalClientDetailPage"
import { WhsePortalHomePage } from "./pages/warehousing-portal/WhsePortalHomePage"
import { WhsePortalLoginPage } from "./pages/warehousing-portal/WhsePortalLoginPage"
import { FuelPortalLoginPage } from "./pages/fuel-portal/FuelPortalLoginPage"
import { FuelPortalAcceptInvitePage } from "./pages/fuel-portal/FuelPortalAcceptInvitePage"
import { FuelPortalHomePage } from "./pages/fuel-portal/FuelPortalHomePage"
import { SupplierPortalLoginPage, SupplierPortalRegisterPage, SupplierPortalHomePage, SupplierPortalRfqPage } from "./pages/supplier-portal/SupplierPortalPages"
import { PropPortalLoginPage } from "./pages/property-portal/PropPortalLoginPage"
import { PropPortalAcceptInvitePage } from "./pages/property-portal/PropPortalAcceptInvitePage"
import { PropPortalHomePage } from "./pages/property-portal/PropPortalHomePage"
import TrainingPage from "./pages/training/TrainingPage"
import TrainProvPage from "./pages/trainingprovider/TrainProvPage"
import { TrainProvPortalAcceptInvitePage } from "./pages/trainingprovider-portal/TrainProvPortalAcceptInvitePage"
import { TrainProvPortalHomePage } from "./pages/trainingprovider-portal/TrainProvPortalHomePage"
import { TrainProvPortalLoginPage } from "./pages/trainingprovider-portal/TrainProvPortalLoginPage"
import { LearnerPortalLoginPage } from "./pages/trainingprovider-portal/LearnerPortalLoginPage"
import { LearnerPortalAcceptInvitePage } from "./pages/trainingprovider-portal/LearnerPortalAcceptInvitePage"
import { LearnerPortalHomePage } from "./pages/trainingprovider-portal/LearnerPortalHomePage"
import AgriculturePage from "./pages/agriculture/AgriculturePage"

const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: 1, staleTime: 30_000 } },
})


function ProtectedRoute({ children }: { children: React.ReactNode }) {
  const token = useAuthStore(s => s.token)
  if (!token) return <Navigate to="/login" replace />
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


export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
      <BrowserRouter>
        <VideoDockProvider>
        <SessionExpiryModal />
        <Routes>
{/* Public routes */}
          <Route path="/login"    element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/terms"    element={<LegalPage type="TERMS" />} />
          <Route path="/privacy"  element={<LegalPage type="PRIVACY" />} />
          <Route path="/dashboard" element={<ProtectedRoute><DashboardPage /></ProtectedRoute>} />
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
        </VideoDockProvider>
      </BrowserRouter>
      </ThemeProvider>
    </QueryClientProvider>
  )
}
