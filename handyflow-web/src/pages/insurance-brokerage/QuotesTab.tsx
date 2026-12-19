// Quote requests, the quotes insurers gave, a side-by-side comparison, and each insurer's product list.
// Everything is typed by staff; nothing is fetched from insurers. The lowest premium is marked within a payment frequency only, and the screen says
// a lower premium is not automatically better. Accepting a quote creates a quote-status policy: nothing is bound, activated, invoiced or posted.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick, money } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import {
  FREQUENCIES, LINES, NOT_BETTER_NOTE, STATUS_TONE, STEPS, declineProblem, labelOf, lowestPremiumKeys, moveBody, nextMoves, productProblem, quoteBody, quoteProblem,
  quotesEditable, requestProblem, requestsLine, validityText, expired, type QuoteForm,
} from "./quotes.logic"

interface R { id: string; clientId: string; clientName: string; lineOfBusiness: string; description: string; status: string; acceptedQuoteId: string | null; policyId: string | null; outcomeNote: string | null; quoteCount: number }
interface Q { id: string; insurerId: string; insurerName: string; productName: string | null; premium: number; frequency: string; excess: number | null; sumInsured: number | null; receivedOn: string; validUntil: string | null; limits: string | null; exclusions: string | null; conditions: string | null; benefits: string | null; adviserNote: string | null }
interface P { id: string; insurerId: string; insurerName: string; name: string; lineOfBusiness: string; notes: string | null; active: boolean }
interface Snap { version: number; presented: boolean; createdAt: string; snapshot: string }

const todayIso = () => new Date().toISOString().slice(0, 10)
const statusText = (s: string) => labelOf(STEPS, s)

export default function QuotesTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [creating, setCreating] = useState(false), [open, setOpen] = useState<R | null>(null), [products, setProducts] = useState(false)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-quote-requests", status], queryFn: async () => (await apiClient.get(`${BASE}/quote-requests`, { params: status ? { status } : {} })).data as R[] })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-quote-requests"] })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>
          {STEPS.map(([c, l]) => <option key={c} value={c}>{l}</option>)}
        </select>{" "}
        <Btn onClick={() => setProducts(true)}>Products</Btn>{" "}
        {canWrite && <Btn kind="primary" onClick={() => setCreating(true)}>Request quotes</Btn>}
      </>}>Quotes</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{isLoading || isError ? "" : requestsLine(rows)} Figures are typed by your staff from what insurers send. Nothing is fetched from insurers.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the quote requests. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No quote requests to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Client</th><th style={th}>For</th><th style={th}>Quotes</th><th style={th}>Step</th><th /></tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.id}>
                <td style={td}>{r.clientName}</td>
                <td style={td}>{r.description}<div style={muted}>{labelOf(LINES, r.lineOfBusiness)}</div></td>
                <td style={td}>{r.quoteCount}</td>
                <td style={td}><Pill tone={STATUS_TONE[r.status] ?? "neutral"}>{statusText(r.status)}</Pill>{r.outcomeNote && <div style={muted}>{r.outcomeNote}</div>}</td>
                <td style={{ ...td, textAlign: "right" }}><Btn small onClick={() => setOpen(r)}>Open</Btn></td>
              </tr>))}</tbody></table>)}
      </div>
      {creating && <RequestDialog onClose={() => setCreating(false)} onSaved={refresh} />}
      {open && <RequestView r={open} canWrite={canWrite} onClose={() => { setOpen(null); refresh() }} />}
      {products && <ProductsDialog canWrite={canWrite} onClose={() => setProducts(false)} />}
    </div>
  )
}

