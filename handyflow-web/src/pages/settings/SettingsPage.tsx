// src/pages/settings/SettingsPage.tsx — all settings of the company and its applications: search, a section list, cards, one bar to save, and history.
// Which sections there are comes from the server (registry.api.ts). People and records have pages of their own and stand in the same list.
import { useMemo, useRef, useState } from "react"
import { Link, useSearchParams } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { ArrowRight, Upload } from "lucide-react"
import { apiClient } from "../../api/client"
import { ask } from "../../components/ui/ask"
import { EmptyState } from "../../components/ui/EmptyState"
import { ErrorBoundary, Part } from "../../components/ui/ErrorBoundary"
import { ErrorState } from "../../components/ui/ErrorState"
import { SelectField, TextField } from "../../components/ui/fields"
import { Skeleton } from "../../components/ui/Skeleton"
import { usePermission } from "../../hooks/usePermission"
import { lazyPage } from "../../lib/lazyPage"
import { errorMessage, toast } from "../../store/toast.store"
import { COMPANY, useDefinitions, type Card, type Section } from "./registry.api"
import { fieldId, places, search } from "./registry.logic"
import { ReviewBar } from "./ReviewBar"
import { SettingCard } from "./SettingCard"
import { useSettingChanges, type SettingChanges } from "./useSettingChanges"
import "./settings.css"

const TeamTab = lazyPage(() => import("./TeamTab"), "default")
const RecordsRetentionTab = lazyPage(() => import("./RecordsRetentionTab"), "default")

/** Lists and tools with their own endpoints. The server says who sees which, by these names. */
const SCREENS: Record<string, React.ComponentType> = {
  LOGO: Logo,
  VAT: lazyPage(() => import("./VatSettingsSection"), "default"),
  NUMBERING: lazyPage(() => import("./NumberingSection"), "default"),
  BRANCHES: lazyPage(() => import("./BranchesSection"), "default"),
  CUSTOM_FIELDS: lazyPage(() => import("./CustomFieldsSection"), "default"),
  SMS_LOG: lazyPage(() => import("./SmsLogSection"), "default"),
  ACCOUNTING_EXPORT: lazyPage(() => import("./AccountingExportSection"), "default"),
  OPENING_DEBTORS: lazyPage(() => import("./OpeningDebtorsSection"), "default"),
  ENTITIES: lazyPage(() => import("./EntitiesSection"), "default"),
  AUTOMATIC_APPROVALS: lazyPage(() => import("./AutomaticApprovalsSection"), "default"),
  API_KEYS: lazyPage(() => import("./ApiKeysSection"), "default"),
  PAYMENT_EVENTS: lazyPage(() => import("./PaymentEventsSection"), "default"),
}

/** The places in the list for what is not in the registry. */
const TEAM = { key: "team", title: "People and access" }, RECORDS = { key: "records", title: "Records and retention" }

export function SettingsPage() {
  const [params, setParams] = useSearchParams(), canSeeRecords = usePermission("RECORDS_READ"), manages = usePermission("PRIVACY_MANAGE"), audits = usePermission("AUDIT_READ"), canSeePrivacy = manages || audits
  const q = useDefinitions(), definitions = q.data
  const [words, setWords] = useState("")
  const asked = params.get("tab") ?? "", wanted = params.get("scope") ?? COMPANY
  const all = useMemo(() => definitions ? places(definitions) : [], [definitions])
  const scope = all.some(p => p.value === wanted) ? wanted : COMPANY, company = scope === COMPANY
  const settings = useMemo(() => definitions?.sections.flatMap(s => s.cards.flatMap(c => c.settings)) ?? [], [definitions])
  const changes = useSettingChanges(scope, settings)

  // At a branch only what a branch can have.
  const sections = useMemo(() => (definitions?.sections ?? []).map(s => company ? s : { ...s, cards: s.cards.map(c => ({ ...c, settings: c.settings.filter(x => x.perBranch) })).filter(c => c.settings.length > 0) }).filter(s => s.cards.length > 0), [definitions, company])
  const central = sections.filter(s => !s.module), applications = sections.filter(s => s.module)
  const after = central.findIndex(s => s.key === "structure"), split = after < 0 ? Math.min(central.length, 1) : after + 1
  const list: { key: string; title: string }[] = [...central.slice(0, split), ...(company ? [TEAM] : []), ...central.slice(split), ...(company && canSeeRecords ? [RECORDS] : [])]
  // Tab "company" is what old links say.
  const elsewhere = asked === TEAM.key || asked === RECORDS.key && canSeeRecords
  const known = [...list, ...applications], section = known.find(s => s.key === asked) ?? known[0]
  const found = words.trim() ? search(sections, words) : null

  // In the address, so that a link can open a section, and a place.
  const go = (tab: string, place = scope) => { const next: Record<string, string> = {}; if (tab !== "business") next.tab = tab; if (place !== COMPANY) next.scope = place; setParams(next, { replace: true }) }
  const open = (key: string) => { setWords(""); go(key) }
  const choosePlace = async (place: string) => {
    if (changes.list.length > 0 && !await ask({ title: "Leave these changes?", text: "What you changed for this place is not saved, and is not for another place.", yes: "Discard the changes", no: "Stay here", danger: true })) return
    changes.discard(); setWords(""); go(section?.key ?? "", place)
  }
  const show = (key: string) => {
    const home = sections.find(s => s.cards.some(c => c.settings.some(x => x.key === key)))
    if (home) open(home.key)
    // After the section is on the page.
    setTimeout(() => { const el = document.getElementById(fieldId(key)); el?.scrollIntoView?.({ block: "center" }); el?.focus() }, 50)
  }
  const name = all.find(p => p.value === scope)?.label.trim() ?? ""
  const item = (s: { key: string; title: string }) => <li key={s.key}><button type="button" aria-current={!found && section?.key === s.key ? "page" : undefined} onClick={() => open(s.key)}>{s.title}</button></li>

  return (
    <div className="hf-settings">
      <h1>Settings</h1>
      <div className="top">
        <TextField label="Search all settings" type="search" placeholder="For example reminders, VAT, dip tolerance" value={words} onChange={setWords} />
        {all.length > 1 && <SelectField label="Settings of" value={scope} options={all} onChange={v => void choosePlace(v)} />}
      </div>
      <div className="columns">
        <nav aria-label="Settings">
          <ul>{list.map(item)}</ul>
          {applications.length > 0 && <><h2>Application settings</h2><ul>{applications.map(item)}</ul></>}
          {company && definitions && <ul className="more">{canSeePrivacy && <li><Link to="/settings/privacy">Privacy and data<ArrowRight size={14} aria-hidden="true" /></Link></li>}<li><Link to="/billing">Billing<ArrowRight size={14} aria-hidden="true" /></Link></li><li><Link to="/billing/marketplace">Browse more applications<ArrowRight size={14} aria-hidden="true" /></Link></li></ul>}
        </nav>
        <div className="centre">
          {!company && <p className="hf-say info">{name} can have its own value for these. Everything else is the same for the whole company.</p>}
          {found ? <Found sections={found} scope={scope} changes={changes} onOpen={open} />
            : !definitions && !elsewhere ? q.isError ? <ErrorState title="The settings could not be loaded" error={q.error} retrying={q.isFetching} onRetry={() => void q.refetch()} /> : <Skeleton shape="form" count={6} label="Loading settings" />
              : section?.key === TEAM.key ? <Part name={TEAM.title} shape="form" resetKey="team"><TeamTab /></Part>
                : section?.key === RECORDS.key && canSeeRecords ? <Part name={RECORDS.title} shape="form" resetKey="records"><RecordsRetentionTab /></Part>
                  : <SectionCards section={sections.find(s => s.key === section?.key)} scope={scope} changes={changes} />}
        </div>
      </div>
      <ReviewBar changes={changes} where={company ? "" : name} onWrong={show} />
    </div>
  )
}

