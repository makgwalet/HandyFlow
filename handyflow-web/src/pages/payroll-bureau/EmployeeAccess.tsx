// Employee self-service, bureau side: invite each employee to see their own payslips, leave and tax certificate copies,
// switch access off, and choose which tax certificate periods employees can see.
import { useEffect, useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import type { AccessRow, CertificateRelease } from "../../types/payEmployeeAccess.types"
import type { PayClient } from "../../types/payrollBureau.types"
import { Empty, ErrorBox, Table } from "./ui"
import { MUTED, inputStyle, btnLink, btnSecondary, pageTitle, rowStyle, cellStyle, fmtD } from "./uiStyles"
import { ACCESS_LABEL, rowActions, releasePeriodLabel } from "./selfServiceHelpers"

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback

export function BureauEmployeeAccessPage() {
  const [clients, setClients] = useState<PayClient[] | null>(null)
  const [clientId, setClientId] = useState("")
  useEffect(() => { payrollBureauApi.getClients(0, 200).then(r => setClients(r.content)).catch(() => setClients([])) }, [])
  return (
    <div>
      <h1 style={pageTitle}>Employee access</h1>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: MUTED }}>
        Invite employees to see their own payslips, leave and tax certificate copies. The invite is emailed; the employee sets their own password and confirms the last four characters of their ID or passport number.
      </p>
      <label style={{ fontSize: 12, color: MUTED, display: "block", marginBottom: 12 }}>Client{" "}
        <select aria-label="Client" style={{ ...inputStyle, width: "auto" }} value={clientId} onChange={e => setClientId(e.target.value)}>
          <option value="">{clients === null ? "Loading…" : "Choose a client…"}</option>
          {(clients ?? []).map(c => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
        </select>
      </label>
      {clientId && <ClientAccess key={clientId} clientId={clientId} />}
    </div>
  )
}

function ClientAccess({ clientId }: { clientId: string }) {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; rows?: AccessRow[]; releases?: CertificateRelease[]; error?: string } | null>(null)
  const [error, setError] = useState("")
  const [note, setNote] = useState("")
  const [busy, setBusy] = useState("")
  const thisYear = new Date().getFullYear()
  const [rel, setRel] = useState({ period: "ANNUAL", taxYear: String(thisYear) })

  useEffect(() => {
    Promise.all([payrollBureauApi.getSelfService(clientId), payrollBureauApi.getCertificateReleases(clientId)])
      .then(([rows, releases]) => setLoaded({ version, rows, releases }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load employee access") }))
  }, [clientId, version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)

  if (!cur) return <Empty text="Loading…" />
  if (cur.error || !cur.rows || !cur.releases) return <ErrorBox text={cur.error ?? "Could not load employee access"} />

  const act = async (key: string, fn: () => Promise<unknown>, done: string, fallback: string) => {
    setBusy(key); setError(""); setNote("")
    try { await fn(); setNote(done); reload() } catch (e) { setError(message(e, fallback)) } finally { setBusy("") }
  }
  const taxYear = Number(rel.taxYear)

  return (
    <div>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginBottom: 8 }}>{error}</div>}
      {note && <div role="status" style={{ color: MUTED, marginBottom: 8, fontSize: 13 }}>{note}</div>}
      {cur.rows.length === 0 ? <Empty text="This client has no active employees." /> : (
        <Table headers={["Employee", "Email", "Self-service", ""]}>
          {cur.rows.map(r => {
            const a = rowActions(r)
            return (
              <tr key={r.employeeId} style={rowStyle}>
                <td style={cellStyle}>{r.employeeName}{r.employeeNumber && <div style={{ fontSize: 11.5, color: MUTED }}>{r.employeeNumber}</div>}</td>
                <td style={cellStyle}>{r.email ?? "—"}</td>
                <td style={cellStyle}>{ACCESS_LABEL[r.status]}
                  {r.status === "INVITED" && r.inviteExpiresAt && <div style={{ fontSize: 11.5, color: MUTED }}>Link works until {fmtD(r.inviteExpiresAt)}</div>}
                  {r.status === "ACTIVE" && r.acceptedAt && <div style={{ fontSize: 11.5, color: MUTED }}>Since {fmtD(r.acceptedAt)}</div>}
                  {a.problem && <div style={{ fontSize: 11.5, color: MUTED }}>{a.problem}</div>}
                </td>
                <td style={cellStyle}>
                  {a.canInvite && <button style={btnLink} disabled={busy !== ""} onClick={() => act(r.employeeId, () => payrollBureauApi.inviteEmployee(clientId, r.employeeId), `Invite sent to ${r.email}.`, "Could not send the invite")}>{a.inviteLabel}</button>}
                  {a.canRevoke && r.accessId && <button style={btnLink} disabled={busy !== ""} onClick={() => { if (window.confirm(`Switch off ${r.employeeName}'s access?`)) act(r.employeeId, () => payrollBureauApi.revokeEmployeeAccess(clientId, r.accessId as string), "Access switched off.", "Could not switch access off") }}>Switch off</button>}
                </td>
              </tr>
            )
          })}
        </Table>
      )}

      <h2 style={{ fontSize: 15, margin: "24px 0 4px" }}>Tax certificate copies</h2>
      <p style={{ margin: "0 0 10px", fontSize: 12.5, color: MUTED }}>
        Employees only see a period's certificate copies after you make them available here, so you can check the EMP501 reconciliation first. Periods with blocking problems are never shown.
      </p>
      <div style={{ display: "flex", gap: 8, alignItems: "flex-end", marginBottom: 12 }}>
        <label style={{ fontSize: 12, color: MUTED }}>Period
          <select aria-label="Period" style={{ ...inputStyle, width: "auto", display: "block" }} value={rel.period} onChange={e => setRel({ ...rel, period: e.target.value })}>
            <option value="INTERIM">Interim (March to August)</option>
            <option value="ANNUAL">Annual (March to February)</option>
          </select>
        </label>
        <label style={{ fontSize: 12, color: MUTED }}>Tax year ending February
          <input aria-label="Tax year" type="number" style={{ ...inputStyle, width: 110, display: "block" }} value={rel.taxYear} onChange={e => setRel({ ...rel, taxYear: e.target.value })} />
        </label>
        <button style={btnSecondary} disabled={busy !== "" || !Number.isInteger(taxYear) || taxYear < 2000}
          onClick={() => act("release", () => payrollBureauApi.releaseCertificates(clientId, { period: rel.period, taxYear }), "Employees can now see these certificate copies.", "Could not make them available")}>
          Make available
        </button>
      </div>
      {cur.releases.length === 0 ? <Empty text="No certificate copies are available to employees yet." /> : (
        <Table headers={["Period", "Made available", ""]}>
          {cur.releases.map(x => (
            <tr key={`${x.period}-${x.taxYear}`} style={rowStyle}>
              <td style={cellStyle}>{releasePeriodLabel(x.period, x.taxYear)}</td>
              <td style={cellStyle}>{fmtD(x.releasedAt)}{x.releasedByName ? ` by ${x.releasedByName}` : ""}</td>
              <td style={cellStyle}><button style={btnLink} disabled={busy !== ""} onClick={() => act("unrelease", () => payrollBureauApi.unreleaseCertificates(clientId, x.period, x.taxYear), "Hidden from employees.", "Could not hide them")}>Hide</button></td>
            </tr>
          ))}
        </Table>
      )}
    </div>
  )
}
