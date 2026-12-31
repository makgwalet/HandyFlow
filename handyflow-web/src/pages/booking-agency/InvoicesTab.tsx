import { Fragment, useCallback, useEffect, useMemo, useState } from "react"
import { Download, FileText, Plus, Receipt } from "lucide-react"
import { bookingAgencyApi } from "../../api/bookingAgency.api"
import { fetchBankAccounts, type BankAccountOption } from "../../api/bankAccounts"
import { Alert, Button, EmptyState, Field, Sheet, Skeleton, StatusBadge, errorText, fmtD } from "./agencyUi"
import { invoiceTotals, rand } from "./grid.logic"
import { billingSummary, canCredit, canUseCredit, canVoid, creditFormError, creditOnAccountNote, mostCreditUsable, hasBillingTerms, localDate, monthPeriod, parseExtraLines, parseMoney, type ExtraLineRow } from "./bookingAgency.logic"
import type { BookAgencyClient, BookAgencyInvoice, ClientStatement, CreditNote, InvoiceLine, InvoicePreview } from "../../types/bookingAgency.types"
import { useInvoiceVat } from "../../components/vat/useInvoiceVat"
import { vatText } from "../../components/vat/companyVat"

/** The client's retainer invoices: what is owed, what is paid, and the next thing to do on each. */
export function InvoicesTab({ client, onEditClient, onNotice }: { client: BookAgencyClient; onEditClient: () => void; onNotice: (m: string) => void }) {
  const [rows, setRows] = useState<BookAgencyInvoice[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState("")
  const [generating, setGenerating] = useState(false)
  const [paying, setPaying] = useState<BookAgencyInvoice | null>(null)
  const [voiding, setVoiding] = useState<BookAgencyInvoice | null>(null)
  const [crediting, setCrediting] = useState<BookAgencyInvoice | null>(null)
  const [usingCredit, setUsingCredit] = useState<BookAgencyInvoice | null>(null)
  const [creditOnAccount, setCreditOnAccount] = useState(0)
  const [viewing, setViewing] = useState<BookAgencyInvoice | null>(null)
  const [statement, setStatement] = useState(false)
  const [busyId, setBusyId] = useState<string | null>(null)

  const load = useCallback(() => {
    bookingAgencyApi.getInvoices(client.id).then(p => setRows(p.content)).catch(e => setError(errorText(e, "Could not load the invoices"))).finally(() => setLoading(false))
    bookingAgencyApi.creditOnAccount(client.id).then(c => setCreditOnAccount(c.available ?? 0)).catch(() => setCreditOnAccount(0))
  }, [client.id])
  useEffect(() => { setLoading(true); load() }, [load])

  const totals = useMemo(() => invoiceTotals(rows, new Date().getFullYear()), [rows])
  const hasRetainer = hasBillingTerms(client)

  const download = async (inv: BookAgencyInvoice) => {
    setError("")
    try { await bookingAgencyApi.downloadInvoicePdf(inv.id, inv.invoiceNumber) }
    catch (e) { setError(errorText(e, "Could not make the PDF")) }
  }

  const send = async (inv: BookAgencyInvoice) => {
    if (!window.confirm(`Send invoice ${inv.invoiceNumber} for ${rand(inv.total)}${client.contactEmail ? ` to ${client.contactEmail}` : ""}?${client.contactEmail ? "" : " There is no contact email for this client, so nothing will be emailed."}`)) return
    setBusyId(inv.id); setError("")
    try { await bookingAgencyApi.sendInvoice(inv.id); onNotice(`${inv.invoiceNumber} sent`); load() }
    catch (e) { setError(errorText(e, "Could not send the invoice")) } finally { setBusyId(null) }
  }

  return (
    <div>
      <div className="ba-bar">
        <div>
          <div className="ba-h2">Invoices</div>
          <div className="ba-sub">{billingSummary(client, rand) ?? "No billing terms are set for this client. You can still add your own lines to an invoice."}</div>
        </div>
        <div className="ba-spacer" />
        <Button onClick={() => setStatement(true)}><FileText size={15} />Statement</Button>
        <Button variant="primary" onClick={() => setGenerating(true)}><Plus size={15} />Generate this month's invoice</Button>
      </div>

      {!hasRetainer && <Alert tone="warning">Set a monthly retainer or a fee per booking so invoices fill themselves in. <Button size="sm" onClick={onEditClient}>Edit client</Button></Alert>}
      {error && <Alert>{error}</Alert>}

      <div className="ba-stats">
        <div className="ba-card ba-stat"><div className="ba-stat-n">{rand(totals.outstanding)}</div><div className="ba-stat-l">Outstanding ({totals.openCount} {totals.openCount === 1 ? "invoice" : "invoices"})</div></div>
        <div className="ba-card ba-stat"><div className="ba-stat-n" style={totals.overdue > 0 ? { color: "var(--hf-danger-text)" } : undefined}>{rand(totals.overdue)}</div><div className="ba-stat-l">Overdue</div></div>
        <div className="ba-card ba-stat"><div className="ba-stat-n">{rand(totals.paidThisYear)}</div><div className="ba-stat-l">Paid this year</div></div>
      </div>

      {creditOnAccount > 0 && <Alert tone="info">This client has {rand(creditOnAccount)} credit on account. Use it on an invoice that is still owed with "Use credit".</Alert>}

      {loading ? <Skeleton rows={3} /> : rows.length === 0 ? (
        <div className="ba-card"><EmptyState icon={<Receipt size={32} />} title="No invoices yet" text="Generate the first one for this month. You can send it and record the payment from here." /></div>
      ) : (
        <div className="ba-list">
          <div className="ba-list-head ba-cols-invoices"><span>Invoice</span><span>Period</span><span className="ba-num">Total</span><span className="ba-num">Balance</span><span>Status</span><span /></div>
          {rows.map(inv => (
            <div key={inv.id} className="ba-li ba-cols-invoices">
              <div><div className="ba-li-title">{inv.invoiceNumber}</div><div className="ba-li-sub">{inv.status === "VOID" ? `Voided${inv.voidReason ? `: ${inv.voidReason}` : ""}` : `Due ${fmtD(inv.dueDate)}`}{(inv.amountCredited ?? 0) > 0 ? ` · Credited ${rand(inv.amountCredited ?? 0)}` : ""}{inv.balance < 0 ? ` · Credit on account ${rand(-inv.balance)}` : ""}</div></div>
              <div>{fmtD(inv.periodStart)} to {fmtD(inv.periodEnd)}</div>
              <div className="ba-num">{rand(inv.total)}</div>
              <div className="ba-num" style={inv.balance > 0 ? { fontWeight: 700 } : undefined}>{rand(inv.balance)}</div>
              <div><StatusBadge status={inv.status} /></div>
              <div className="ba-row-flex" style={{ justifyContent: "flex-end" }}>
                <Button size="sm" variant="ghost" aria-label={`See what ${inv.invoiceNumber} is made of`} onClick={() => setViewing(inv)}>Lines</Button>
                <Button size="sm" variant="ghost" aria-label={`Download PDF for ${inv.invoiceNumber}`} onClick={() => download(inv)}><Download size={14} />PDF</Button>
                {inv.status === "DRAFT" && <Button size="sm" variant="primary" busy={busyId === inv.id} onClick={() => send(inv)}>Send</Button>}
                {inv.status !== "DRAFT" && inv.status !== "VOID" && inv.balance > 0 && <Button size="sm" onClick={() => setPaying(inv)}>Record payment</Button>}
                {canUseCredit(inv, creditOnAccount) && <Button size="sm" onClick={() => setUsingCredit(inv)}>Use credit</Button>}
                {(canCredit(inv) || (inv.amountCredited ?? 0) > 0) && <Button size="sm" variant="ghost" onClick={() => setCrediting(inv)}>{canCredit(inv) ? "Credit" : "Credit notes"}</Button>}
                {canVoid(inv) && <Button size="sm" variant="ghost" onClick={() => setVoiding(inv)}>Void</Button>}
              </div>
            </div>
          ))}
        </div>
      )}

      {generating && <GenerateDialog client={client} onClose={() => setGenerating(false)} onDone={() => { setGenerating(false); onNotice("Invoice created as a draft"); load() }} />}
      {paying && <PaymentDialog invoice={paying} onClose={() => setPaying(null)} onDone={() => { setPaying(null); onNotice("Payment recorded"); load() }} />}
      {voiding && <VoidDialog invoice={voiding} onClose={() => setVoiding(null)} onDone={() => { setVoiding(null); onNotice("Invoice voided"); load() }} />}
      {viewing && <LinesDialog invoice={viewing} onClose={() => setViewing(null)} />}
      {crediting && <CreditDialog invoice={crediting} onClose={() => setCrediting(null)} onDone={() => { setCrediting(null); onNotice("Credit note created"); load() }} />}
      {usingCredit && <UseCreditDialog invoice={usingCredit} available={creditOnAccount} onClose={() => setUsingCredit(null)} onDone={() => { setUsingCredit(null); onNotice("Credit used"); load() }} />}
      {statement && <StatementDrawer client={client} onClose={() => setStatement(false)} />}
    </div>
  )
}

/** The credit notes on one invoice, and a form to make another while something is still owed. */
function CreditDialog({ invoice, onClose, onDone }: { invoice: BookAgencyInvoice; onClose: () => void; onDone: () => void }) {
  const [notes, setNotes] = useState<CreditNote[] | null>(null)
  const [amount, setAmount] = useState("")
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const [emailing, setEmailing] = useState("") // id of the credit note waiting for "send it?" confirmation
  const [sentTo, setSentTo] = useState("")
  const [sending, setSending] = useState(false)
  const can = canCredit(invoice)
  useEffect(() => { bookingAgencyApi.getCreditNotes(invoice.id).then(setNotes).catch(e => setError(errorText(e, "Could not load the credit notes"))) }, [invoice.id])
  const creditable = invoice.creditable ?? invoice.balance
  const formError = can ? creditFormError(amount, reason, creditable) : null
  const onAccountNote = can ? creditOnAccountNote(parseMoney(amount), invoice.balance) : ""
  const save = async () => {
    setSaving(true); setError("")
    try { await bookingAgencyApi.createCreditNote(invoice.id, { amount: parseMoney(amount), reason: reason.trim() }); onDone() }
    catch (e) { setError(errorText(e, "Could not create the credit note")) } finally { setSaving(false) }
  }
  const send = async (id: string) => {
    setSending(true); setError("")
    try { setSentTo(await bookingAgencyApi.emailCreditNote(id)) } catch (e) { setError(errorText(e, "Could not send the credit note")) } finally { setSending(false); setEmailing("") }
  }
  return (
    <Sheet variant="dialog" title={`Credit notes for ${invoice.invoiceNumber}`} subtitle={invoice.balance > 0 ? `Still owed ${rand(invoice.balance)}` : "Paid"} onClose={onClose}
      footer={can ? <><Button onClick={onClose}>Close</Button><Button variant="primary" busy={saving} disabled={formError != null} onClick={save}>Create credit note</Button></> : <Button onClick={onClose}>Close</Button>}>
      {error && <Alert>{error}</Alert>}
      {sentTo && <Alert tone="info">The credit note was sent to {sentTo}.</Alert>}
      {!notes && !error && <Skeleton rows={2} />}
      {notes && notes.length > 0 && (
        <div className="ba-list" style={{ marginBottom: 12 }}>
          {notes.map(n => (
            <div key={n.id} className="ba-li">
              <div style={{ flex: 1 }}><div className="ba-li-title">{n.creditNumber} · {rand(n.total)}</div><div className="ba-li-sub">{fmtD(n.issueDate)} · {n.reason}</div></div>
              <Button size="sm" variant="ghost" aria-label={`Download PDF for ${n.creditNumber}`} onClick={() => bookingAgencyApi.downloadCreditNotePdf(n.id, n.creditNumber).catch(e => setError(errorText(e, "Could not make the PDF")))}><Download size={14} />PDF</Button>
              {emailing === n.id
                ? <><Button size="sm" variant="ghost" onClick={() => setEmailing("")}>Not now</Button><Button size="sm" variant="primary" busy={sending} onClick={() => send(n.id)}>Yes, send it</Button></>
                : <Button size="sm" variant="ghost" aria-label={`Email ${n.creditNumber} to the client`} onClick={() => { setSentTo(""); setEmailing(n.id) }}>Email</Button>}
            </div>
          ))}
        </div>
      )}
      {notes && notes.length === 0 && !can && <p className="ba-hint">No credit notes on this invoice.</p>}
      {can && (
        <>
          <p className="ba-hint">A credit note lowers what this client owes on the invoice and reverses the same share of the revenue and VAT in your books. It cannot be undone. If the invoice is already paid, the credit stays on the client's account to use on a later invoice; no money is paid back.</p>
          <Field label="Amount to credit in rand, VAT included" hint={`Most you can credit: ${rand(creditable)}`}>
            <div className="ba-row-flex"><input className="ba-input" inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} />
              <Button size="sm" onClick={() => setAmount(String(creditable))}>Whole invoice</Button></div>
          </Field>
          <Field label="Reason"><textarea className="ba-textarea" value={reason} onChange={e => setReason(e.target.value)} /></Field>
          {onAccountNote && !formError && <p className="ba-hint">{onAccountNote}</p>}
          {(amount.trim() !== "" || reason.trim() !== "") && formError && <p className="ba-hint" style={{ color: "var(--hf-danger-text)" }}>{formError}</p>}
        </>
      )}
    </Sheet>
  )
}

