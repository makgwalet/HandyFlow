// src/pages/settings/NumberingSection.tsx
//
// How invoice, quote and credit note numbers are written: the code, how many digits, whether the year is in it, and the next number.
// The next number can only go up, so a number is never used twice. Numbers already issued are never changed.
import { useEffect, useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { isNumberingRows, numberingChanged, numberingProblem, previewNumber, type NumberingRow } from "../invoicing/docSettings.logic"

const URL = "/api/v1/invoicing/settings/numbering"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const field: React.CSSProperties = { padding: "8px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }

function Series({ row, year }: { row: NumberingRow; year: number }) {
  const qc = useQueryClient()
  const [code, setCode] = useState(row.typeCode)
  const [padding, setPadding] = useState(row.padding)
  const [withYear, setWithYear] = useState(row.includeYear)
  const [next, setNext] = useState(String(row.next))
  const [err, setErr] = useState("")
  const [done, setDone] = useState("")
  useEffect(() => { setCode(row.typeCode); setPadding(row.padding); setWithYear(row.includeYear); setNext(String(row.next)) }, [row])

  const nextN = Number(next)
  const problem = numberingProblem(row, code, padding, nextN)
  const changed = numberingChanged(row, code, padding, withYear, nextN)
  const save = useMutation({
    mutationFn: async () => {
      const body: Record<string, unknown> = { typeCode: code.trim().toUpperCase(), padding, includeYear: withYear }
      if (nextN !== row.next) body.nextNumber = nextN
      const r = await apiClient.put(`${URL}/${row.documentType}`, body)
      return (r.data?.data ?? r.data) as NumberingRow
    },
    onSuccess: o => {
      qc.setQueryData<NumberingRow[]>(["numbering-settings"], old => (old ?? []).map(x => (x.documentType === o.documentType ? o : x)))
      setErr(""); setDone("Saved. The next number is " + o.preview + ".")
    },
    onError: e => { setDone(""); setErr(apiMsg(e, "Could not save the numbering")) },
  })
  const shown = problem ? row.preview : previewNumber(row, code, padding, withYear, nextN, year)
  return (
    <div style={{ border: "1px solid var(--hf-border-subtle)", borderRadius: 10, padding: 14, marginBottom: 12 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap", marginBottom: 10 }}>
        <div style={{ fontWeight: 700 }}>{row.label}</div>
        <div style={{ fontSize: 13 }}>Next number: <strong aria-label={`${row.label} next number preview`}>{shown}</strong></div>
      </div>
      <div style={{ display: "flex", gap: 14, alignItems: "flex-end", flexWrap: "wrap" }}>
        <label style={{ fontSize: 13 }}>Code<br /><input aria-label={`${row.label} code`} value={code} onChange={e => setCode(e.target.value)} maxLength={6} style={{ ...field, width: 90, textTransform: "uppercase" }} /></label>
        <label style={{ fontSize: 13 }}>Digits<br /><input aria-label={`${row.label} digits`} type="number" min={3} max={10} value={padding} onChange={e => setPadding(Number(e.target.value))} style={{ ...field, width: 80 }} /></label>
        <label style={{ fontSize: 13 }}>Next number<br /><input aria-label={`${row.label} next number`} type="number" min={row.next} value={next} onChange={e => setNext(e.target.value)} style={{ ...field, width: 130 }} /></label>
        <label style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 13 }}><input type="checkbox" aria-label={`${row.label} include year`} checked={withYear} onChange={e => setWithYear(e.target.checked)} /> Include the year</label>
        <button style={btn} disabled={save.isPending || !!problem || !changed} onClick={() => save.mutate()} aria-label={`Save ${row.label} numbering`}>Save</button>
      </div>
      {problem && <div role="status" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 8 }}>{problem}</div>}
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 8 }}>{err}</div>}
      {done && <div role="status" style={{ fontSize: 13, color: "var(--hf-accent-text)", marginTop: 8 }}>{done}</div>}
    </div>
  )
}

export default function NumberingSection() {
  const { data, isError } = useQuery<NumberingRow[] | null>({
    queryKey: ["numbering-settings"], staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL); const b = r.data?.data ?? r.data; return isNumberingRows(b) ? b : null },
  })
  if (isError || data === null) return <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The numbering settings could not be loaded.</div>
  if (!data) return <div style={{ color: "var(--hf-text-muted)", fontSize: 13 }}>Loading…</div>
  const year = new Date().getFullYear()
  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        Numbers are written as company code, series code, then the number{data[0]?.tenantCode ? <> (your company code is <strong>{data[0].tenantCode}</strong>)</> : null}.
        Changes apply to new documents only; numbers already issued stay as they are. The next number can be raised, never lowered.
      </div>
      {data.map(r => <Series key={r.documentType} row={r} year={year} />)}
    </div>
  )
}
