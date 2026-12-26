// src/pages/billing/routes.tsx — every address of the Billing centre and the marketplace. Used by App.tsx and by the tests, so they cannot differ.
import { Route } from 'react-router-dom'
import { lazyPage } from '../../lib/lazyPage'

const load = () => import('./pages')
const ApplicationsPage = lazyPage(load, 'ApplicationsPage')
const BillingLayout = lazyPage(load, 'BillingLayout')
const ChangePage = lazyPage(load, 'ChangePage')
const HistoryPage = lazyPage(load, 'HistoryPage')
const InvoicesPage = lazyPage(load, 'InvoicesPage')
const MarketplacePage = lazyPage(load, 'MarketplacePage')
const ModuleDetailPage = lazyPage(load, 'ModuleDetailPage')
const OverviewPage = lazyPage(load, 'OverviewPage')
const PaymentMethodPage = lazyPage(load, 'PaymentMethodPage')
const PlanPage = lazyPage(load, 'PlanPage')
const RemoveModulePage = lazyPage(load, 'RemoveModulePage')
const UsagePage = lazyPage(load, 'UsagePage')

export const billingRoutes = (
  <Route path="/billing" element={<BillingLayout />}>
    <Route index element={<OverviewPage />} />
    <Route path="applications" element={<ApplicationsPage />} />
    <Route path="applications/:moduleKey/remove" element={<RemoveModulePage />} />
    <Route path="usage" element={<UsagePage />} />
    <Route path="plan" element={<PlanPage />} />
    <Route path="invoices" element={<InvoicesPage />} />
    <Route path="payment-method" element={<PaymentMethodPage />} />
    <Route path="history" element={<HistoryPage />} />
    <Route path="marketplace" element={<MarketplacePage />} />
    <Route path="marketplace/:moduleKey" element={<ModuleDetailPage />} />
    <Route path="change" element={<ChangePage />} />
  </Route>
)