export function RequestDialog({ clientId, onClose, onSaved }: { clientId?: string; onClose: () => void; onSaved: () => void }) {
  const { clients } = useLookups()
  const [f, setF] = useState({ clientId: clientId ?? "", lineOfBusiness: "", description: "" }), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/quote-requests`, { clientId: f.clientId, lineOfBusiness: f.lineOfBusiness, description: f.description.trim() }),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = requestProblem(f)
  return (
    <Dialog title="Request quotes" onClose={onClose} width={500}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Pick label="Client" value={f.clientId} onChange={v => setF({ ...f, clientId: v })} blank="Choose a client" options={clients.filter(c => !clientId || c.id === clientId).map(c => [c.id, c.clientName] as const)} />
      <Pick label="Type of cover" value={f.lineOfBusiness} onChange={v => setF({ ...f, lineOfBusiness: v })} blank="Choose a type of cover" options={LINES.map(([c, l]) => [c, l] as const)} />
      <Input label="What is to be insured" value={f.description} onChange={v => setF({ ...f, description: v })} />
      <div style={muted}>Do not record identity numbers here.</div>
      {f.description && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function RequestView({ r, canWrite, onClose }: { r: R; canWrite: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const [adding, setAdding] = useState<Q | "new" | null>(null), [moving, setMoving] = useState<{ to: string; label: string; needs: string | null } | null>(null), [saved, setSaved] = useState(false)
  const [live, setLive] = useState(r)
  const today = todayIso()
  const quotes = useQuery({ queryKey: ["ib-quotes", r.id], queryFn: async () => (await apiClient.get(`${BASE}/quote-requests/${r.id}/quotes`)).data as Q[] })
  const comps = useQuery({ queryKey: ["ib-quote-comps", r.id], queryFn: async () => (await apiClient.get(`${BASE}/quote-requests/${r.id}/comparisons`)).data as Snap[] })
  const refreshAll = () => { qc.invalidateQueries({ queryKey: ["ib-quotes", r.id] }); qc.invalidateQueries({ queryKey: ["ib-quote-comps", r.id] }); qc.invalidateQueries({ queryKey: ["ib-quote-requests"] }) }
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/quote-requests/${r.id}/comparisons`),
    onSuccess: () => { toast.success("Comparison saved"); setSaved(true); refreshAll() },
    onError: async x => toast.error(await errorText(x, "Could not save the comparison")),
  })
  const list = quotes.data ?? []
  const lowest = lowestPremiumKeys(list)
  const editable = canWrite && quotesEditable(live.status)
  const moves = canWrite ? nextMoves(live.status) : []
  return (
    <Dialog title={`${live.clientName}: ${live.description}`} onClose={onClose} width={980}
      footer={<><Btn onClick={onClose}>Close</Btn></>}>
      <div style={{ marginBottom: 8 }}><Pill tone={STATUS_TONE[live.status] ?? "neutral"}>{statusText(live.status)}</Pill> <span style={muted}>{labelOf(LINES, live.lineOfBusiness)}</span></div>
      {live.status === "ACCEPTED" && <div style={{ ...muted, marginBottom: 8 }}>A quote-status policy was created from the accepted quote. It is not bound or active, and nothing was invoiced or posted. Open it under Policies.</div>}
      <div style={{ marginBottom: 8 }}>
        {editable && <><Btn small kind="primary" onClick={() => setAdding("new")}>Add a quote</Btn>{" "}</>}
        {canWrite && live.status === "RECEIVED" && list.length > 0 && <><Btn small disabled={save.isPending} onClick={() => save.mutate()}>Save this comparison</Btn>{" "}</>}
        {moves.map(m => <span key={m.to}><Btn small onClick={() => setMoving(m)}>{m.label}</Btn>{" "}</span>)}
      </div>
      {quotes.isError ? <Empty>Could not load the quotes. Please try again.</Empty> : quotes.isLoading ? <Empty>Loading…</Empty> : list.length === 0 ? <Empty>No quotes yet.</Empty> : (
        <div style={{ overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Insurer</th><th style={{ ...th, textAlign: "right" }}>Premium</th><th style={{ ...th, textAlign: "right" }}>Excess</th><th style={{ ...th, textAlign: "right" }}>Sum insured</th><th style={th}>Validity</th><th style={th}>Terms</th><th /></tr></thead>
            <tbody>{list.map(q => (
              <tr key={q.id} style={lowest.has(q.id) ? { background: "var(--color-surface-alt, rgba(0,0,0,0.04))" } : undefined}>
                <td style={td}>{q.insurerName}{q.productName && <div style={muted}>{q.productName}</div>}</td>
                <td style={{ ...td, textAlign: "right" }}>{money(q.premium)}<div style={muted}>{labelOf(FREQUENCIES, q.frequency).toLowerCase()}</div>{lowest.has(q.id) && <Pill tone="info">Lowest premium</Pill>}</td>
                <td style={{ ...td, textAlign: "right" }}>{q.excess != null ? money(q.excess) : ""}</td>
                <td style={{ ...td, textAlign: "right" }}>{q.sumInsured != null ? money(q.sumInsured) : ""}</td>
                <td style={td}>{validityText(q.validUntil, today)}{expired(q.validUntil, today) && <div><Pill tone="warning">Expired</Pill></div>}<div style={muted}>Received {day(q.receivedOn)}</div></td>
                <td style={td}>{[["Limits", q.limits], ["Exclusions", q.exclusions], ["Conditions", q.conditions], ["Benefits", q.benefits], ["Note", q.adviserNote]].filter(([, v]) => v).map(([k, v]) => <div key={k as string} style={muted}><b>{k}:</b> {v}</div>)}</td>
                <td style={{ ...td, textAlign: "right" }}>{editable && <Btn small onClick={() => setAdding(q)}>Edit</Btn>}</td>
              </tr>))}</tbody></table>
          {lowest.size > 0 && <div style={{ ...muted, marginTop: 6 }}>The lowest premium is marked only among quotes paid at the same frequency. {NOT_BETTER_NOTE}</div>}
        </div>)}
      {(comps.data ?? []).length > 0 && <div style={{ ...muted, marginTop: 10 }}>Saved comparisons: {(comps.data ?? []).map(c => `version ${c.version}${c.presented ? " (shown to client)" : ""} on ${day(c.createdAt)}`).join("; ")}. A saved comparison is a frozen copy and does not change if a quote is edited later.{saved ? " Saved." : ""}</div>}
      {adding && <QuoteDialog requestId={r.id} q={adding === "new" ? null : adding} onClose={() => setAdding(null)} onSaved={refreshAll} />}
      {moving && <MoveDialog r={live} quotes={list} m={moving} onClose={() => setMoving(null)} onDone={to => { setLive({ ...live, status: to }); refreshAll() }} />}
    </Dialog>
  )
}

function QuoteDialog({ requestId, q, onClose, onSaved }: { requestId: string; q: Q | null; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const { insurers } = useLookups()
  const [f, setF] = useState<QuoteForm>(q
    ? { insurerId: q.insurerId, productId: "", premium: String(q.premium), frequency: q.frequency, excess: q.excess != null ? String(q.excess) : "", sumInsured: q.sumInsured != null ? String(q.sumInsured) : "", receivedOn: q.receivedOn, validUntil: q.validUntil ?? "", limits: q.limits ?? "", exclusions: q.exclusions ?? "", conditions: q.conditions ?? "", benefits: q.benefits ?? "", adviserNote: q.adviserNote ?? "" }
    : { insurerId: "", productId: "", premium: "", frequency: "", excess: "", sumInsured: "", receivedOn: today, validUntil: "", limits: "", exclusions: "", conditions: "", benefits: "", adviserNote: "" })
  const [err, setErr] = useState("")
  const prods = useQuery({ queryKey: ["ib-products-active", f.insurerId], enabled: !q && !!f.insurerId, queryFn: async () => (await apiClient.get(`${BASE}/products`, { params: { insurerId: f.insurerId, activeOnly: true } })).data as P[] })
  const set = (k: keyof QuoteForm) => (v: string) => setF(k === "insurerId" ? { ...f, insurerId: v, productId: "" } : { ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => q ? apiClient.put(`${BASE}/quotes/${q.id}`, quoteBody(f)) : apiClient.post(`${BASE}/quote-requests/${requestId}/quotes`, quoteBody(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = quoteProblem(f, today, !q)
  return (
    <Dialog title={q ? "Edit quote" : "Add a quote"} onClose={onClose} width={560}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!q && <>
        <Pick label="Insurer" value={f.insurerId} onChange={set("insurerId")} blank="Choose an insurer" options={insurers.filter(i => i.active).map(i => [i.id, i.name] as const)} />
        <Pick label="Product (optional)" value={f.productId} onChange={set("productId")} blank="Not from the product list" options={(prods.data ?? []).map(p => [p.id, p.name] as const)} />
      </>}
      <Input label="Premium" type="number" value={f.premium} onChange={set("premium")} />
      <Pick label="Paid" value={f.frequency} onChange={set("frequency")} blank="Choose how often" options={FREQUENCIES.map(([c, l]) => [c, l] as const)} />
      <Input label="Excess (optional)" type="number" value={f.excess} onChange={set("excess")} />
      <Input label="Sum insured (optional)" type="number" value={f.sumInsured} onChange={set("sumInsured")} />
      <Input label="Date received" type="date" value={f.receivedOn} onChange={set("receivedOn")} />
      <Input label="Valid until (optional)" type="date" value={f.validUntil} onChange={set("validUntil")} />
      <Input label="Limits (optional)" value={f.limits} onChange={set("limits")} />
      <Input label="Exclusions (optional)" value={f.exclusions} onChange={set("exclusions")} />
      <Input label="Conditions (optional)" value={f.conditions} onChange={set("conditions")} />
      <Input label="Benefits (optional)" value={f.benefits} onChange={set("benefits")} />
      <Input label="Your note (optional)" value={f.adviserNote} onChange={set("adviserNote")} />
      <div style={muted}>Type what the insurer sent. Nothing is checked against the insurer. Do not record identity numbers.</div>
      {f.premium && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function MoveDialog({ r, quotes, m, onClose, onDone }: { r: R; quotes: Q[]; m: { to: string; label: string; needs: string | null }; onClose: () => void; onDone: (to: string) => void }) {
  const today = todayIso()
  const [quoteId, setQuoteId] = useState(""), [note, setNote] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/quote-requests/${r.id}/move`, moveBody(m.to, quoteId, note)),
    onSuccess: () => { toast.success("Saved"); onDone(m.to); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = m.needs === "quote" ? (quoteId ? null : "Choose the quote the client accepted") : m.needs === "note" ? declineProblem(note) : null
  return (
    <Dialog title={m.label} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {m.needs === "quote" && <>
        <Pick label="Accepted quote" value={quoteId} onChange={setQuoteId} blank="Choose a quote"
          options={quotes.filter(q => !expired(q.validUntil, today)).map(q => [q.id, `${q.insurerName} · ${money(q.premium)} ${labelOf(FREQUENCIES, q.frequency).toLowerCase()}`] as const)} />
        <div style={muted}>This creates a policy in quote status from the accepted quote. Nothing is bound, activated, invoiced or posted.</div>
      </>}
      {m.needs === "note" && <Input label="Why did the client decline?" value={note} onChange={setNote} autoFocus />}
      {!m.needs && <div style={muted}>Move this request to "{statusText(m.to)}".</div>}
      {m.needs === "note" && note && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function ProductsDialog({ canWrite, onClose }: { canWrite: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const { insurers } = useLookups()
  const [editing, setEditing] = useState<P | "new" | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-products"], queryFn: async () => (await apiClient.get(`${BASE}/products`)).data as P[] })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-products"] })
  const toggle = useMutation({
    mutationFn: (p: P) => apiClient.post(`${BASE}/products/${p.id}/${p.active ? "off" : "on"}`),
    onSuccess: refresh,
    onError: async x => toast.error(await errorText(x, "Could not save")),
  })
  const rows = data ?? []
  return (
    <Dialog title="Insurer products" onClose={onClose} width={720} footer={<Btn onClick={onClose}>Close</Btn>}>
      <div style={{ marginBottom: 8 }}>{canWrite && <Btn small kind="primary" onClick={() => setEditing("new")}>Add a product</Btn>} <span style={muted}>A name and type of cover for each product an insurer offers. Nothing is priced here.</span></div>
      {isError ? <Empty>Could not load the products. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No products yet.</Empty> : (
        <table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Insurer</th><th style={th}>Product</th><th style={th}>Cover</th><th style={th}>Status</th><th /></tr></thead>
          <tbody>{rows.map(p => (
            <tr key={p.id}>
              <td style={td}>{p.insurerName}</td>
              <td style={td}>{p.name}{p.notes && <div style={muted}>{p.notes}</div>}</td>
              <td style={td}>{labelOf(LINES, p.lineOfBusiness)}</td>
              <td style={td}><Pill tone={p.active ? "success" : "neutral"}>{p.active ? "On" : "Off"}</Pill></td>
              <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && <><Btn small onClick={() => setEditing(p)}>Edit</Btn>{" "}<Btn small onClick={() => toggle.mutate(p)}>{p.active ? "Switch off" : "Switch on"}</Btn></>}</td>
            </tr>))}</tbody></table>)}
      {editing && <ProductDialog p={editing === "new" ? null : editing} insurers={insurers.filter(i => i.active).map(i => [i.id, i.name] as const)} onClose={() => setEditing(null)} onSaved={refresh} />}
    </Dialog>
  )
}

function ProductDialog({ p, insurers, onClose, onSaved }: { p: P | null; insurers: (readonly [string, string])[]; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ insurerId: p?.insurerId ?? "", name: p?.name ?? "", lineOfBusiness: p?.lineOfBusiness ?? "", notes: p?.notes ?? "" }), [err, setErr] = useState("")
  const body = () => ({ insurerId: f.insurerId, name: f.name.trim(), lineOfBusiness: f.lineOfBusiness, notes: f.notes.trim() || null })
  const save = useMutation({
    mutationFn: () => p ? apiClient.put(`${BASE}/products/${p.id}`, body()) : apiClient.post(`${BASE}/products`, body()),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = (!p && !f.insurerId) ? "Choose the insurer" : productProblem(f.name, f.lineOfBusiness, f.notes)
  return (
    <Dialog title={p ? "Edit product" : "Add a product"} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!p && <Pick label="Insurer" value={f.insurerId} onChange={v => setF({ ...f, insurerId: v })} blank="Choose an insurer" options={insurers} />}
      <Input label="Product name" value={f.name} onChange={v => setF({ ...f, name: v })} />
      <Pick label="Type of cover" value={f.lineOfBusiness} onChange={v => setF({ ...f, lineOfBusiness: v })} blank="Choose a type of cover" options={LINES.map(([c, l]) => [c, l] as const)} />
      <Input label="Note (optional)" value={f.notes} onChange={v => setF({ ...f, notes: v })} />
      {f.name && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
