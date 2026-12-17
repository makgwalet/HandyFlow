import { rand } from './money'

export interface SlipLine { name: string; qty: number; unitPrice: number; lineTotal: number }
export interface SlipData {
  businessName: string
  address?: string | null
  phone?: string | null
  vatNumber?: string | null
  /** The server's sale number, or the till's own number for an offline sale. */
  number: string
  /** True for a sale made while disconnected: its amounts are confirmed only when it is sent. */
  offline: boolean
  at: Date
  cashier?: string | null
  lines: SlipLine[]
  subtotal?: number | null
  vat?: number | null
  total: number
  method: string
  tendered?: number | null
  change?: number | null
  reprint?: boolean
}

const WIDTHS = { 80: 42, 58: 32 } as const
export type PaperMm = keyof typeof WIDTHS

function pad2(n: number): string { return String(n).padStart(2, '0') }
export function stamp(d: Date): string { return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}` }

/** Breaks a line at spaces so none is longer than `width`; a single word longer than that is cut. */
export function wrap(text: string, width: number): string[] {
  if (text.length <= width) return [text]
  const out: string[] = []
  let cur = ''
  for (const word of text.split(' ')) {
    let w = word
    while (w.length > width) { if (cur) { out.push(cur); cur = '' } out.push(w.slice(0, width)); w = w.slice(width) }
    if (!cur) cur = w
    else if (cur.length + 1 + w.length <= width) cur += ' ' + w
    else { out.push(cur); cur = w }
  }
  if (cur) out.push(cur)
  return out
}

/** Left text and right text on one line of `width` characters; the left is cut short, never the amount. */
export function twoCol(left: string, right: string, width: number): string {
  const room = width - right.length - 1
  const l = left.length > room ? left.slice(0, Math.max(0, room)) : left
  return l + ' '.repeat(Math.max(1, width - l.length - right.length)) + right
}

/**
 * The slip as lines of text for a thermal printer (a line starting "# " is a centred bold title).
 * No tax-invoice wording is added, and nothing is claimed about the slip's legal standing: it is a till slip. A VAT number is printed only when the business has one.
 */
export function slipLines(s: SlipData, paper: PaperMm = 80): string[] {
  const w = WIDTHS[paper]
  const rule = '-'.repeat(w)
  const out: string[] = [`# ${s.businessName}`]
  if (s.address) out.push(s.address)
  if (s.phone) out.push(`Tel ${s.phone}`)
  if (s.vatNumber) out.push(`VAT no. ${s.vatNumber}`)
  out.push(rule, twoCol(`Slip ${s.number}`, stamp(s.at), w))
  if (s.cashier) out.push(`Served by ${s.cashier}`)
  if (s.offline) out.push('OFFLINE SALE: amounts are confirmed when it is sent')
  if (s.reprint) out.push('*** REPRINT ***')
  out.push(rule)
  for (const l of s.lines) {
    out.push(l.name.length > w ? l.name.slice(0, w) : l.name)
    out.push(twoCol(`  ${l.qty} x ${rand(l.unitPrice)}`, rand(l.lineTotal), w))
  }
  out.push(rule)
  if (s.subtotal != null) out.push(twoCol('Subtotal', rand(s.subtotal), w))
  if (s.vat != null) out.push(twoCol('VAT included', rand(s.vat), w))
  out.push(twoCol('TOTAL', rand(s.total), w))
  out.push(twoCol(s.method, s.tendered != null ? rand(s.tendered) : '', w).trimEnd())
  if (s.change != null && s.change > 0) out.push(twoCol('Change', rand(s.change), w))
  out.push(rule, 'Thank you')
  return out.flatMap((l) => (l.startsWith('# ') ? wrap(l.slice(2), w).map((x) => '# ' + x) : wrap(l, w)))
}

function esc(t: string): string { return t.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c] as string)) }

/** The same slip as a small web page for the system print dialog (any printer with a driver). */
export function slipHtml(s: SlipData, paper: PaperMm = 80): string {
  const body = slipLines(s, paper).map((l) => (l.startsWith('# ') ? `<div class="t">${esc(l.slice(2))}</div>` : `<div>${esc(l)}</div>`)).join('')
  return `<!doctype html><html><head><meta charset="utf-8"><title>Slip ${esc(s.number)}</title><style>` +
    `@page{margin:0}body{margin:0;padding:4mm;width:${paper - 8}mm;font:12px/1.3 "Courier New",monospace}div{white-space:pre}.t{text-align:center;font-weight:bold;font-size:14px}` +
    `</style></head><body>${body}</body></html>`
}