/** Uses the client's credit on account against this invoice. It moves credit between invoices; no bank entry is made. */
function UseCreditDialog({ invoice, available, onClose, onDone }: { invoice: BookAgencyInvoice; available: number; onClose: () => void; onDone: () => void }) {
  const most = mostCreditUsable(invoice.balance, available)
  const [amount, setAmount] = useState(String(most))
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const n = parseMoney(amount)
  const problem = !Number.isFinite(n) || n <= 0 ? "Enter an amount above zero." : Math.round(n * 100) / 100 !== n ? "Use at most two decimals." : n > most + 0.0001 ? `The most you can use here is ${rand(most)}.` : ""
  const save = async () => {
    setSaving(true); setError("")
    try { await bookingAgencyApi.applyCredit(invoice.id, { amount: n }); onDone() }
    catch (e) { setError(errorText(e, "Could not use the credit")) } finally { setSaving(false) }
  }
  return (
    <Sheet variant="dialog" title="Use credit on account" subtitle={`${invoice.invoiceNumber}, owes ${rand(invoice.balance)}`} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} disabled={problem !== ""} onClick={save}>Use credit</Button></>}>
      {error && <Alert>{error}</Alert>}
      <p className="ba-hint">The client has {rand(available)} credit on account. Using it lowers what this invoice owes. Nothing is paid out and nothing is added to the bank; the credit simply moves from the invoices holding it, oldest first.</p>
      <Field label="Amount to use in rand" hint={`Most you can use here: ${rand(most)}`}>
        <div className="ba-row-flex"><input className="ba-input" inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} />
          <Button size="sm" onClick={() => setAmount(String(most))}>As much as possible</Button></div>
      </Field>
      {amount.trim() !== "" && problem && <p className="ba-hint" style={{ color: "var(--hf-danger-text)" }}>{problem}</p>}
    </Sheet>
  )
}

