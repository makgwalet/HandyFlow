// How invoices reach the firm's own books. Administrators only.
import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, Pick, Pill, card, errorText, fail, muted } from "./kit"
import { BASE } from "./lookups"
import { usePosting } from "./usePosting"
import type { Posting } from "./legal.logic"

const NOW = {
  OLD: { label: "Not switched on", tone: "warning", text: "Income is only counted when an invoice is paid, the bank account is not updated and most of the VAT is counted as income. Switch on the right entries with your bookkeeper." },
  ISSUE: { label: "On", tone: "success", text: "Sending an invoice posts debtors, income and VAT. A payment moves the amount from debtors to the bank account that received it." },
  NONE: { label: "Off", tone: "neutral", text: "Invoices and payments are not posted. When you switch on, everything from this time is posted on its own date." },
} as const

export function LedgerPanel() {
  const qc = useQueryClient()
  const { data: p } = usePosting(true)
  const [asking, setAsking] = useState<"ISSUE" | "NONE" | null>(null)
  const catchUp = useMutation({
    mutationFn: async () => (await apiClient.post(`${BASE}/posting/catch-up`)).data as Posting,
    onSuccess: after => {
      void qc.invalidateQueries({ queryKey: ["lp-posting"] })
      if (after.waiting > 0) toast.error(`${after.waiting} could not be posted. The reason is in Accounting, Posting problems.`)
      else toast.success("Everything is posted")
    },
    onError: e => { void fail(e, "Could not post") },
  })
  if (!p) return null
  const now = NOW[p.rule]
  return (
    <div style={{ ...card, marginBottom: 12 }}>
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
        <b>Ledger</b><Pill tone={now.tone}>{now.label}</Pill>
        <span style={{ marginLeft: "auto" }}>{p.rule === "ISSUE" ? <Btn small onClick={() => setAsking("NONE")}>Switch off</Btn> : <Btn small kind="primary" onClick={() => setAsking("ISSUE")}>Switch on</Btn>}</span>
      </div>
      <div style={{ ...muted, marginTop: 6 }}>{p.accounting ? now.text : "This firm does not have Accounting, so nothing is posted."}</div>
      {p.waiting > 0 && <div style={{ marginTop: 8, fontSize: 13 }}>{p.waiting} {p.waiting === 1 ? "entry is" : "entries are"} missing in the ledger. The reasons are in Accounting, Posting problems. <Btn small disabled={catchUp.isPending} onClick={() => catchUp.mutate()}>Post what is missing</Btn></div>}
      {p.accounting && p.toCorrect > 0 && <div style={{ marginTop: 8, fontSize: 13 }}>{p.toCorrect} {p.toCorrect === 1 ? "invoice was" : "invoices were"} paid before the switch and {p.toCorrect === 1 ? "is" : "are"} wrong in the ledger. They need a correcting journal from your bookkeeper, which a second person posts.</div>}
      {asking && <SwitchDialog posting={p} to={asking} onClose={() => setAsking(null)} />}
    </div>
  )
}

function SwitchDialog({ posting: p, to, onClose }: { posting: Posting; to: "ISSUE" | "NONE"; onClose: () => void }) {
  const qc = useQueryClient()
  const linked = p.bankAccounts.filter(b => b.linked)
  const [bank, setBank] = useState(p.businessBankAccountId ?? ""), [err, setErr] = useState("")
  const on = to === "ISSUE", needsBank = on && p.accounting
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/posting`, { rule: to, businessBankAccountId: needsBank ? bank : null }),
    onSuccess: () => { toast.success(on ? "Switched on" : "Switched off"); void qc.invalidateQueries({ queryKey: ["lp-posting"] }); onClose() },
    onError: async e => setErr(await errorText(e, "Could not change it")),
  })
  return (
    <Dialog title={on ? "Post invoices to the ledger?" : "Stop posting to the ledger?"} onClose={onClose}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind={on ? "primary" : "danger"} disabled={save.isPending || (needsBank && !bank)} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : on ? "Switch on" : "Switch off"}</Btn></>}>
      {on ? (
        <div style={{ fontSize: 13, lineHeight: 1.5, marginBottom: 12 }}>
          Sent invoices that are still unpaid are posted at once, each on its invoice date. Invoices that were already paid are left as they are, so no income is counted twice.
          {p.rule === "OLD" && <> <b>You cannot go back to the old entries</b>, only to no entries.</>}
        </div>
      ) : <div style={{ fontSize: 13, lineHeight: 1.5 }}>What is posted stays. New invoices and payments are kept but not posted, so debtors, bank and VAT in Accounting will no longer agree with your invoices.</div>}
      {needsBank && (linked.length > 0
        ? <Pick label="Business bank account, for money drawn from trust" value={bank} onChange={setBank} options={linked.map(b => [b.id, b.label] as const)} blank="Choose…" />
        : <ErrorLine text="No bank account is linked to the ledger. Link one in Accounting first." />)}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
