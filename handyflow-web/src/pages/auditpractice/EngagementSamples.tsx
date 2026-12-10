// Judgmental samples of an engagement: the auditor chooses the items, records why, tests each one and concludes.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { SAMPLE_RESULT, SELECT_METHOD, money, sampleCompleteProblem, sampleProblem, sampleResultProblem, selectProblem } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice/engagements"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }
const h3: React.CSSProperties = { fontSize: 14, margin: "20px 0 6px" }

interface Row { id: string; ref: string; title: string; status: string; items: number; tested: number; exceptions: number }
interface Item { id: string; seq: number; itemRef: string; description: string | null; amount: number | null; result: string; note: string | null }
interface Detail { id: string; ref: string; title: string; populationDesc: string; populationCount: number | null; populationValue: number | null; selectionBasis: string; status: string; conclusion: string | null; selectionMethod: string; seed: number | null; populationHash: string | null
  items: Item[]; tested: number; exceptions: number; sampleValue: number | null; coveragePercent: number | null; exceptionRate: number | null }

export function SampleSection({ id, status, manage }: { id: string; status: string; manage: boolean }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [f, setF] = useState({ title: "", population: "", count: "", value: "", basis: "" })
  const [g, setG] = useState({ title: "", population: "", method: "RANDOM", size: "", threshold: "", bands: "", sizes: "", seed: "", note: "", text: "" })
  const [paste, setPaste] = useState("")
  const [test, setTest] = useState<{ item: string; result: string; note: string } | null>(null)
  const [conclusion, setConclusion] = useState("")
  const [notice, setNotice] = useState<string | null>(null)
  const list = useQuery<Row[]>({ queryKey: ["ap-samples", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/samples`)) })
  const det = useQuery<Detail>({ queryKey: ["ap-sample", id, openId], enabled: !!openId, queryFn: async () => unwrap(await apiClient.get(`${BASE}/${id}/samples/${openId}`)) })
  const refresh = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-samples", id] }); qc.invalidateQueries({ queryKey: ["ap-sample", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const num = (s: string) => (s.trim() === "" ? null : Number(s))
  const create = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/samples`, { title: f.title.trim(), populationDesc: f.population.trim(), populationCount: num(f.count), populationValue: num(f.value), selectionBasis: f.basis.trim() })),
    onSuccess: (d: Detail) => { setF({ title: "", population: "", count: "", value: "", basis: "" }); setOpenId(d?.id ?? null); refresh() }, onError: fail })
  const pick = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/samples/select`, { title: g.title.trim(), populationDesc: g.population.trim(), method: g.method, size: g.method === "STRATIFIED" ? null : Number(g.size), threshold: g.method === "HIGH_VALUE" ? Number(g.threshold) : null, bands: g.method === "STRATIFIED" ? g.bands.trim() : null, sizes: g.method === "STRATIFIED" ? g.sizes.trim() : null, seed: g.seed.trim() === "" ? null : Number(g.seed), note: g.note.trim() || null, text: g.text })),
    onSuccess: (d: Detail) => { setG({ title: "", population: "", method: "RANDOM", size: "", threshold: "", bands: "", sizes: "", seed: "", note: "", text: "" }); setOpenId(d?.id ?? null); refresh() }, onError: fail })
  const add = useMutation({ mutationFn: async () => unwrap(await apiClient.post(`${BASE}/${id}/samples/${openId}/items`, { text: paste })),
    onSuccess: (r: any) => { setPaste(""); setNotice(`${r?.added ?? 0} added, ${r?.skippedExisting ?? 0} already in the sample${r?.problems?.length ? `, ${r.problems.length} line(s) could not be read: ${r.problems.join(" ")}` : ""}.`); refresh() }, onError: fail })
  const remove = useMutation({ mutationFn: (itemId: string) => apiClient.delete(`${BASE}/${id}/samples/${openId}/items/${itemId}`), onSuccess: refresh, onError: fail })
  const save = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/samples/${openId}/items/${test!.item}/result`, { result: test!.result, note: test!.note.trim() || null }),
    onSuccess: () => { setTest(null); refresh() }, onError: fail })
  const complete = useMutation({ mutationFn: () => apiClient.post(`${BASE}/${id}/samples/${openId}/complete`, { conclusion: conclusion.trim() }), onSuccess: () => { setConclusion(""); refresh() }, onError: fail })
  const rows = list.data ?? []
  const d = det.data
  const open = manage && ["PLANNING", "FIELDWORK", "REVIEW", "REPORTING"].includes(status)
  const editable = open && d?.status === "OPEN"
  const newProblem = sampleProblem(f.title, f.population, f.basis)
  const pickProblem = selectProblem(g.title, g.population, g.size, g.text, g.method, g.threshold, g.bands, g.sizes)
  const testProblem = test ? sampleResultProblem(test.result, test.note) : null
  const doneProblem = d ? sampleCompleteProblem(d.items.length, d.tested, conclusion) : null
  return (
    <section>
      <h3 style={h3}>Samples</h3>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the samples. Please try again.</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No samples yet.</p>}
      {rows.map(r => (
        <div key={r.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <strong>{r.ref}</strong> · {r.title} · {r.status === "COMPLETED" ? "Completed" : "Open"} · {r.tested} of {r.items} tested, {r.exceptions} exception{r.exceptions === 1 ? "" : "s"}{" "}
          <button style={btn} onClick={() => { setOpenId(openId === r.id ? null : r.id); setTest(null); setNotice(null); setConclusion("") }}>{openId === r.id ? `Close ${r.ref}` : `Open ${r.ref}`}</button>
        </div>
      ))}
      {openId && d && (
        <div style={{ margin: "8px 0", padding: 10, border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13 }}>
          <div><strong>{d.ref}</strong> · {d.title}</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>Population: {d.populationDesc}{d.populationCount !== null ? ` (${d.populationCount} items)` : ""}{d.populationValue !== null ? ` · ${money(d.populationValue)}` : ""}</div>
          <div style={{ color: "var(--hf-text-secondary)" }}>Why these items: {d.selectionBasis}</div>
          {d.selectionMethod !== "JUDGMENTAL" && <div style={{ color: "var(--hf-text-secondary)" }}>Method: {SELECT_METHOD[d.selectionMethod]} · Seed {d.seed} · Population fingerprint {d.populationHash?.slice(0, 12)}</div>}
          <div style={{ marginTop: 4 }}>
            {d.items.length} selected · {d.tested} tested · {d.exceptions} exception{d.exceptions === 1 ? "" : "s"}
            {d.exceptionRate !== null && <> ({d.exceptionRate}% of those tested)</>}
            {d.sampleValue !== null && <> · Value selected {money(d.sampleValue)}</>}
            {d.coveragePercent !== null && <> ({d.coveragePercent}% of the population value)</>}
          </div>
          {d.items.map(it => (
            <div key={it.id} style={{ padding: "5px 0", borderTop: "1px solid var(--hf-border-subtle)" }}>
              {it.itemRef}{it.description ? ` · ${it.description}` : ""}{it.amount !== null ? ` · ${money(it.amount)}` : ""} · {SAMPLE_RESULT[it.result]}
              {it.note && <div style={{ color: "var(--hf-text-secondary)" }}>{it.note}</div>}
              {editable && (
                <div style={{ display: "flex", gap: 6, marginTop: 3 }}>
                  <button style={btn} onClick={() => setTest({ item: it.id, result: it.result === "PENDING" ? "NO_EXCEPTION" : it.result, note: it.note ?? "" })}>Test {it.itemRef}</button>
                  {it.result === "PENDING" && <button style={btn} onClick={() => remove.mutate(it.id)}>Remove {it.itemRef}</button>}
                </div>
              )}
              {test?.item === it.id && (
                <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 4, alignItems: "center" }}>
                  <select aria-label="Result" style={inp} value={test.result} onChange={e => setTest({ ...test, result: e.target.value })}>{Object.entries(SAMPLE_RESULT).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
                  <input aria-label="Note" style={{ ...inp, minWidth: 300 }} placeholder="What was found" value={test.note} onChange={e => setTest({ ...test, note: e.target.value })} />
                  <button style={btn} disabled={!!testProblem || save.isPending} onClick={() => save.mutate()}>Save result</button>
                  <button style={btn} onClick={() => setTest(null)}>Cancel entry</button>
                  {testProblem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{testProblem}</span>}
                </div>
              )}
            </div>
          ))}
          {editable && (
            <div style={{ marginTop: 8 }}>
              <textarea aria-label="Items to add" style={{ ...inp, width: "100%", minHeight: 70 }} placeholder={"One per line: reference, description, amount\nINV-001, Acme Ltd, 12500.00"} value={paste} onChange={e => setPaste(e.target.value)} />
              <button style={btn} disabled={!paste.trim() || add.isPending} onClick={() => add.mutate()}>Add items</button>
              {notice && <p style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{notice}</p>}
              <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
                <input aria-label="Conclusion" style={{ ...inp, minWidth: 360 }} placeholder="Conclusion on the sample" value={conclusion} onChange={e => setConclusion(e.target.value)} />
                <button style={btn} disabled={!!doneProblem || complete.isPending} onClick={() => complete.mutate()}>Complete sample</button>
                {doneProblem && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{doneProblem}</span>}
              </div>
            </div>
          )}
          {d.status === "COMPLETED" && <p style={{ marginTop: 6 }}>Conclusion: {d.conclusion} (completed; it can no longer be changed)</p>}
        </div>
      )}
      {open && (
        <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="Sample title" style={{ ...inp, minWidth: 200 }} placeholder="Title" value={f.title} onChange={e => setF({ ...f, title: e.target.value })} />
          <input aria-label="Population" style={{ ...inp, minWidth: 240 }} placeholder="Population it is drawn from" value={f.population} onChange={e => setF({ ...f, population: e.target.value })} />
          <input aria-label="Population count" style={{ ...inp, width: 110 }} inputMode="numeric" placeholder="Items (optional)" value={f.count} onChange={e => setF({ ...f, count: e.target.value })} />
          <input aria-label="Population value" style={{ ...inp, width: 140 }} inputMode="decimal" placeholder="Value (optional)" value={f.value} onChange={e => setF({ ...f, value: e.target.value })} />
          <input aria-label="Why these items" style={{ ...inp, minWidth: 260 }} placeholder="Why these items were selected" value={f.basis} onChange={e => setF({ ...f, basis: e.target.value })} />
          <button style={btn} disabled={!!newProblem || create.isPending} onClick={() => create.mutate()}>Start sample</button>
        </div>
      )}
      {open && (
        <details style={{ marginTop: 10 }}>
          <summary style={{ fontSize: 13, cursor: "pointer" }}>Select from a population (random, systematic, monetary-unit, high-value or stratified)</summary>
          <div style={{ display: "flex", gap: 6, flexWrap: "wrap", marginTop: 6 }}>
            <input aria-label="Selection title" style={{ ...inp, minWidth: 200 }} placeholder="Title" value={g.title} onChange={e => setG({ ...g, title: e.target.value })} />
            <input aria-label="Selection population" style={{ ...inp, minWidth: 240 }} placeholder="Population it is drawn from" value={g.population} onChange={e => setG({ ...g, population: e.target.value })} />
            <select aria-label="Selection method" style={inp} value={g.method} onChange={e => setG({ ...g, method: e.target.value })}>{Object.entries(SELECT_METHOD).map(([k, l]) => <option key={k} value={k}>{l}</option>)}</select>
            {g.method === "HIGH_VALUE" && <input aria-label="Threshold" style={{ ...inp, width: 130 }} inputMode="decimal" placeholder="Threshold amount" value={g.threshold} onChange={e => setG({ ...g, threshold: e.target.value })} />}
            {g.method === "STRATIFIED" && <>
              <input aria-label="Band limits" style={{ ...inp, width: 170 }} placeholder="Band limits, e.g. 10000, 100000" value={g.bands} onChange={e => setG({ ...g, bands: e.target.value })} />
              <input aria-label="Number to draw from each stratum" style={{ ...inp, width: 190 }} placeholder="Draw from each, e.g. 5, 10, 20" value={g.sizes} onChange={e => setG({ ...g, sizes: e.target.value })} />
            </>}
            {g.method !== "STRATIFIED" && <input aria-label="Sample size" style={{ ...inp, width: 110 }} inputMode="numeric" placeholder={g.method === "HIGH_VALUE" ? "Random from the rest" : "Sample size"} value={g.size} onChange={e => setG({ ...g, size: e.target.value })} />}
            <input aria-label="Seed" style={{ ...inp, width: 140 }} inputMode="numeric" placeholder="Seed (optional)" value={g.seed} onChange={e => setG({ ...g, seed: e.target.value })} />
            <input aria-label="Selection note" style={{ ...inp, minWidth: 220 }} placeholder="Note (optional)" value={g.note} onChange={e => setG({ ...g, note: e.target.value })} />
            <textarea aria-label="Population list" style={{ ...inp, width: "100%", minHeight: 80 }} placeholder={"The whole population, one per line: reference, description, amount"} value={g.text} onChange={e => setG({ ...g, text: e.target.value })} />
            <button style={btn} disabled={!!pickProblem || pick.isPending} onClick={() => pick.mutate()}>Select sample</button>
            {pickProblem && g.text.trim() && <span style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>{pickProblem}</span>}
          </div>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Monetary-unit selection needs an amount on every line (all above nil); larger amounts are more likely to be picked, and items at least as large as the interval are always picked, so fewer items than the size can result. High-value selection takes every item at or above the threshold (so it needs an amount on every line) and draws the stated number at random from the items below it. Stratified selection splits the population into amount bands (the limits you give, so two limits make three bands: below the first, between, and at or above the last), needs an amount on every line, and draws the number you state at random from each band; asking for as many as a band holds takes all of it. The seed is recorded (one is drawn if you leave it empty). The same population, method, size and seed give the same items, so the selection can be repeated and checked. Items are not stored for the whole population, only the sample, with a fingerprint of the population.</p>
        </details>
      )}
      <p style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Where you choose the items yourself, you record why. Whatever the method, the figures show what was selected and tested; they make no claim about the population beyond that. A completed sample cannot be changed.</p>
    </section>
  )
}
