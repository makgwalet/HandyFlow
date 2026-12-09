// Bank statement check: compare recorded trust receipts with the bank statement. Evidence only; nothing here posts or changes a balance.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { canMatch, differenceSentence, parseStatement, statusLabel, type BankLine, type Receipt, type Summary } from "./bank.logic"

const BASE = "/api/v1/collections-agency/bank"
const unwrap = (r: any) => r.data?.data ?? r.data
const fmtMoney = (n: number) => new Intl.NumberFormat("en-ZA", { style: "currency", currency: "ZAR" }).format(n ?? 0)
const btn: React.CSSProperties = { padding: "6px 12px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", fontSize: 12.5, fontWeight: 600, cursor: "pointer" }
const inputStyle: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, fontFamily: "inherit" }
const receiptText = (r: Receipt) => `${r.clientName}${r.accountReference ? ` (${r.accountReference})` : ""} · ${fmtMoney(r.amount)} · ${r.date}`

export default function CollAgencyBankTab() {
  const qc = useQueryClient()
  const canManage = usePermission("COLLECTIONSAGENCY_MANAGE") || usePermission("COLLECTIONSAGENCY_ADMIN")
  const [filter, setFilter] = useState<"" | "UNMATCHED" | "MATCHED" | "IGNORED">("UNMATCHED")
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [bank, setBank] = useState("")
  const [ignoring, setIgnoring] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [picking, setPicking] = useState<string | null>(null)

  const lines = useQuery<BankLine[]>({ queryKey: ["ca-bank-lines", filter], queryFn: async () => unwrap(await apiClient.get(`${BASE}/lines`, { params: filter ? { status: filter } : {} })) ?? [], enabled: canManage })
  const open = useQuery<Receipt[]>({ queryKey: ["ca-bank-unverified"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/unverified-receipts`, { params: { olderThanDays: 0 } })) ?? [], enabled: canManage && picking !== null })
  const bankNum = bank.trim() === "" ? null : Number(bank.replace(/\s/g, "").replace(",", "."))
  const summary = useQuery<Summary>({ queryKey: ["ca-bank-summary", bankNum], queryFn: async () => unwrap(await apiClient.get(`${BASE}/summary`, { params: { bankBalance: bankNum } })), enabled: canManage && bankNum !== null && Number.isFinite(bankNum) })

  const refresh = () => { qc.invalidateQueries({ queryKey: ["ca-bank-lines"] }); qc.invalidateQueries({ queryKey: ["ca-bank-summary"] }); qc.invalidateQueries({ queryKey: ["ca-bank-unverified"] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const upload = useMutation({
    mutationFn: (body: { fileName: string; lines: any[] }) => apiClient.post(`${BASE}/imports`, body),
    onSuccess: (r: any) => { const d = unwrap(r); setError(null); setMessage(`${d.imported} line${d.imported === 1 ? "" : "s"} added, ${d.skippedDuplicates} already imported, ${d.autoMatched} matched automatically.`); refresh() }, onError: fail,
  })
  const match = useMutation({ mutationFn: (v: { lineId: string; transactionId: string }) => apiClient.post(`${BASE}/lines/${v.lineId}/match`, { transactionId: v.transactionId }), onSuccess: () => { setError(null); setPicking(null); refresh() }, onError: fail })
  const unmatch = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/lines/${id}/unmatch`), onSuccess: () => { setError(null); refresh() }, onError: fail })
  const ignore = useMutation({ mutationFn: (v: { id: string; reason: string }) => apiClient.post(`${BASE}/lines/${v.id}/ignore`, { reason: v.reason }), onSuccess: () => { setError(null); setIgnoring(null); setReason(""); refresh() }, onError: fail })

  async function onFile(e: React.ChangeEvent<HTMLInputElement>) {
    const f = e.target.files?.[0]
    if (!f) return
    setMessage(null); setError(null)
    const parsed = parseStatement(await f.text())
    if (parsed.missing.length) { setError("The file needs these columns: " + parsed.missing.join(", ") + "."); return }
    if (parsed.lines.length === 0) { setError("No usable lines were found in the file."); return }
    if (parsed.rowNotes.length) setMessage(parsed.rowNotes.length + " row(s) were left out because of a bad date or amount.")
    upload.mutate({ fileName: f.name, lines: parsed.lines })
  }

  if (!canManage) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>You do not have access to the bank statement check.</p>
  const rows = lines.data ?? []
  const s = summary.data

  return (
    <div style={{ maxWidth: 900 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Bank statement check</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 16px" }}>Load the trust account statement to check that each recorded receipt reached the bank. This only compares; it does not change any balance. Money out is shown but not checked here.</p>

      <div style={{ display: "flex", gap: 12, alignItems: "center", marginBottom: 14, flexWrap: "wrap" }}>
        <label style={{ ...btn, display: "inline-block" }}>Load statement (CSV)<input aria-label="Statement file" type="file" accept=".csv,text/csv" onChange={onFile} style={{ display: "none" }} /></label>
        <label style={{ fontSize: 12.5, color: "var(--hf-text-secondary)" }} htmlFor="bank-bal">Bank balance today</label>
        <input id="bank-bal" inputMode="decimal" style={{ ...inputStyle, width: 130 }} value={bank} onChange={e => setBank(e.target.value)} />
      </div>
      {message && <p role="status" style={{ fontSize: 12.5, color: "var(--hf-text-muted)" }}>{message}</p>}
      {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</p>}

      {s && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, padding: 14, marginBottom: 16, fontSize: 13 }}>
          <div>Held for clients (ledger): <strong>{fmtMoney(s.balances.ledgerHeld)}</strong> · Bank: <strong>{fmtMoney(s.balances.bankBalance)}</strong></div>
          <div style={{ marginTop: 4 }}>{differenceSentence(s)}</div>
          <div style={{ marginTop: 4, color: "var(--hf-text-muted)" }}>Bank credits not matched: {s.unmatchedCreditCount} ({fmtMoney(s.unmatchedCredits)}). Receipts with no bank line: {s.receiptsWithoutBankLineCount} ({fmtMoney(s.receiptsWithoutBankLine)}).</div>
        </div>
      )}

      <div style={{ display: "flex", gap: 6, marginBottom: 10 }}>
        {([["UNMATCHED", "To check"], ["MATCHED", "Matched"], ["IGNORED", "Ignored"], ["", "All"]] as const).map(([k, label]) => (
          <button key={k} onClick={() => setFilter(k)} aria-pressed={filter === k} style={{ ...btn, background: filter === k ? "var(--hf-surface-hover, #eef2ff)" : "var(--hf-surface)" }}>{label}</button>
        ))}
      </div>

      {lines.isLoading && <p style={{ fontSize: 12.5 }}>Loading…</p>}
      {!lines.isLoading && rows.length === 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>No statement lines here yet.</p>}
      {rows.length > 0 && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
          {rows.map((l, i) => (
            <div key={l.id} style={{ padding: "10px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <span>{l.date} · {l.description || "(no description)"}{l.reference ? ` · ${l.reference}` : ""}</span>
                <span style={{ fontWeight: 600 }}>{fmtMoney(l.amount)} · {statusLabel(l)}</span>
              </div>
              {l.matched && <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>Receipt: {receiptText(l.matched)}</div>}
              {l.status === "IGNORED" && <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>Reason: {l.ignoreReason}</div>}
              {l.status === "UNMATCHED" && l.suggestion && <div style={{ color: "var(--hf-text-muted)", marginTop: 2 }}>Possible receipt: {receiptText(l.suggestion)}. {l.reason}</div>}
              {canMatch(l) && (
                <div style={{ marginTop: 6, display: "flex", gap: 6, flexWrap: "wrap" }}>
                  {l.suggestion && <button style={btn} onClick={() => match.mutate({ lineId: l.id, transactionId: l.suggestion!.id })}>Confirm this receipt</button>}
                  <button style={btn} onClick={() => setPicking(picking === l.id ? null : l.id)}>Choose a receipt</button>
                  <button style={btn} onClick={() => { setIgnoring(ignoring === l.id ? null : l.id); setReason("") }}>Not a debtor payment</button>
                </div>
              )}
              {l.status !== "UNMATCHED" && <button style={{ ...btn, marginTop: 6 }} onClick={() => unmatch.mutate(l.id)}>Undo</button>}
              {picking === l.id && (
                <div style={{ marginTop: 6 }}>
                  {(open.data ?? []).filter(r => r.amount === l.amount).length === 0
                    ? <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>No unmatched receipt has exactly this amount.</p>
                    : (open.data ?? []).filter(r => r.amount === l.amount).map(r => <div key={r.id}><button style={{ ...btn, marginBottom: 4 }} onClick={() => match.mutate({ lineId: l.id, transactionId: r.id })}>{receiptText(r)}</button></div>)}
                </div>
              )}
              {ignoring === l.id && (
                <div style={{ marginTop: 6, display: "flex", gap: 6 }}>
                  <input aria-label="Reason" placeholder="Why is this not a debtor payment?" style={{ ...inputStyle, flex: 1 }} value={reason} onChange={e => setReason(e.target.value)} />
                  <button style={btn} disabled={reason.trim() === ""} onClick={() => ignore.mutate({ id: l.id, reason: reason.trim() })}>Save</button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