/** What one invoice is made of: the retainer, extra bookings and any one-off lines. */
function LinesDialog({ invoice, onClose }: { invoice: BookAgencyInvoice; onClose: () => void }) {
  const [lines, setLines] = useState<InvoiceLine[] | null>(null)
  const [error, setError] = useState("")
  useEffect(() => { bookingAgencyApi.getInvoiceLines(invoice.id).then(setLines).catch(e => setError(errorText(e, "Could not load the lines"))) }, [invoice.id])
  return (
    <Sheet variant="dialog" title={`${invoice.invoiceNumber}: what is on it`} subtitle={`${fmtD(invoice.periodStart)} to ${fmtD(invoice.periodEnd)}`} onClose={onClose} footer={<Button onClick={onClose}>Close</Button>}>
      {error && <Alert>{error}</Alert>}
      {!lines && !error && <Skeleton rows={2} />}
      {lines && lines.length === 0 && <p className="ba-hint">This invoice has no lines.</p>}
      {lines && lines.length > 0 && (
        <div className="ba-list">
          {lines.map((l, i) => (
            <div key={i} className="ba-li">
              <div style={{ flex: 1 }}><div className="ba-li-title">{l.description}</div><div className="ba-li-sub">{l.quantity} × {rand(l.unitPrice)}</div></div>
              <div className="ba-num">{rand(l.amount)}</div>
            </div>
          ))}
        </div>
      )}
      <p className="ba-hint" style={{ marginTop: 10 }}>Subtotal {rand(invoice.subtotal)} · {invoice.vatType && !(invoice.vatAmount > 0) ? vatText(invoice) : <>VAT {rand(invoice.vatAmount)}</>} · Total {rand(invoice.total)}</p>
    </Sheet>
  )
}

