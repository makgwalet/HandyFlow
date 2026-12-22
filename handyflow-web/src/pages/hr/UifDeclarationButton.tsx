// "UIF declaration" for one EMP201: shows what needs a look, then downloads a TEST or LIVE file to check and submit by hand.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { UIF_DECLARATION_FAILED, UIF_DECLARATION_NOTE, uifDeclarationCheckUrl, uifDeclarationUrl, validFileNumber, type UifDeclarationCheck } from "./uifDeclaration.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const btn = { background: "var(--hf-info-soft)", color: "var(--hf-info-text)", border: "none", borderRadius: 7, padding: "6px 12px", fontSize: 12, fontWeight: 600, cursor: "pointer" } as const
const fmt = (n: number) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

export default function UifDeclarationButton({ emp201Id, period }: { emp201Id: string; period: string }) {
  const [check, setCheck] = useState<UifDeclarationCheck | null>(null)
  const [fileNumber, setFileNumber] = useState(1), [error, setError] = useState("")
  const load = async (n = fileNumber) => {
    try { setError(""); setCheck(unwrap<UifDeclarationCheck>(await apiClient.get(uifDeclarationCheckUrl(emp201Id, n)))) }
    catch { setCheck(null); setError(UIF_DECLARATION_FAILED) }
  }
  const download = async (live: boolean) => {
    try {
      const res = await apiClient.get(uifDeclarationUrl(emp201Id, live, fileNumber), { responseType: "blob" })
      const url = URL.createObjectURL(new Blob([res.data], { type: "text/plain" }))
      const a = document.createElement("a"); a.href = url; a.download = check?.filename ?? "uif-declaration.txt"; a.click()
      URL.revokeObjectURL(url)
    } catch { setError(UIF_DECLARATION_FAILED) }
  }
  return (
    <div style={{ marginTop: 4 }}>
      <button type="button" onClick={() => load()} title={UIF_DECLARATION_NOTE} aria-label={`UIF declaration ${period}`} style={btn}>UIF declaration</button>
      {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4 }}>{error}</div>}
      {check && (
        <div role="region" aria-label={`UIF declaration check ${period}`} style={{ marginTop: 6, fontSize: 12, maxWidth: 360, lineHeight: 1.5 }}>
          <div>{check.employees} people · remuneration {fmt(check.totalRemuneration)} · UIF {fmt(check.totalUif)}</div>
          {!check.agreesWithEmp201 && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>The UIF total does not agree with the EMP201. Check it before submitting.</div>}
          {check.problems.length === 0 ? <div>Nothing needs a look.</div> :
            <ul aria-label="Needs a look" style={{ margin: "4px 0", paddingLeft: 16 }}>{check.problems.map((p, i) => <li key={i}>{p}</li>)}</ul>}
          <div style={{ display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
            <label htmlFor={`ud-file-${emp201Id}`}>File number</label>
            <input id={`ud-file-${emp201Id}`} type="number" min={1} max={999} value={fileNumber} style={{ width: 60 }}
              onChange={e => { const n = Number(e.target.value); setFileNumber(n); if (validFileNumber(n)) load(n) }} />
            <button type="button" disabled={!validFileNumber(fileNumber)} onClick={() => download(false)} style={btn}>Download TEST file</button>
            <button type="button" disabled={!validFileNumber(fileNumber)} onClick={() => download(true)} style={btn}>Download LIVE file</button>
          </div>
          <div style={{ color: "var(--hf-text-muted)", marginTop: 4 }}>{UIF_DECLARATION_NOTE}</div>
        </div>
      )}
    </div>
  )
}
