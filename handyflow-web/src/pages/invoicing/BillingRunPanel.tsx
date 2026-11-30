// Bulk billing run: choose customers, write the invoice once, create one per customer (as drafts, or issued). Two clicks to start.
import { useEffect, useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { fmtR } from "./billing.logic"
import { moreText, pickerPath, type PickerCustomer } from "./customerPicker.logic"
import { STATUS_LABEL, blankRunLine, formProblem, newRunKey, perInvoiceTotal, readResult, summary, toBody, type RunForm, type RunResult } from "./billingRun.logic"

const input: React.CSSProperties = { padding: "7px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-text)", background: "var(--hf-surface)", boxSizing: "border-box" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-muted)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback

const empty = (): RunForm => ({ title: "", notes: "", issue: false, customerIds: [], lines: [blankRunLine()] })

export default function BillingRunPanel() {
  const [open, setOpen] = useState(false)
  const [form, setForm] = useState<RunForm>(empty())
  const [search, setSearch] = useState("")
  const [debounced, setDebounced] = useState("")
  const [known, setKnown] = useState<Record<string, string>>({})
  const [runKey, setRunKey] = useState(newRunKey())
  const [confirm, setConfirm] = useState(false)
  const [busy, setBusy] = useState(false)
  const [err, setErr] = useState("")
  const [result, setResult] = useState<RunResult | null>(null)

  useEffect(() => { const t = setTimeout(() => setDebounced(search), 250); return () => clearTimeout(t) }, [search])
  const { data: found = { rows: [] as PickerCustomer[], total: 0 } } = useQuery<{ rows: PickerCustomer[]; total: number }>({
    queryKey: ["billing-run-customers", debounced], enabled: open, retry: false, placeholderData: p => p,
    queryFn: async () => {
      const r = await apiClient.get(pickerPath(debounced))
      const page = r?.data?.data ?? r?.data
      const rows: PickerCustomer[] = page?.content ?? (Array.isArray(page) ? page : [])
      return { rows, total: page?.totalElements ?? rows.length }
    },
  })

  const patch = (p: Partial<RunForm>) => { setForm(f => ({ ...f, ...p })); setConfirm(false) }
  const toggle = (c: PickerCustomer) => {
    setKnown(k => ({ ...k, [c.id]: c.name }))
    patch({ customerIds: form.customerIds.includes(c.id) ? form.customerIds.filter(x => x !== c.id) : [...form.customerIds, c.id] })
  }
  const addShown = () => {
    setKnown(k => ({ ...k, ...Object.fromEntries(found.rows.map(c => [c.id, c.name])) }))
    patch({ customerIds: [...new Set([...form.customerIds, ...found.rows.map(c => c.id)])] })
  }
  const setLine = (key: string, p: Partial<RunForm["lines"][number]>) => patch({ lines: form.lines.map(l => l.key === key ? { ...l, ...p } : l) })

  const problem = formProblem(form)
  const totals = perInvoiceTotal(form)

  async function start() {
    setBusy(true); setErr("")
    try {
      const r = await apiClient.post("/api/v1/invoicing/billing-runs", toBody(runKey, form))
      const res = readResult(r?.data?.data ?? r?.data)
      setResult(res); setConfirm(false)
      if (!res) setErr("The run finished but the result could not be read. Check the invoices list.")
      else { setRunKey(newRunKey()) }
    } catch (e) { setErr(apiMsg(e, "The run could not be started.")) }
    finally { setBusy(false) }
  }

  if (!open) return <div style={{ marginBottom: 14 }}><button style={ghost} onClick={() => setOpen(true)}>Billing run</button></div>

  return (
    <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 16, display: "flex", flexDirection: "column", gap: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <strong style={{ fontSize: 14 }}>Billing run: one invoice for each customer you choose</strong>
        <button style={ghost} onClick={() => setOpen(false)}>Close</button>
      </div>

      <label style={{ display: "flex", flexDirection: "column", gap: 4, fontSize: 13 }}>Invoice title
        <input style={input} aria-label="Run title" value={form.title} placeholder="Monthly retainer {month}" onChange={e => patch({ title: e.target.value })} />
        <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{"{month}"} becomes the month and year; {"{customer}"} the customer's name.</span>
      </label>
      <label style={{ display: "flex", flexDirection: "column", gap: 4, fontSize: 13 }}>Notes (optional)
        <input style={input} aria-label="Run notes" value={form.notes} onChange={e => patch({ notes: e.target.value })} />
      </label>

      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        <strong style={{ fontSize: 13 }}>Lines</strong>
        {form.lines.map((l, i) => (
          <div key={l.key} style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
            <input style={{ ...input, flex: "3 1 200px" }} aria-label={`Line ${i + 1} description`} placeholder="Description" value={l.description} onChange={e => setLine(l.key, { description: e.target.value })} />
            <input style={{ ...input, width: 70 }} aria-label={`Line ${i + 1} unit`} value={l.unit} onChange={e => setLine(l.key, { unit: e.target.value })} />
            <input style={{ ...input, width: 70 }} aria-label={`Line ${i + 1} quantity`} value={l.quantity} onChange={e => setLine(l.key, { quantity: e.target.value })} />
            <input style={{ ...input, width: 100 }} aria-label={`Line ${i + 1} price`} value={l.unitPrice} onChange={e => setLine(l.key, { unitPrice: e.target.value })} />
            <select style={input} aria-label={`Line ${i + 1} VAT`} value={l.vat} onChange={e => setLine(l.key, { vat: e.target.value as "standard" | "zero" })}>
              <option value="standard">VAT</option><option value="zero">Zero-rated</option>
            </select>
            {form.lines.length > 1 && <button style={ghost} onClick={() => patch({ lines: form.lines.filter(x => x.key !== l.key) })}>Remove</button>}
          </div>
        ))}
        <div><button style={ghost} onClick={() => patch({ lines: [...form.lines, blankRunLine()] })}>Add a line</button></div>
        <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Each invoice: {fmtR(totals.subtotal)} before VAT, about {fmtR(totals.total)} with VAT. The server applies the company's VAT setting.</span>
      </div>

      <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
        <strong style={{ fontSize: 13 }}>Customers ({form.customerIds.length} chosen)</strong>
        <div style={{ display: "flex", gap: 8 }}>
          <input style={{ ...input, flex: 1 }} aria-label="Find customers" placeholder="Search customers" value={search} onChange={e => setSearch(e.target.value)} />
          <button style={ghost} onClick={addShown} disabled={found.rows.length === 0}>Choose all shown</button>
          {form.customerIds.length > 0 && <button style={ghost} onClick={() => patch({ customerIds: [] })}>Clear</button>}
        </div>
        <div style={{ maxHeight: 180, overflowY: "auto", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 6 }}>
          {found.rows.map(c => (
            <label key={c.id} style={{ display: "flex", gap: 8, fontSize: 13, padding: "2px 0" }}>
              <input type="checkbox" checked={form.customerIds.includes(c.id)} onChange={() => toggle(c)} /> {c.name}
            </label>
          ))}
          {found.rows.length === 0 && <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>No customers found.</span>}
        </div>
        {moreText(found.rows.length, found.total) && <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{moreText(found.rows.length, found.total)}</span>}
      </div>

      <label style={{ display: "inline-flex", gap: 8, alignItems: "center", fontSize: 13 }}>
        <input type="checkbox" aria-label="Issue them straight away" checked={form.issue} onChange={e => patch({ issue: e.target.checked })} />
        Issue them straight away (otherwise they are saved as drafts to check first). Issuing posts to the books; it does not email the customers.
      </label>

      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{err}</div>}
      {problem && <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{problem}</div>}
      {!confirm ? (
        <div><button style={btn} disabled={!!problem || busy} onClick={() => setConfirm(true)}>Create {form.customerIds.length} invoice{form.customerIds.length === 1 ? "" : "s"}</button></div>
      ) : (
        <div style={{ display: "flex", gap: 10, alignItems: "center" }}>
          <span style={{ fontSize: 13 }}>{form.issue ? "Create and issue" : "Create"} {form.customerIds.length} invoice{form.customerIds.length === 1 ? "" : "s"} now?</span>
          <button style={btn} disabled={busy} onClick={start}>{busy ? "Working..." : "Yes, start"}</button>
          <button style={ghost} disabled={busy} onClick={() => setConfirm(false)}>Cancel</button>
        </div>
      )}

      {result && (
        <div style={{ display: "flex", flexDirection: "column", gap: 6 }}>
          <div role="status" style={{ fontSize: 13, fontWeight: 600 }}>{summary(result)}</div>
          <table style={{ width: "100%", fontSize: 12, borderCollapse: "collapse" }}>
            <thead><tr><th align="left">Customer</th><th align="left">Result</th></tr></thead>
            <tbody>{result.items.map(i => (
              <tr key={i.customerId}><td>{i.customerName ?? known[i.customerId] ?? i.customerId}</td><td>{STATUS_LABEL[i.status] ?? i.status}{i.error ? `: ${i.error}` : ""}</td></tr>
            ))}</tbody>
          </table>
        </div>
      )}
    </div>
  )
}
