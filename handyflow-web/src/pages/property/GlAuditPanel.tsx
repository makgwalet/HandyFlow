// Dry run of the GL check: what Accounting holds against what Property would post today. Nothing here changes a journal.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { glAuditApi, glCsvPath, type GlRun } from "../../api/propertyGlAudit.api"
import { toast, errorMessage } from "../../store/toast.store"
import { usePermission } from "../../hooks/usePermission"
import { downloadFile } from "../agriculture/agDownload"
import { money, day } from "./format"
import { Btn, Banner, Field, Table, Tile, th, td, num, inp } from "./ui"

export default function GlAuditPanel() {
  const qc = useQueryClient()
  const finance = usePermission("PROPERTY_FINANCE"), approve = usePermission("PROPERTY_APPROVE")
  const runs = useQuery({ queryKey: ["property-gl-runs"], queryFn: glAuditApi.runs })
  const latest: GlRun | undefined = (runs.data ?? []).find(r => r.status !== "SUPERSEDED")
  const items = useQuery({ queryKey: ["property-gl-items", latest?.id], queryFn: () => glAuditApi.items(latest!.id), enabled: !!latest && (latest.differing + latest.missing + latest.duplicates + latest.orphans) > 0 })
  const [from, setFrom] = useState(""); const [to, setTo] = useState(""); const [note, setNote] = useState("")
  const refresh = () => { qc.invalidateQueries({ queryKey: ["property-gl-runs"] }); qc.invalidateQueries({ queryKey: ["property-gl-items"] }) }
  const run = useMutation({ mutationFn: glAuditApi.run, onSuccess: () => { toast.success("Check finished. Nothing was changed."); refresh() }, onError: e => toast.error(errorMessage(e, "The check did not run.")) })
  const confirm = useMutation({ mutationFn: () => glAuditApi.confirm(latest!.id, from, to, note), onSuccess: () => { toast.success("Date range confirmed. Nothing has been re-posted."); refresh() }, onError: e => toast.error(errorMessage(e, "Not confirmed.")) })
  if (!finance && !approve) return null
  const issues = latest ? latest.differing + latest.missing + latest.duplicates + latest.orphans : 0
  return (
    <div style={{ marginTop: 24, borderTop: "1px solid var(--hf-border)", paddingTop: 14 }}>
      <h3 style={{ fontSize: 15 }}>Accounting check (dry run)</h3>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 8 }}>Compares every rent transaction with the journal Accounting holds for it. It only reads. No journal is posted, reversed or changed.</div>
      {finance && <Btn disabled={run.isPending} onClick={() => run.mutate()}>{run.isPending ? "Checking…" : "Run the check"}</Btn>}
      {latest && (
        <div style={{ marginTop: 10 }}>
          <div style={{ display: "flex", gap: 10, flexWrap: "wrap", marginBottom: 8 }}>
            <Tile label="Transactions checked" value={String(latest.checked)} />
            <Tile label="Match" value={String(latest.matching)} tone="ok" />
            <Tile label="Posted differently" value={String(latest.differing)} tone={latest.differing ? "bad" : "ok"} />
            <Tile label="No journal" value={String(latest.missing)} tone={latest.missing ? "bad" : "ok"} />
            <Tile label="Duplicates" value={String(latest.duplicates)} tone={latest.duplicates ? "bad" : "ok"} />
            <Tile label="Journals with no transaction" value={String(latest.orphans)} tone={latest.orphans ? "bad" : "ok"} />
          </div>
          <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 6 }}>Run {day(latest.createdAt.slice(0, 10))}. Accounts used for "would post today": {latest.codesUsed}.{latest.earliest ? ` Affected dates run from ${day(latest.earliest)} to ${day(latest.latest!)}.` : ""}</div>
          {issues === 0 ? <Banner tone="ok">Everything Property posted matches what it would post today. No re-post is needed.</Banner> : (
            <>
              {latest.accountEffect.length > 0 && (
                <Table><thead><tr><th style={th}>Account</th><th style={{ ...th, ...num }}>Net today (Dr − Cr)</th><th style={{ ...th, ...num }}>Net after correction</th></tr></thead>
                  <tbody>{latest.accountEffect.map(a => <tr key={a.account}><td style={td}>{a.account}</td><td style={{ ...td, ...num }}>{money(a.original)}</td><td style={{ ...td, ...num }}>{money(a.proposed)}</td></tr>)}</tbody></Table>)}
              <div style={{ margin: "8px 0" }}><Btn kind="ghost" onClick={() => downloadFile(glCsvPath(latest.id), {}, "gl-audit.csv")}>Download the full list (CSV)</Btn></div>
              {(items.data ?? []).length > 0 && (
                <Table><thead><tr><th style={th}>Date</th><th style={th}>Type</th><th style={th}>Issue</th><th style={th}>Journal</th><th style={th}>Posted as</th><th style={th}>Would post as</th></tr></thead>
                  <tbody>{(items.data ?? []).slice(0, 25).map((i, k) => <tr key={k}><td style={td}>{i.txDate ? day(i.txDate) : ""}</td><td style={td}>{i.txType} {i.chargeType ?? ""}</td><td style={td}>{i.issue}</td><td style={td}>{i.entryNumber ?? "none"}</td><td style={td}>{i.original ?? ""}</td><td style={td}>{i.proposed ?? ""}</td></tr>)}</tbody></Table>)}
              {latest.status === "RANGE_CONFIRMED" ? (
                <Banner tone="info">Date range {day(latest.confirmedFrom!)} to {day(latest.confirmedTo!)} confirmed. Note: {latest.confirmNote}. Nothing has been re-posted yet.</Banner>
              ) : approve && (
                <div style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 10, marginTop: 8 }}>
                  <strong style={{ fontSize: 13 }}>Confirm the date range</strong>
                  <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Read the list first. The range must cover every affected date. This does not re-post anything.</div>
                  <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
                    <Field label="From"><input type="date" aria-label="From" value={from} onChange={e => setFrom(e.target.value)} style={inp} /></Field>
                    <Field label="To"><input type="date" aria-label="To" value={to} onChange={e => setTo(e.target.value)} style={inp} /></Field>
                  </div>
                  <Field label="What you reviewed"><input aria-label="What you reviewed" value={note} onChange={e => setNote(e.target.value)} style={inp} /></Field>
                  <Btn disabled={!from || !to || note.trim().length < 5 || confirm.isPending} onClick={() => confirm.mutate()}>Confirm range</Btn>
                </div>)}
            </>)}
        </div>)}
    </div>
  )
}
