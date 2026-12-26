// src/pages/settings/SettingsPage.tsx — the company's own details, the settings of invoicing and sign-in, the team, and how long records are kept.
import { useRef, useState } from "react"
import { useSearchParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { Archive, Building2, Upload, Users } from "lucide-react"
import { apiClient } from "../../api/client"
import { ErrorBoundary, Part } from "../../components/ui/ErrorBoundary"
import { ErrorState } from "../../components/ui/ErrorState"
import { SelectField, TextAreaField, TextField } from "../../components/ui/fields"
import { Fields, Form, FormActions } from "../../components/ui/Form"
import { Skeleton } from "../../components/ui/Skeleton"
import { useForm } from "../../components/ui/useForm"
import { usePermission } from "../../hooks/usePermission"
import { lazyPage } from "../../lib/lazyPage"
import { errorMessage, toast } from "../../store/toast.store"
import VatSettingsSection from "./VatSettingsSection"
import ReminderSettingsSection from "./ReminderSettingsSection"
import SignInPauseSection from "./SignInPauseSection"
import ApprovalSection from "./ApprovalSection"
import OpeningDebtorsSection from "./OpeningDebtorsSection"
import BranchesSection from "./BranchesSection"
import EntitiesSection from "./EntitiesSection"
import CustomFieldsSection from "./CustomFieldsSection"
import AccountingExportSection from "./AccountingExportSection"
import SmsRemindersSection from "./SmsRemindersSection"
import DocumentDefaultsSection from "./DocumentDefaultsSection"
import NumberingSection from "./NumberingSection"
import ApiKeysSection from "./ApiKeysSection"
import PaymentEventsSection from "./PaymentEventsSection"
import "./settings.css"

const TeamTab = lazyPage(() => import("./TeamTab"), "default")
const RecordsRetentionTab = lazyPage(() => import("./RecordsRetentionTab"), "default")

interface TenantProfile {
  id: string; companyName: string; slug: string; vatNumber: string | null; phone: string | null; email: string
  address: Record<string, string> | null; logoUrl: string | null
  bankName: string | null; bankAccount: string | null; bankBranch: string | null; paymentTerms: string | null
  billingEmail: string | null; billingContactName: string | null; billingPhone: string | null
}
type Tab = "company" | "team" | "records"

const PROFILE_KEY = ["tenant-profile"] as const
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PROVINCES = ["Gauteng", "Western Cape", "KwaZulu-Natal", "Eastern Cape", "Limpopo", "Mpumalanga", "North West", "Free State", "Northern Cape"]
const BANKS = ["First National Bank", "Standard Bank", "ABSA", "Nedbank", "Capitec Bank", "African Bank", "Investec", "Bidvest Bank", "TymeBank"]
/** The same limits as the server's, said before the round trip. */
const tooLong = (v: string, most: number) => v.length > most && `Use at most ${most} characters.`

export function SettingsPage() {
  const [params, setParams] = useSearchParams()
  // In the address, so that a link can open a tab.
  const asked = params.get("tab"), tab: Tab = asked === "team" || asked === "records" ? asked : "company"
  const canSeeRecords = usePermission("RECORDS_READ")
  const tabs: [Tab, string, typeof Users][] = [["company", "Company", Building2], ["team", "Team & Roles", Users], ...(canSeeRecords ? [["records", "Records & retention", Archive] as [Tab, string, typeof Users]] : [])]
  return (
    <div className="hf-settings">
      <h1>Settings</h1>
      <nav className="hf-tabs" aria-label="Settings">{tabs.map(([id, label, Icon]) => <button key={id} type="button" aria-pressed={tab === id} onClick={() => setParams(id === "company" ? {} : { tab: id }, { replace: true })}><Icon size={15} aria-hidden="true" />{label}</button>)}</nav>
      <Part name={tabs.find(t => t[0] === tab)?.[1] ?? "This page"} shape="form" resetKey={tab}>
        {tab === "team" ? <TeamTab /> : tab === "records" && canSeeRecords ? <RecordsRetentionTab /> : <Company />}
      </Part>
    </div>
  )
}

function Company() {
  const profile = useQuery<TenantProfile>({ queryKey: PROFILE_KEY, staleTime: 0, queryFn: async () => (await apiClient.get("/api/v1/identity/tenants/me")).data })
  const canManageSettings = usePermission("SETTINGS_MANAGE")
  const canSeeEntities = usePermission("ENTITY_READ")
  const canSeeApiKeys = usePermission("PLATFORM_API_KEYS_MANAGE")
  const canSeePaymentEvents = usePermission("PAYMENT_EVENTS_MANAGE")
  if (!profile.data) return profile.isError
    ? <ErrorState title="Your company details could not be loaded" error={profile.error} retrying={profile.isFetching} onRetry={() => void profile.refetch()} />
    : <Skeleton shape="form" count={6} label="Loading settings" />
  return (
    <div className="cards">
          <Card title="Company details"><Logo url={profile.data.logoUrl} /><ProfileForm profile={profile.data} /></Card>
          <Card title="Who gets HandyFlow's invoices"><BillingContactForm profile={profile.data} /></Card>

          <Card title="VAT">
            <VatSettingsSection />
          </Card>

          <Card title="Overdue reminders">
            <ReminderSettingsSection />
          </Card>

          {canManageSettings && <Card title="Sign-in protection">
            <SignInPauseSection />
          </Card>}

          <Card title="Default notes on new invoices and quotes">
            <DocumentDefaultsSection />
          </Card>

          <Card title="Approval of large invoices">
            <ApprovalSection />
          </Card>

          <Card title="Custom fields on quotes and invoices">
            <CustomFieldsSection />
          </Card>

          <Card title="Branches and number series">
            <BranchesSection />
          </Card>

          {canSeeApiKeys && (
            <Card title="API keys for other systems">
              <ApiKeysSection />
            </Card>
          )}

          {canSeePaymentEvents && (
            <Card title="Payment notifications">
              <PaymentEventsSection />
            </Card>
          )}

          {canSeeEntities && (
            <Card title="Legal entities and business units">
              <EntitiesSection />
            </Card>
          )}

          <Card title="SMS payment reminders">
            <SmsRemindersSection />
          </Card>

          <Card title="Export to Xero or Sage">
            <AccountingExportSection />
          </Card>

          <Card title="Opening debtors">
            <OpeningDebtorsSection />
          </Card>

          <Card title="Invoice, quote and credit note numbers">
            <NumberingSection />
          </Card>
    </div>
  )
}

/** One card fails alone: the others go on working. */
function Card({ title, children }: { title: string; children: React.ReactNode }) {
  return <section><h2>{title}</h2><ErrorBoundary name={title}>{children}</ErrorBoundary></section>
}

function Logo({ url }: { url: string | null }) {
  const qc = useQueryClient(), file = useRef<HTMLInputElement>(null)
  const [problem, setProblem] = useState<string | null>(null)
  const save = useMutation({
    mutationFn: (body: { logoBase64: string; mimeType: string }) => apiClient.post("/api/v1/identity/tenants/me/logo", body),
    onSuccess: (_, body) => { void qc.invalidateQueries({ queryKey: PROFILE_KEY }); toast.success(body.logoBase64 ? "Logo saved." : "Logo removed.") },
    onError: e => setProblem(errorMessage(e, "The logo was not saved.")),
  })
  const choose = (f: File | undefined) => {
    setProblem(null)
    if (!f) return
    if (f.size > 200 * 1024) { setProblem("The logo is larger than 200 KB. Choose a smaller one."); return }
    const reader = new FileReader()
    reader.onload = () => save.mutate({ logoBase64: String(reader.result).split(",")[1], mimeType: f.type })
    reader.readAsDataURL(f)
  }
  return (
    <div className="logo">
      {url ? <img src={url} alt="Your logo" /> : <span className="none">No logo</span>}
      <div>
        <input ref={file} type="file" accept="image/png,image/jpeg,image/svg+xml" hidden onChange={e => { choose(e.target.files?.[0]); e.target.value = "" }} />
        <div className="buttons">
          <button type="button" className="hf-btn secondary" disabled={save.isPending} onClick={() => file.current?.click()}><Upload size={15} aria-hidden="true" />{save.isPending ? "Saving…" : url ? "Change logo" : "Add logo"}</button>
          {url && <button type="button" className="hf-btn secondary" disabled={save.isPending} onClick={() => save.mutate({ logoBase64: "", mimeType: "image/png" })}>Remove logo</button>}
        </div>
        <p>PNG, JPG or SVG, at most 200 KB. It is printed on your quotes and invoices.</p>
        {problem && <p role="alert" className="hf-say bad">{problem}</p>}
      </div>
    </div>
  )
}

function ProfileForm({ profile: p }: { profile: TenantProfile }) {
  const qc = useQueryClient()
  const form = useForm({
    initial: {
      name: p.companyName ?? "", phone: p.phone ?? "", vatNumber: p.vatNumber ?? "",
      street: p.address?.street ?? "", suburb: p.address?.suburb ?? "", city: p.address?.city ?? "", province: p.address?.province ?? "", postalCode: p.address?.postalCode ?? "",
      bankName: p.bankName ?? "", bankAccount: p.bankAccount ?? "", bankBranch: p.bankBranch ?? "", paymentTerms: p.paymentTerms ?? "",
    },
    check: v => ({
      name: !v.name.trim() ? "Enter the name of your company." : tooLong(v.name.trim(), 255), vatNumber: tooLong(v.vatNumber, 30), phone: tooLong(v.phone, 30),
      bankAccount: tooLong(v.bankAccount, 50), bankBranch: tooLong(v.bankBranch, 20), paymentTerms: tooLong(v.paymentTerms, 1000),
    }),
    save: async v => {
      await apiClient.put("/api/v1/identity/tenants/me", {
        name: v.name.trim(), phone: v.phone || null, vatNumber: v.vatNumber || null,
        address: { street: v.street, suburb: v.suburb, city: v.city, province: v.province, postalCode: v.postalCode },
        bankName: v.bankName || null, bankAccount: v.bankAccount || null, bankBranch: v.bankBranch || null, paymentTerms: v.paymentTerms || null,
      })
      void qc.invalidateQueries({ queryKey: PROFILE_KEY })
    },
  })
  return (
    <Form form={form} label="Company details">
      <Fields title="Company" hint={<>Email {p.email}, company code {p.slug}. Contact support to change these.</>}>
        <TextField label="Company name" required full autoComplete="organization" {...form.field("name")} />
        <TextField label="VAT number" hint="Leave it empty if you are not registered." {...form.field("vatNumber")} />
        <TextField label="Phone number" type="tel" autoComplete="tel" {...form.field("phone")} />
      </Fields>
      <Fields title="Address">
        <TextField label="Street" full autoComplete="address-line1" {...form.field("street")} />
        <TextField label="Suburb" {...form.field("suburb")} />
        <TextField label="City" {...form.field("city")} />
        <SelectField label="Province" none="Choose a province" options={PROVINCES} {...form.field("province")} />
        <TextField label="Postal code" inputMode="numeric" autoComplete="postal-code" {...form.field("postalCode")} />
      </Fields>
      <Fields title="Bank account and terms" hint="Printed on every invoice and payment request that you send.">
        <SelectField label="Bank" none="Choose a bank" options={BANKS} {...form.field("bankName")} />
        <TextField label="Account number" inputMode="numeric" {...form.field("bankAccount")} />
        <TextField label="Branch code" inputMode="numeric" {...form.field("bankBranch")} />
        <TextAreaField label="Payment terms" full placeholder="Payment due within 30 days of invoice date. EFT payments only." {...form.field("paymentTerms")} />
      </Fields>
      <FormActions form={form} save="Save company details" saved="Saved" />
    </Form>
  )
}

function BillingContactForm({ profile: p }: { profile: TenantProfile }) {
  const qc = useQueryClient()
  const form = useForm({
    initial: { billingContactName: p.billingContactName ?? "", billingEmail: p.billingEmail ?? "", billingPhone: p.billingPhone ?? "" },
    check: v => ({ billingEmail: !!v.billingEmail && !EMAIL.test(v.billingEmail.trim()) && "Enter an email address, for example accounts@company.co.za.", billingContactName: tooLong(v.billingContactName, 150), billingPhone: tooLong(v.billingPhone, 30) }),
    save: async v => {
      await apiClient.put("/api/v1/identity/tenants/me/billing-contact", { billingEmail: v.billingEmail.trim() || null, billingContactName: v.billingContactName.trim() || null, billingPhone: v.billingPhone.trim() || null })
      void qc.invalidateQueries({ queryKey: PROFILE_KEY })
    },
  })
  return (
    <Form form={form} label="Billing contact">
      <Fields hint="Invoices, receipts and notices about your subscription go here. Leave it empty to use the company's email address.">
        <TextField label="Name" full {...form.field("billingContactName")} />
        <TextField label="Email" type="email" {...form.field("billingEmail")} />
        <TextField label="Phone number" type="tel" {...form.field("billingPhone")} />
      </Fields>
      <FormActions form={form} save="Save billing contact" saved="Saved" />
    </Form>
  )
}
