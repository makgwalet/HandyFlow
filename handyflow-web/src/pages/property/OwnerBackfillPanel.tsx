// Owner statements and the Accounting check, plus the back-fill for statements issued before posting was on (PR-23). Sits in the Property settings.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { ownerBackfillApi, type BackfillRun } from "../../api/propertyOwnerGl.api"
import { fetchBankAccounts } from "../../api/bankAccounts"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { Btn, Banner, Field, Pill, Table, th, td, num, inp, Tile } from "./ui"
import { money, day } from "./format"

const WORDS: Record<string, string> = { DRY_RUN: "Dry run: nothing posted", RANGE_CONFIRMED: "Range confirmed", EXECUTED: "Posted", SUPERSEDED: "Replaced by a newer run" }

export default function OwnerBackfillPanel() {
  const qc = useQueryClient()
  const canRun = usePermission("PROPERTY_FINANCE") || usePermission("PROPERTY_ADMIN")
  const canApprove = usePermission("PROPERTY_APPROVE") || usePermission("PROPERTY_ADMIN")
  const check = useQuery({ queryKey: ["owner-gl-check"], queryFn: ownerBackfillApi.check, enabled: canRun || canApprove })
  const runs = useQuery({ queryKey: ["owner-gl-backfill-runs"], queryFn: ownerBackfillApi.runs, enabled: canRun || canApprove })
  const banks = useQuery({ queryKey: ["bank-accounts-options"], queryFn: fetchBankAccounts })
  const options = (Array.isArray(banks.data) ? banks.data : []).filter(b => b.active !== false)
  const run: BackfillRun | undefined = (runs.data ?? []).find(r => r.status === "DRY_RUN" || r.status === "RANGE_CONFIRMED") ?? (runs.data ?? [])[0]
  const items = useQuery({ queryKey: ["owner-gl-backfill-items", run?.id], queryFn: () => ownerBackfillApi.items(run!.id), enabled: !!run && run.status !== "SUPERSEDED" })
  const [from, setFrom] = useState(""), [to, setTo] = useState(""), [note, setNote] = useState(""), [bank, setBank] = useState("")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["owner-gl-check"] }); qc.invalidateQueries({ queryKey: ["owner-gl-backfill-runs"] }); qc.invalidateQueries({ queryKey: ["owner-gl-backfill-items"] }) }
  const fail = (m: string) => (e: unknown) => toast.error(errorMessage(e, m))
  const dry = useMutation({ mutationFn: ownerBackfillApi.dryRun, onSuccess: () => { toast.success("Dry run done. Nothing was posted."); refresh() }, onError: fail("The dry run did not work.") })
  const confirm = useMutation({ mutationFn: () => ownerBackfillApi.confirm(run!.id, { from, to, note }), onSuccess: () => { toast.success("Range confirmed."); refresh() }, onError: fail("That was not confirmed.") })
  const exec = useMutation({ mutationFn: () => ownerBackfillApi.execute(run!.id, bank || undefined), onSuccess: r => { toast.success(`Posted ${r.posted ?? 0}. Failed ${r.failed ?? 0}.`); refresh() }, onError: fail("The run did not work.") })
  const c = check.data
  if (!canRun && !canApprove) return null
  const needsBank = options.length > 1
  return (
    <div style={{ marginTop: 24 }}>
      <h4 style={{ margin: "0 0 8px" }}>Owner statements: accounting check</h4>
      {c && (
        <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(150px, 1fr))", gap: 10, marginBottom: 10 }}>
          <Tile label="Issued statements" value={String(c.issued)} />
          <Tile label="Issue journal missing" value={String(c.issueMissing)} tone={c.issueMissing ? "warn" : "ok"} />
          <Tile label="Paid journal missing" value={String(c.paidMissing)} tone={c.paidMissing ? "warn" : "ok"} />
          <Tile label="Failed and not retried" value={String(c.failed)} tone={c.failed ? "bad" : "ok"} />
        </div>
      )}
      {c && !c.enabled && <Banner tone="warn">Owner statement posting is off, so nothing is posted yet. Turn it on above, then run the back-fill.</Banner>}
      {c && c.enabled && c.issueMissing + c.paidMissing === 0 && c.failed === 0 && <Banner tone="ok">Every issued statement has its journal.</Banner>}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>This check looks at what was posted for each statement. It does not compare amounts with the ledger.</p>

      <h4 style={{ margin: "16px 0 8px" }}>Back-fill journals for earlier statements</h4>
      <Banner tone="info">Step 1: a dry run lists what would be posted and posts nothing. Step 2: a different person reads the list and confirms the date range. Step 3: the run posts. Each journal posts once.</Banner>
      {canRun && <Btn disabled={dry.isPending} onClick={() => dry.mutate()}>{dry.isPending ? "Checking…" : "Run dry run"}</Btn>}
      {run && run.status !== "SUPERSEDED" && (
        <div style={{ marginTop: 12 }}>
          <p style={{ fontSize: 13 }}><Pill tone={run.status === "EXECUTED" ? "ok" : "info"}>{WORDS[run.status]}</Pill>{" "}
            {run.items} journal{run.items === 1 ? "" : "s"} to post, {run.blocked} held back{run.earliest ? `, dated ${day(run.earliest)} to ${day(run.latest)}` : ""}.
            {run.status === "EXECUTED" && ` Posted ${run.posted ?? 0}, failed ${run.failed ?? 0}.`}</p>
          {(items.data ?? []).length > 0 && (
            <Table>
              <thead><tr><th style={th}>Date</th><th style={th}>Statement</th><th style={th}>Owner</th><th style={th}>Journal</th><th style={{ ...th, ...num }}>Amount</th><th style={th}>Note</th></tr></thead>
              <tbody>{(items.data ?? []).map(i => (
                <tr key={i.statementId + i.event}><td style={td}>{day(i.journalDate)}</td><td style={td}>{i.number ?? "–"}</td><td style={td}>{i.owner}</td>
                  <td style={td}>{i.event === "ISSUE" ? "Issued" : "Paid"}</td><td style={{ ...td, ...num }}>{money(i.amount)}</td>
                  <td style={td}>{i.problem ?? i.outcome ?? ""}</td></tr>
              ))}</tbody>
            </Table>
          )}
          {canApprove && run.status === "DRY_RUN" && run.items > 0 && (
            <div style={{ marginTop: 12, display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(180px, 1fr))", gap: 10 }}>
              <Field label="From" hint={run.earliest ? `On or before ${day(run.earliest)}` : undefined}><input aria-label="Range from" type="date" style={inp} value={from} onChange={e => setFrom(e.target.value)} /></Field>
              <Field label="To" hint={run.latest ? `On or after ${day(run.latest)}` : undefined}><input aria-label="Range to" type="date" style={inp} value={to} onChange={e => setTo(e.target.value)} /></Field>
              <Field label="What did you review?"><input aria-label="Review note" style={inp} value={note} onChange={e => setNote(e.target.value)} /></Field>
              <div style={{ alignSelf: "end" }}><Btn disabled={confirm.isPending || !from || !to || note.trim().length < 5} onClick={() => confirm.mutate()}>Confirm range</Btn></div>
            </div>
          )}
          {canApprove && run.status === "RANGE_CONFIRMED" && (
            <div style={{ marginTop: 12 }}>
              <p style={{ fontSize: 13 }}>Confirmed for {day(run.confirmedFrom)} to {day(run.confirmedTo)}: {run.confirmNote}</p>
              {needsBank && <Field label="Bank account for paid statements" hint="Needed because you have more than one bank account."><select aria-label="Bank for paid statements" style={inp} value={bank} onChange={e => setBank(e.target.value)}>
                <option value="">Choose…</option>{options.map(b => <option key={b.id} value={b.id}>{b.bankName} {b.accountName}</option>)}</select></Field>}
              <Btn disabled={exec.isPending || (needsBank && !bank)} onClick={() => exec.mutate()}>{exec.isPending ? "Posting…" : "Post these journals"}</Btn>
            </div>
          )}
        </div>
      )}
    </div>
  )
}