function VoidDialog({ invoice, onClose, onDone }: { invoice: BookAgencyInvoice; onClose: () => void; onDone: () => void }) {
  const [reason, setReason] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  const save = async () => {
    setSaving(true); setError("")
    try { await bookingAgencyApi.voidInvoice(invoice.id, reason.trim() || undefined); onDone() }
    catch (e) { setError(errorText(e, "Could not void the invoice")) } finally { setSaving(false) }
  }
  return (
    <Sheet variant="dialog" title="Void invoice" subtitle={`${invoice.invoiceNumber}, ${rand(invoice.total)}`} onClose={onClose}
      footer={<><Button onClick={onClose}>Keep invoice</Button><Button variant="danger" busy={saving} onClick={save}>Void invoice</Button></>}>
      {error && <Alert>{error}</Alert>}
      <p className="ba-hint">The invoice stays on record but is no longer owed, and its entry in your books is reversed. This cannot be undone. To bill again, generate a new invoice.</p>
      <Field label="Reason (optional)"><input className="ba-input" value={reason} maxLength={300} placeholder="e.g. Wrong amount" onChange={e => setReason(e.target.value)} /></Field>
    </Sheet>
  )
}

const BUCKETS: [string, string][] = [["CURRENT", "Not yet due"], ["D1_30", "1 to 30 days"], ["D31_60", "31 to 60 days"], ["D61_90", "61 to 90 days"], ["D90_PLUS", "Over 90 days"]]