function SectionCards({ section, scope, changes }: { section?: Section; scope: string; changes: SettingChanges }) {
  const v = changes.values
  if (!section) return <EmptyState title="No settings for you here" text="Your role does not cover any settings. Ask an administrator of your company." />
  if (v.isError) return <ErrorState title="The values could not be loaded" error={v.error} retrying={v.isFetching} onRetry={() => void v.refetch()} />
  if (!v.data) return <Skeleton shape="form" count={6} label="Loading settings" />
  return (
    <div className="cards">
      {section.readOnly && <p className="hf-say warn">You can look at these but not change them until the subscription is paid.</p>}
      {section.cards.map(c => c.screen ? <Screen key={c.key} card={c} /> : <SettingCard key={c.key} card={c} scope={scope} changes={changes} />)}
    </div>
  )
}

function Found({ sections, scope, changes, onOpen }: { sections: Section[]; scope: string; changes: SettingChanges; onOpen: (key: string) => void }) {
  const n = sections.reduce((sum, s) => sum + s.cards.reduce((m, c) => m + (c.screen ? 1 : c.settings.length), 0), 0)
  return (
    <div className="cards">
      <p role="status" className="help">{n === 0 ? "Nothing found. Try another word, or one word less." : `${n} found`}</p>
      {sections.map(s => <div key={s.key} className="cards"><h2 className="where"><button type="button" onClick={() => onOpen(s.key)}>{s.title}</button></h2>
        {s.cards.map(c => c.screen ? <section key={c.key}><h2>{c.title}</h2><button type="button" className="hf-btn secondary" onClick={() => onOpen(s.key)}>Open {c.title}</button></section>
          : <SettingCard key={c.key} card={c} scope={scope} changes={changes} />)}</div>)}
    </div>
  )
}

/** One card fails alone: the others go on working. */
function Screen({ card }: { card: Card }) {
  const Is = SCREENS[card.screen ?? ""]
  if (!Is) return null   // made by a newer server than this page
  return <section aria-label={card.title}><h2>{card.title}</h2>{card.help && <p className="help">{card.help}</p>}<ErrorBoundary name={card.title}><Is /></ErrorBoundary></section>
}

function Logo() {
  const qc = useQueryClient(), file = useRef<HTMLInputElement>(null)
  const profile = useQuery<{ logoUrl: string | null }>({ queryKey: ["tenant-profile"], staleTime: 0, queryFn: async () => (await apiClient.get("/api/v1/identity/tenants/me")).data })
  const url = profile.data?.logoUrl ?? null
  const [problem, setProblem] = useState<string | null>(null)
  const save = useMutation({
    mutationFn: (body: { logoBase64: string; mimeType: string }) => apiClient.post("/api/v1/identity/tenants/me/logo", body),
    onSuccess: (_, body) => { void qc.invalidateQueries({ queryKey: ["tenant-profile"] }); toast.success(body.logoBase64 ? "Logo saved." : "Logo removed.") },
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
        <p>PNG, JPG or SVG, at most 200 KB.</p>
        {problem && <p role="alert" className="hf-say bad">{problem}</p>}
      </div>
    </div>
  )
}
