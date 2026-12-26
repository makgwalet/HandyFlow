// src/pages/billing/routes.tsx — every address of the Billing centre and the marketplace. Used by App.tsx and by the tests, so they cannot differ.
import { Route } from 'react-router-dom'
import { ApplicationsPage } from './ApplicationsPage'
import { BillingLayout } from './BillingLayout'
import { ChangePage } from './ChangePage'
import { HistoryPage } from './HistoryPage'
import { InvoicesPage } from './InvoicesPage'
import { MarketplacePage } from './MarketplacePage'
import { ModuleDetailPage } from './ModuleDetailPage'
import { OverviewPage } from './OverviewPage'
import { PaymentMethodPage } from './PaymentMethodPage'
import { PlanPage } from './PlanPage'
import { RemoveModulePage } from './RemoveModulePage'
import { UsagePage } from './UsagePage'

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
