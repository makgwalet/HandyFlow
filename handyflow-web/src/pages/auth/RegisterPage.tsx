// src/pages/auth/RegisterPage.tsx — signing up in three short steps. Four things about the person, two questions about the business, then up to three modules.
// The kinds of business, sizes, texts and prices come from the server; nothing is ticked beforehand.
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { Search } from 'lucide-react'
import { signupApi, type SignupOptions } from '../../api/account.api'
import { useModuleCatalogue, type CatalogueModule } from '../../navigation/moduleCatalogue'
import { ModuleIcon } from '../billing/parts'
import { PasswordField, SelectField, TextField, TickField } from '../../components/ui/fields'
import { Skeleton } from '../../components/ui/Skeleton'
import { codeOf } from './errorCode'
import { AuthPage, StepTitle, Wrong } from './parts'
import { coreNames, emailLooksRight, priceLabel, sizeLabel, sortForBusiness, soldModules } from './signupModules'
import { useStartSession } from './useSession'

const STEPS = ['You', 'Your business', 'Modules']

export function RegisterPage() {
  const start = useStartSession()
  const [step, setStep] = useState(0)
  const [me, setMe] = useState({ fullName: '', email: '', password: '', businessName: '', phone: '' })
  const [businessType, setBusinessType] = useState('')
  const [sizeBand, setSizeBand] = useState('')
  const [modules, setModules] = useState<string[]>([])
  const [agreed, setAgreed] = useState(false)
  const [news, setNews] = useState<Record<string, boolean>>({})
  const [tried, setTried] = useState(false)
  const [left, setLeft] = useState<Record<string, boolean>>({})

  const options = useQuery<SignupOptions>({ queryKey: ['signup-options'], queryFn: signupApi.options, staleTime: 5 * 60 * 1000 })
  const catalogue = useModuleCatalogue()
  const o = options.data
  // Checked when the person leaves the box; what was wrong goes away while they type.
  const set = (k: keyof typeof me) => (v: string) => { setMe(m => ({ ...m, [k]: v })); setLeft(l => ({ ...l, [k]: false })) }
  const leave = (k: keyof typeof me) => () => setLeft(l => ({ ...l, [k]: !!me[k] }))

  const register = useMutation({
    mutationFn: () => signupApi.register({ ...me, fullName: me.fullName.trim(), email: me.email.trim(), businessName: me.businessName.trim(), phone: me.phone.trim() || undefined, businessType, sizeBand, moduleKeys: modules, acceptedDocuments: o!.documents.map(d => d.id), marketing: news }),
    onSuccess: r => start(r.session),
    onError: e => { if (codeOf(e) === 'VERSION_CONFLICT') { setAgreed(false); void options.refetch() } },
  })

  const wrong = {
    fullName: me.fullName.trim() ? null : 'Enter your name.',
    email: emailLooksRight(me.email) ? null : 'Enter your email address, for example thandi@business.co.za.',
    password: me.password.length >= 8 ? null : 'Use at least 8 characters.',
    businessName: me.businessName.trim().length >= 2 ? null : 'Enter the name of your business.',
  }
  const bad = (k: keyof typeof wrong) => tried || left[k] ? wrong[k] : null
  const go = (to: number) => { setTried(false); register.reset(); setStep(to); window.scrollTo(0, 0) }

  const next = (e: FormEvent) => {
    e.preventDefault()
    const right = step === 0 ? Object.values(wrong).every(w => !w) : step === 1 ? !!businessType && !!sizeBand : agreed && !!o
    if (!right) {
      setTried(true)
      // To the first thing that needs an answer.
      setTimeout(() => (document.querySelector('.hf-auth [aria-invalid="true"], .hf-auth .hf-choice input:required:invalid, .hf-auth .hf-tick input:required:invalid') as HTMLElement | null)?.focus(), 0)
      return
    }
    if (step < 2) go(step + 1); else register.mutate()
  }
  const chosenType = o?.businessTypes.find(b => b.code === businessType)

  return (
    <AuthPage wide={step === 2}>
      <ol className="hf-steps" aria-label="Steps">{STEPS.map((s, i) => <li key={s} className={i <= step ? 'on' : undefined} aria-current={i === step ? 'step' : undefined}>{s}</li>)}</ol>
      <form className="hf-form" onSubmit={next} noValidate>
        {step === 0 && <>
          <StepTitle>Start your free trial</StepTitle>
          <p className="lead">{o ? `Free for ${o.trialDays} days. ` : ''}No card needed.</p>
          <TextField label="Your name and surname" autoComplete="name" value={me.fullName} onChange={set('fullName')} onBlur={leave('fullName')} problem={bad('fullName')} required />
          <TextField label="Work email" type="email" autoComplete="email" value={me.email} onChange={set('email')} onBlur={leave('email')} problem={bad('email')} hint="You sign in with this." required />
          <PasswordField autoComplete="new-password" value={me.password} onChange={set('password')} onBlur={leave('password')} problem={bad('password')} hint="At least 8 characters." maxLength={72} required />
          <TextField label="Business name" autoComplete="organization" value={me.businessName} onChange={set('businessName')} onBlur={leave('businessName')} problem={bad('businessName')} required />
        </>}

        {step === 1 && <>
          <StepTitle>About {me.businessName.trim()}</StepTitle>
          <OptionsMissing query={options} />
          {o && <>
            <SelectField label="What kind of business is it?" none="Choose one" options={o.businessTypes.map(b => ({ value: b.code, label: b.label }))} value={businessType} onChange={setBusinessType} required
              problem={tried && !businessType ? 'Choose the kind that fits best.' : null} />
            <fieldset aria-describedby={tried && !sizeBand ? 'size-hint size-bad' : 'size-hint'}>
              <legend>How many people work in the business?</legend>
              <span className="hint" id="size-hint">Count everybody: office staff, drivers, operators and field workers, also those who will never sign in. We use it for your setup steps. It does not change the price.</span>
              <div className="hf-choices">
                {o.sizeBands.map(b => <label key={b} className="hf-choice"><input type="radio" name="size" value={b} checked={sizeBand === b} onChange={() => setSizeBand(b)} required /><span>{sizeLabel(b)}</span></label>)}
              </div>
              {tried && !sizeBand && <span className="problem" id="size-bad">Choose a number. An estimate is fine.</span>}
            </fieldset>
            {sizeBand === '250+' && <div className="hf-say info">For a company of your size we can help with the setup. Email <a href="mailto:support@handyflow.co.za?subject=Setting%20up%20HandyFlow">support@handyflow.co.za</a> for a call, or simply carry on by yourself.</div>}
            <TextField label="Phone number (optional)" type="tel" autoComplete="tel" value={me.phone} onChange={set('phone')} maxLength={50} />
          </>}
        </>}

        {step === 2 && <>
          <StepTitle>What do you want to try?</StepTitle>
          <p className="lead">Choose up to {o?.mostModules ?? 3}, free for {o?.trialDays ?? 30} days. {coreNames(catalogue.data)} come with every module. You can add others later.</p>
          {catalogue.data
            ? <Modules all={catalogue.data} suggested={chosenType?.suggested ?? []} kind={chosenType?.label} most={o?.mostModules ?? 3} chosen={modules} choose={setModules} />
            : <OptionsMissing query={catalogue} />}
          <OptionsMissing query={options} />
          {o && <>
            <TickField checked={agreed} onChange={setAgreed} required problem={tried && !agreed ? 'You need to accept both to continue.' : null} label={<>
              I accept the <Link to="/terms" target="_blank">Terms of Service<span className="hf-sr-only"> (opens in a new tab)</span></Link> and the <Link to="/privacy" target="_blank">Privacy Policy<span className="hf-sr-only"> (opens in a new tab)</span></Link>.
                {o.documents.some(d => d.placeholder) && <span className="hint"> These are not final yet. You will be asked again when they are.</span>}</>} />
            <fieldset>
              <legend>News from HandyFlow (optional)</legend>
              {o.marketing.map(m => <TickField key={m.code} label={m.wording} checked={!!news[m.code]} onChange={on => setNews(n => ({ ...n, [m.code]: on }))} />)}
              <span className="hint">You can change this at any time in your profile.</span>
            </fieldset>
          </>}
          <Wrong error={register.error} />
          {codeOf(register.error) === 'ACCOUNT_EXISTS' && <p><Link to="/login">Go to sign in</Link></p>}
        </>}

        <div className="hf-form-actions">
          {step > 0 && <button type="button" className="hf-btn secondary" onClick={() => go(step - 1)}>Back</button>}
          <button type="submit" className="hf-btn primary" disabled={register.isPending || (step === 1 && !o)}>{step < 2 ? 'Continue' : register.isPending ? 'Creating your account…' : 'Start free trial'}</button>
        </div>
        {step === 0 && <p className="hint">Do you have an account? <Link to="/login">Sign in</Link></p>}
      </form>
    </AuthPage>
  )
}