/** What this client owes today, oldest first, with the totals by how late they are. */
function StatementDrawer({ client, onClose }: { client: BookAgencyClient; onClose: () => void }) {
  const [data, setData] = useState<ClientStatement | null>(null)
  const [error, setError] = useState("")
  const [sent, setSent] = useState("")
  const [confirming, setConfirming] = useState(false)
  const [sending, setSending] = useState(false)
  useEffect(() => { bookingAgencyApi.getStatement(client.id).then(setData).catch(e => setError(errorText(e, "Could not load the statement"))) }, [client.id])
  const canEmail = !!client.contactEmail && !!data && data.lines.length > 0
  const email = async () => {
    setSending(true); setError("")
    try { setSent(await bookingAgencyApi.emailStatement(client.id)); setConfirming(false) }
    catch (e) { setError(errorText(e, "Could not send the statement")); setConfirming(false) } finally { setSending(false) }
  }
  return (
    <Sheet title="Statement" subtitle={client.tradingName} onClose={onClose}
      footer={<><Button onClick={onClose}>Close</Button>
        {confirming
          ? <><Button onClick={() => setConfirming(false)}>Not now</Button><Button variant="primary" busy={sending} onClick={email}>Yes, send it</Button></>
          : <Button disabled={!canEmail} onClick={() => { setSent(""); setConfirming(true) }}>Email to client</Button>}
        <Button variant="primary" onClick={() => { setError(""); bookingAgencyApi.downloadStatementPdf(client.id, client.tradingName).catch(e => setError(errorText(e, "Could not make the PDF"))) }}><Download size={14} />Download PDF</Button></>}>
      {error && <Alert>{error}</Alert>}
      {sent && <Alert tone="info">The statement was sent to {sent}.</Alert>}
      {confirming && <Alert tone="warning">This emails the statement as a PDF to {client.contactEmail}, in your agency's name.</Alert>}
      {data && data.lines.length > 0 && !client.contactEmail && <Alert tone="info">Add a contact email to this client to email the statement.</Alert>}
      {!data && !error && <Skeleton rows={4} />}
      {data && (data.lines.length === 0 ? <EmptyState icon={<Receipt size={32} />} title="Nothing owed" text="Every sent invoice for this client is paid." /> : (
        <>
          <div className="ba-stat-n">{rand(data.totalOutstanding)}</div>
          <div className="ba-stat-l">Owed as at {fmtD(data.asOf)}</div>
          <dl className="ba-kv" style={{ marginTop: 12 }}>
            {BUCKETS.map(([k, label]) => (<Fragment key={k}><dt>{label}</dt><dd>{rand(data.buckets[k] ?? 0)}</dd></Fragment>))}
          </dl>
          <div className="ba-list" style={{ marginTop: 12 }}>
            {data.lines.map(l => (
              <div key={l.invoiceId} className="ba-li">
                <div style={{ flex: 1 }}><div className="ba-li-title">{l.invoiceNumber}</div><div className="ba-li-sub">{l.balance < 0 ? "Credit on account" : l.daysOverdue > 0 ? `${l.daysOverdue} days overdue` : `Due ${fmtD(l.dueDate)}`}</div></div>
                <div className="ba-num" style={{ fontWeight: 700 }}>{rand(l.balance)}</div>
              </div>
            ))}
          </div>
        </>
      ))}
    </Sheet>
  )
}

function GenerateDialog({ client, onClose, onDone }: { client: BookAgencyClient; onClose: () => void; onDone: () => void }) {
  const period = monthPeriod(new Date())
  const [includeVat, setIncludeVat] = useState(true)
  const [preview, setPreview] = useState<InvoicePreview | null>(null)
  const [extras, setExtras] = useState<ExtraLineRow[]>([])
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")

  useEffect(() => {
    bookingAgencyApi.previewInvoice(client.id, period.periodStart, period.periodEnd).then(setPreview).catch(e => setError(errorText(e, "Could not work out the invoice")))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [client.id])

  const parsed = parseExtraLines(extras)
  const extraTotal = parsed.lines.reduce((n, l) => n + Math.round(l.quantity * l.unitPrice * 100) / 100, 0)
  const subtotal = (preview?.subtotal ?? 0) + extraTotal
  // The server refuses an invoice that has no lines, or whose total is not above zero. Mirror that so the button says why it is off.
  const ownProblem = preview && preview.lines.length === 0 && parsed.lines.length === 0 ? "There is nothing to invoice yet. Set billing terms on the client or add a line." : null
  const vat = useInvoiceVat({ day: period.invoiceDate, lines: [...(preview?.lines ?? []), ...parsed.lines].map(l => l.description), supplies: ["BOOKING_AGENCY"] })
  const already = preview?.problem?.startsWith("This client has already") ?? false
  const blocked = !preview || parsed.error != null || subtotal <= 0 || already || vat.problem != null

  const setRow = (i: number, k: keyof ExtraLineRow, v: string) => setExtras(p => p.map((r, j) => j === i ? { ...r, [k]: v } : r))
  const save = async () => {
    setSaving(true); setError("")
    try {
      await bookingAgencyApi.generateInvoice(client.id, { periodStart: period.periodStart, periodEnd: period.periodEnd, invoiceDate: period.invoiceDate, dueDate: period.dueDate, includeVat, extraLines: parsed.lines, ...vat.body })
      onDone()
    } catch (e) { setError(errorText(e, "Could not generate the invoice")) } finally { setSaving(false) }
  }
  const shownProblem = already ? preview?.problem ?? null : ownProblem ?? (subtotal <= 0 && preview ? "The invoice total must be more than zero." : null)
  return (
    <Sheet variant="dialog" title="Generate invoice" subtitle={client.tradingName} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} disabled={blocked} onClick={save}>Create draft invoice</Button></>}>
      {error && <Alert>{error}</Alert>}
      {shownProblem && <Alert tone="warning">{shownProblem}</Alert>}
      {parsed.error && <Alert tone="warning">{parsed.error}</Alert>}
      {!preview && !error && <Skeleton />}
      {preview && (
        <>
          <dl className="ba-kv">
            <dt>For</dt><dd>{period.label}</dd>
            <dt>Bookings</dt><dd>{preview.billableBookings} this month{preview.extraBookings > 0 ? `, ${preview.extraBookings} above the ${preview.includedBookings ?? 0} included` : ""}</dd>
            {(preview.billableContacts ?? 0) > 0 && <><dt>Contacts handled</dt><dd>{preview.billableContacts}{(preview.extraContacts ?? 0) > 0 ? `, ${preview.extraContacts} above the included` : ""}{(preview.handledMinutes ?? 0) > 0 ? `, ${preview.handledMinutes} minutes` : ""} (spam not counted)</dd></>}
            <dt>Invoice date</dt><dd>{fmtD(period.invoiceDate)}</dd>
            <dt>Due</dt><dd>{fmtD(period.dueDate)}</dd>
          </dl>
          <table className="ba-table" aria-label="Invoice lines">
            <thead><tr><th>Item</th><th>Qty</th><th>Price</th><th>Amount</th></tr></thead>
            <tbody>
              {preview.lines.map((l, i) => <tr key={i}><td>{l.description}</td><td>{l.quantity}</td><td>{rand(l.unitPrice)}</td><td>{rand(l.amount)}</td></tr>)}
              {parsed.lines.map((l, i) => <tr key={`x${i}`}><td>{l.description}</td><td>{l.quantity}</td><td>{rand(l.unitPrice)}</td><td>{rand(l.quantity * l.unitPrice)}</td></tr>)}
            </tbody>
          </table>
          <p style={{ marginTop: 8 }}><b>Subtotal {rand(subtotal)}</b>{vat.on ? "" : includeVat ? " plus VAT" : ", no VAT"}</p>
        </>
      )}
      <div className="ba-h3" style={{ marginTop: 14 }}>Extra lines (optional)</div>
      <p className="ba-hint">For a one-off charge such as a setup fee. Use a minus sign in the price for a discount.</p>
      {extras.map((r, i) => (
        <div className="ba-fields" key={i} style={{ marginBottom: 6 }}>
          <input className="ba-input" aria-label={`Extra line ${i + 1} description`} placeholder="Description" value={r.description} onChange={e => setRow(i, "description", e.target.value)} />
          <input className="ba-input" aria-label={`Extra line ${i + 1} quantity`} inputMode="decimal" placeholder="Qty" value={r.quantity} onChange={e => setRow(i, "quantity", e.target.value)} />
          <input className="ba-input" aria-label={`Extra line ${i + 1} price`} inputMode="decimal" placeholder="Price" value={r.unitPrice} onChange={e => setRow(i, "unitPrice", e.target.value)} />
          <Button size="sm" onClick={() => setExtras(p => p.filter((_, j) => j !== i))}>Remove</Button>
        </div>
      ))}
      {extras.length < 20 && <Button size="sm" onClick={() => setExtras(p => [...p, { description: "", quantity: "1", unitPrice: "" }])}><Plus size={14} />Add a line</Button>}
      {vat.view}
      {!vat.on && <label className="ba-row-flex" style={{ marginTop: 12 }}><input type="checkbox" checked={includeVat} onChange={e => setIncludeVat(e.target.checked)} />Add VAT (untick if your agency is not VAT registered)</label>}
      <p className="ba-hint" style={{ marginTop: 10 }}>It is created as a draft. Nothing goes to the client until you press Send.</p>
    </Sheet>
  )
}

