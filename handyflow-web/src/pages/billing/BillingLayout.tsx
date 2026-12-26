// src/pages/billing/BillingLayout.tsx — the frame of the Billing centre and the marketplace: heading, sections, and who may be here.
import { useEffect, useRef } from 'react'
import { NavLink, Navigate, Outlet, useLocation } from 'react-router-dom'
import { CreditCard, Lock } from 'lucide-react'
import { EmptyState } from '../../components/ui/EmptyState'
import { PageHeader } from '../../components/ui/PageHeader'
import { usePermission } from '../../hooks/usePermission'
import './billing.css'

const SECTIONS: [string, string][] = [
  ['/billing', 'Overview'], ['/billing/applications', 'Applications'], ['/billing/usage', 'Usage'], ['/billing/plan', 'Plan'], ['/billing/invoices', 'Invoices'],
  ['/billing/payment-method', 'Payment method'], ['/billing/history', 'History'], ['/billing/marketplace', 'Marketplace'],
]

export function BillingLayout() {
  const mayLook = usePermission('BILLING_READ')
  const { pathname, search } = useLocation()
  const nav = useRef<HTMLElement>(null)
  // On a phone the sections scroll sideways; the current one must be in sight.
  useEffect(() => { nav.current?.querySelector('.active')?.scrollIntoView?.({ inline: 'center', block: 'nearest' }) }, [pathname])
  // The payment provider sends people back to /billing?payment=...; the page that checks the payment is this one.
  if (pathname === '/billing' && new URLSearchParams(search).has('payment')) return <Navigate to={`/billing/payment-method${search}`} replace />
  if (!mayLook) return (
    <div className="hf-bill"><EmptyState icon={<Lock size={18} />} title="Billing is not open to you" text="Ask the owner of your company, or the person who manages billing, if you need something here." /></div>
  )
  return (
    <div className="hf-bill">
      <PageHeader title="Billing" subtitle="Your plan, your applications and what you pay HandyFlow" icon={CreditCard} />
      <nav ref={nav} className="hf-bill-nav" aria-label="Billing">
        {SECTIONS.map(([to, label]) => <NavLink key={to} to={to} end={to === '/billing'}>{label}</NavLink>)}
      </nav>
      <Outlet />
    </div>
  )
}