function OptionsMissing({ query }: { query: { data?: unknown; isError: boolean; isFetching: boolean; refetch: () => unknown } }) {
  if (query.data) return null
  if (query.isError && !query.isFetching) return <div role="alert" className="hf-say bad">This page could not be loaded completely. <button type="button" className="hf-btn secondary" onClick={() => void query.refetch()}>Try again</button></div>
  return <Skeleton shape="form" count={2} />
}

/** The ones that fit the kind of business first; the rest behind a button, with a box to search. Checkboxes, so that a keyboard and a screen reader can use them. */
function Modules({ all, suggested, kind, most, chosen, choose }: { all: CatalogueModule[]; suggested: string[]; kind: string | undefined; most: number; chosen: string[]; choose: (keys: string[]) => void }) {
  const [more, setMore] = useState(false)
  const [words, setWords] = useState('')
  const { fits, others } = sortForBusiness(soldModules(all), suggested)
  const everything = more || fits.length === 0   // nothing to suggest: show the list at once
  const found = others.filter(m => `${m.name} ${m.shortName} ${m.summary ?? ''}`.toLowerCase().includes(words.trim().toLowerCase()))
  const full = chosen.length >= most
  const card = (m: CatalogueModule) => {
    const on = chosen.includes(m.key)
    return (
      <label key={m.key} className="hf-choice">
        <input type="checkbox" checked={on} disabled={!on && full} onChange={() => choose(on ? chosen.filter(k => k !== m.key) : [...chosen, m.key])} />
        <span><ModuleIcon module={m} /><span><strong>{m.shortName}</strong>{m.summary && <small>{m.summary}</small>}<small className="price">{priceLabel(m.monthlyPrice, m.free)}</small></span></span>
      </label>
    )
  }
  return <>
    {fits.length > 0 && <fieldset><legend>{kind ? `Often used: ${kind.toLowerCase()}` : 'Often used'}</legend><div className="hf-mods">{fits.map(card)}</div></fieldset>}
    {everything ? (
      <fieldset>
        <legend>{fits.length > 0 ? 'All other modules' : 'All modules'}</legend>
        <TextField label="Search modules" type="search" value={words} onChange={setWords} />
        <div className="hf-mods">{found.map(card)}</div>
        {found.length === 0 && <p role="status">Nothing found for "{words}".</p>}
      </fieldset>
    ) : <div><button type="button" className="hf-btn secondary" onClick={() => setMore(true)}><Search size={15} aria-hidden="true" />Show all {others.length} other modules</button></div>}
    <p role="status" className="hint">{chosen.length === 0 ? 'Nothing chosen yet. You may also choose later.' : `${chosen.length} of ${most} chosen.${full ? ' Take one away to choose another.' : ''}`}</p>
  </>
}
