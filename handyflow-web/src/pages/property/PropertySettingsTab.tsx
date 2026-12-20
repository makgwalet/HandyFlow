// Ledger accounts, grace days, automatic billing, reminder and digest settings.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { propertyApi, type LedgerSettings, type CommsSettings } from "../../api/propertyLedger.api"
import { lifecycleApi } from "../../api/propertyLifecycle.api"
import { signingApi } from "../../api/propertySigning.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import GlAuditPanel from "./GlAuditPanel"
import OwnerGlSettings from "./OwnerGlSettings"
import OwnerBackfillPanel from "./OwnerBackfillPanel"
import AccessCheckPanel from "./AccessCheckPanel"
import { Btn, Banner, Field, inp } from "./ui"

export default function PropertySettingsTab() {
  const qc = useQueryClient()
  const admin = usePermission("PROPERTY_ADMIN")
  const s = useQuery({ queryKey: ["property-settings"], queryFn: propertyApi.settings })
  const c = useQuery({ queryKey: ["property-comms-settings"], queryFn: propertyApi.commsSettings })
  const setup = usePermission("PROPERTY_SETUP")
  const wf = useQuery({ queryKey: ["property-lease-workflow"], queryFn: lifecycleApi.workflow })
  const toggleWf = useMutation({ mutationFn: (on: boolean) => lifecycleApi.setWorkflow(on), onSuccess: () => { toast.success("Saved."); qc.invalidateQueries({ queryKey: ["property-lease-workflow"] }) }, onError: e => toast.error(errorMessage(e, "Not saved.")) })
  const termsQ = useQuery({ queryKey: ["property-lease-terms"], queryFn: signingApi.terms })
  const [terms, setTerms] = useState<string | null>(null)
  const saveTerms = useMutation({ mutationFn: () => signingApi.saveTerms(terms ?? ""), onSuccess: () => { toast.success("Lease terms saved. Signed leases are not changed."); qc.invalidateQueries({ queryKey: ["property-lease-terms"] }); qc.invalidateQueries({ queryKey: ["property-signing"] }) }, onError: e => toast.error(errorMessage(e, "Not saved.")) })
  const [a, setA] = useState<LedgerSettings | null>(null); const [b, setB] = useState<CommsSettings | null>(null)
  useEffect(() => { if (s.data) setA(s.data) }, [s.data]); useEffect(() => { if (c.data) setB(c.data) }, [c.data])
  const save = useMutation({
    mutationFn: async () => { await propertyApi.saveSettings(a!); await propertyApi.saveCommsSettings(b!) },
    onSuccess: () => { toast.success("Settings saved."); qc.invalidateQueries({ queryKey: ["property-settings"] }); qc.invalidateQueries({ queryKey: ["property-comms-settings"] }) },
    onError: e => toast.error(errorMessage(e, "Settings were not saved.")),
  })
  if (!a || !b) return <div style={{ color: "var(--hf-text-faint)" }}>{s.isError || c.isError ? "Could not load settings." : "Loading…"}</div>
  const set = (k: keyof LedgerSettings, v: string | number | boolean) => setA({ ...a, [k]: v } as LedgerSettings)
  const setC = (k: keyof CommsSettings, v: string | boolean | null) => setB({ ...b, [k]: v } as CommsSettings)
  const dis = !admin
  return (
    <div style={{ maxWidth: 560 }}>
      {!admin && <Banner tone="info">You can look at these settings. Changing them needs admin permission.</Banner>}
      <h3 style={{ fontSize: 15 }}>Lease approval</h3>
      <label style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 4, fontSize: 14 }}><input type="checkbox" disabled={!setup || toggleWf.isPending} checked={!!wf.data?.enabled} onChange={e => toggleWf.mutate(e.target.checked)} /> New leases start as drafts, are reviewed and signed, and go live on their start date</label>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 14 }}>Leases already running are not affected. Billing and the deposit start when the lease goes live.</div>
      <h3 style={{ fontSize: 15 }}>Lease terms</h3>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 6 }}>Paste your own lease terms (the wording your attorney approved). They are printed in every lease document, under the schedule of rent and dates. Leave a blank line between paragraphs. Changing this never changes a lease that is already signed.</div>
      <textarea aria-label="Lease terms" disabled={!setup} value={terms ?? termsQ.data?.text ?? ""} onChange={e => setTerms(e.target.value)} rows={8} style={{ width: "100%", boxSizing: "border-box", padding: 8, border: "1px solid var(--hf-border)", borderRadius: 6, fontFamily: "inherit", fontSize: 13 }} />
      {setup && <div style={{ margin: "6px 0 14px" }}><Btn disabled={terms === null || saveTerms.isPending} onClick={() => saveTerms.mutate()}>Save lease terms</Btn></div>}
      <h3 style={{ fontSize: 15 }}>Rent and accounts</h3>
      <Field label="Days of grace before rent counts as overdue"><input type="number" min={0} max={60} disabled={dis} value={a.graceDays} onChange={e => set("graceDays", Number(e.target.value))} style={inp} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 14, fontSize: 14 }}><input type="checkbox" disabled={dis} checked={a.autoBilling} onChange={e => set("autoBilling", e.target.checked)} /> Bill rent automatically each month</label>
      {([["arAccountCode", "Rent owed by tenants (account code)"], ["rentAccountCode", "Rent income"], ["otherIncomeCode", "Other income"], ["vatAccountCode", "VAT payable"], ["depositAccountCode", "Deposits held for tenants"], ["depositInterestCode", "Deposit interest expense"]] as const).map(([k, label]) =>
        <Field key={k} label={label}><input disabled={dis} value={a[k]} onChange={e => set(k, e.target.value)} style={inp} maxLength={20} /></Field>)}
      <h3 style={{ fontSize: 15, marginTop: 20 }}>Emails</h3>
      <label style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 8, fontSize: 14 }}><input type="checkbox" disabled={dis} checked={b.remindersEnabled} onChange={e => setC("remindersEnabled", e.target.checked)} /> Send arrears reminders to tenants</label>
      <Field label="Remind after this many days late" hint="Separate with commas. Up to six steps, for example 3, 10, 21."><input disabled={dis} value={b.reminderSteps} onChange={e => setC("reminderSteps", e.target.value)} style={inp} maxLength={40} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "center", marginBottom: 14, fontSize: 14 }}><input type="checkbox" disabled={dis} checked={b.digestEnabled} onChange={e => setC("digestEnabled", e.target.checked)} /> Email me a weekly summary on Mondays</label>
      <Field label="Staff alerts go to" hint="Empty uses your account email."><input disabled={dis} type="email" value={b.notifyEmail ?? ""} onChange={e => setC("notifyEmail", e.target.value || null)} style={inp} /></Field>
      <Field label="Tenants reply to" hint="Empty uses your account email."><input disabled={dis} type="email" value={b.replyToEmail ?? ""} onChange={e => setC("replyToEmail", e.target.value || null)} style={inp} /></Field>
      {admin && <Btn disabled={save.isPending} onClick={() => save.mutate()}>{save.isPending ? "Saving…" : "Save settings"}</Btn>}
      <OwnerGlSettings />
      <OwnerBackfillPanel />
      <GlAuditPanel />
      <AccessCheckPanel />
    </div>
  )
}