function PaymentDialog({ invoice, onClose, onDone }: { invoice: BookAgencyInvoice; onClose: () => void; onDone: () => void }) {
  const [amount, setAmount] = useState(String(invoice.balance))
  const [paidDate, setPaidDate] = useState(localDate(new Date()))
  const [method, setMethod] = useState("EFT")
  const [reference, setReference] = useState("")
  const [banks, setBanks] = useState<BankAccountOption[] | null>(null)
  const [bankId, setBankId] = useState("")
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState("")
  useEffect(() => {
    fetchBankAccounts().then(b => { const open = b.filter(x => x.active !== false); setBanks(open); if (open.length === 1) setBankId(open[0].id) }).catch(() => setBanks([]))
  }, [])
  const n = Number(amount.replace(",", "."))
  const problem = !Number.isFinite(n) || n <= 0 ? "Enter the amount received." : n > invoice.balance + 0.005 ? `That is more than the balance of ${rand(invoice.balance)}.` : ""
  const save = async () => {
    if (problem) { setError(problem); return }
    setSaving(true); setError("")
    try { await bookingAgencyApi.recordPayment(invoice.id, { amount: n, paidDate, method, reference: reference.trim() || undefined, bankAccountId: bankId || undefined }); onDone() }
    catch (e) { setError(errorText(e, "Could not record the payment")) } finally { setSaving(false) }
  }
  return (
    <Sheet variant="dialog" title="Record payment" subtitle={`${invoice.invoiceNumber}, balance ${rand(invoice.balance)}`} onClose={onClose}
      footer={<><Button onClick={onClose}>Cancel</Button><Button variant="primary" busy={saving} onClick={save}>Record payment</Button></>}>
      {error && <Alert>{error}</Alert>}
      <Field label="Amount received" hint="Part payments are fine.">
        <input className="ba-input" inputMode="decimal" value={amount} onChange={e => setAmount(e.target.value)} />
      </Field>
      <div className="ba-fields">
        <Field label="Date paid"><input className="ba-input" type="date" value={paidDate} max={localDate(new Date())} onChange={e => setPaidDate(e.target.value)} /></Field>
        <Field label="Method">
          <select className="ba-select" value={method} onChange={e => setMethod(e.target.value)}>
            <option value="EFT">EFT</option><option value="CARD">Card</option><option value="CASH">Cash</option><option value="OTHER">Other</option>
          </select>
        </Field>
      </div>
      <Field label="Paid into" hint={banks && banks.length === 0 ? "No bank accounts are set up, so this payment will wait in Accounting's problem list until one is." : "So the money lands in the right account in your books."}>
        <select className="ba-select" value={bankId} onChange={e => setBankId(e.target.value)}>
          <option value="">Choose a bank account</option>
          {(banks ?? []).map(b => <option key={b.id} value={b.id}>{b.bankName} · {b.accountName}</option>)}
        </select>
      </Field>
      <Field label="Reference (optional)"><input className="ba-input" value={reference} placeholder="e.g. EFT confirmation number" onChange={e => setReference(e.target.value)} /></Field>
    </Sheet>
  )
}
