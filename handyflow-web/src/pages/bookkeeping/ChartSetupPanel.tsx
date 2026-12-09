// Add accounts to a client's chart from a starter template or an imported list. Add-only: existing accounts are never changed.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorOf, rowsOf, unwrap } from "./bookkeeping.logic"
import { addedMessage, chartReady, parseChartImport, type ChartCheck, type Template } from "./chart.logic"
import { typeLabel } from "./practice.logic"
import { btn, card, danger, field, muted, primary, td, th } from "./ui"

export default function ChartSetupPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const base = `/api/v1/bookkeeping/clients/${clientId}/chart`
  const [open, setOpen] = useState(false)
  const [templateId, setTemplateId] = useState(""), [text, setText] = useState("")
  const [check, setCheck] = useState<ChartCheck | null>(null), [readProblems, setReadProblems] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null), [done, setDone] = useState<string | null>(null)
  const { data: templates = [] } = useQuery<Template[]>({ queryKey: ["bk-chart-templates", clientId], enabled: open,
    queryFn: async () => rowsOf<Template>(await apiClient.get(`${base}/templates`)).filter(t => typeof t.id === "string" && typeof t.accounts === "number") })
  const edited = () => { setCheck(null); setDone(null); setError(null); setReadProblems([]) }
  const body = () => templateId ? { templateId } : { rows: parseChartImport(text).rows }

  const preview = useMutation({
    mutationFn: async () => {
      if (!templateId) { const p = parseChartImport(text); setReadProblems(p.problems); if (p.problems.length > 0) return null }
      return unwrap(await apiClient.post(`${base}/preview`, body())) as ChartCheck
    },
    onSuccess: c => { setCheck(c); setError(null) }, onError: e => setError(errorOf(e)),
  })
  const apply = useMutation({
    mutationFn: async () => unwrap(await apiClient.post(`${base}/apply`, body())) as { added: number; alreadyThere: string[] },
    onSuccess: r => { setDone(addedMessage(r.added, r.alreadyThere?.length ?? 0)); setCheck(null); setText(""); setTemplateId(""); setError(null); qc.invalidateQueries({ queryKey: ["bk-accounts"] }) },
    onError: e => setError(errorOf(e)),
  })
  const haveInput = templateId !== "" || text.trim() !== ""

  if (!open) return (
    <div style={card}>
      <button style={btn} onClick={() => setOpen(true)}>Set up the chart from a template or a list…</button>
      {done && <span role="status" style={{ ...muted, marginLeft: 10 }}>{done}</span>}
    </div>
  )
  return (
    <div style={card}>
      <h3 style={{ marginTop: 0 }}>Set up the chart</h3>
      <p style={muted}>Add accounts from a starter chart for the kind of business, or paste or upload the client's own chart from another package. Accounts already on the chart are <b>never changed</b>; only new codes are added. The starter charts are generic starting points, not reviewed by an accountant.</p>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center", marginBottom: 8 }}>
        <label style={muted}>Starter chart{" "}
          <select aria-label="Starter chart" value={templateId} onChange={e => { setTemplateId(e.target.value); edited() }} style={field}>
            <option value="">None (use a list below)</option>
            {templates.map(t => <option key={t.id} value={t.id}>{t.name} ({t.accounts})</option>)}
          </select>
        </label>
        <label style={muted}>Upload CSV <input aria-label="Upload chart" type="file" accept=".csv,.txt,.tsv" onChange={async e => { const f = e.target.files?.[0]; if (f) { setTemplateId(""); setText(await f.text()); edited() } }} /></label>
      </div>
      {!templateId && <textarea aria-label="Chart list" value={text} onChange={e => { setText(e.target.value); edited() }} rows={6}
        placeholder={"Code,Name,Type\n7000,Depreciation,Expense\n7100,Interest Paid,Expense\n\nType can be Asset, Liability, Equity, Revenue or Expense (Income, Cost of Sales and similar words are understood)."}
        style={{ ...field, width: "100%", fontFamily: "monospace" }} />}
      <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
        <button style={btn} disabled={!haveInput || preview.isPending} onClick={() => preview.mutate()}>See what would be added</button>
        <button style={primary} disabled={!chartReady(check) || apply.isPending} onClick={() => apply.mutate()}>Add these accounts</button>
        <button style={btn} onClick={() => { setOpen(false); edited() }}>Close</button>
      </div>
      {done && <p role="status" style={muted}>{done}</p>}
      {error && <p role="alert" style={danger}>{error}</p>}
      {readProblems.length > 0 && <ul role="alert" style={danger}>{readProblems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
      {check && (
        <div style={{ marginTop: 10 }}>
          {check.problems.length > 0 && <ul role="alert" style={danger}>{check.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
          {check.alreadyThere.length > 0 && <p style={muted}>Already on the chart and left as they are: {check.alreadyThere.join(", ")}.</p>}
          {check.toAdd.length > 0 && (
            <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12 }}>
              <thead><tr><th style={th}>Code</th><th style={th}>Account</th><th style={th}>Type</th></tr></thead>
              <tbody>{check.toAdd.map(a => <tr key={a.code} style={{ borderTop: "1px solid var(--hf-border)" }}><td style={{ ...td, fontFamily: "monospace" }}>{a.code}</td><td style={td}>{a.name}</td><td style={td}>{typeLabel(a.type)}</td></tr>)}</tbody>
            </table>
          )}
          {chartReady(check) && <p style={muted}>{check.toAdd.length} new {check.toAdd.length === 1 ? "account" : "accounts"} will be added.</p>}
        </div>
      )}
    </div>
  )
}
