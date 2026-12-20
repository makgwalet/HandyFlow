// Insurance settings: the second-person check on claim settlements, and who is limited to which types of cover.
import { useEffect, useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { toast } from "../../store/toast.store"
import { Btn, Empty, ErrorLine, SectionTitle, card, muted, th, td, inp } from "../projects/tabs/pmKit"
import { BrokerLinksCard } from "./BrokerLinksCard"
import { LINES, entityScopeText, postingProblem, postingRequest, scopeText, settingsProblem, settingsRequest, toggleLine } from "./insurance.logic"

interface Settings { separateSettlement: boolean; settlementApprovalOver: number | null; approveCancel: boolean; approveLowerSum: boolean }
interface UserRow { id: string; name: string; email: string; lines: string[]; entityIds: string[] }
interface AccountOptions { current: { postToAccounts: boolean; expenseAccountId: string | null; bankAccountId: string | null; spreadPremiums: boolean; prepaidAccountId: string | null }; expenseAccounts: { id: string; code: string; name: string }[]; bankAccounts: { id: string; name: string }[]; assetAccounts: { id: string; code: string; name: string }[] }
const BASE = "/api/v1/insurance/settings"
const unwrap = <T,>(r: any) => ((r.data as any)?.data ?? r.data) as T

export default function SettingsTab() {
  const qc = useQueryClient()
  const settings = useQuery<Settings>({ queryKey: ["ins-settings"], queryFn: async () => unwrap<Settings>(await apiClient.get(BASE)) })
  const users = useQuery<UserRow[]>({ queryKey: ["ins-settings-users"], queryFn: async () => unwrap<UserRow[]>(await apiClient.get(`${BASE}/users`)) ?? [] })
  const accounts = useQuery<AccountOptions>({ queryKey: ["ins-settings-accounts"], retry: false, queryFn: async () => unwrap<AccountOptions>(await apiClient.get(`${BASE}/accounts`)) })
  const [postOn, setPostOn] = useState(false), [expenseId, setExpenseId] = useState(""), [bankId, setBankId] = useState(""), [postErr, setPostErr] = useState("")
  const [spreadOn, setSpreadOn] = useState(false), [prepaidId, setPrepaidId] = useState("")
  useEffect(() => { const c = accounts.data?.current; if (c) { setPostOn(c.postToAccounts); setExpenseId(c.expenseAccountId ?? ""); setBankId(c.bankAccountId ?? ""); setSpreadOn(!!c.spreadPremiums); setPrepaidId(c.prepaidAccountId ?? "") } }, [accounts.data])
  const savePosting = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/accounts`, postingRequest(postOn, expenseId, bankId, spreadOn, prepaidId)),
    onSuccess: () => { toast.success("Accounts setup saved"); qc.invalidateQueries({ queryKey: ["ins-settings-accounts"] }) },
    onError: async e => setPostErr(await errorText(e, "That did not work")),
  })
  const goPosting = () => { const p = postingProblem(postOn, expenseId, bankId, spreadOn, prepaidId); if (p) { setPostErr(p); return } setPostErr(""); savePosting.mutate() }
  const [on, setOn] = useState(false)
  const [over, setOver] = useState("")
  const [cancelOn, setCancelOn] = useState(false)
  const [lowerOn, setLowerOn] = useState(false)
  const [err, setErr] = useState("")
  useEffect(() => { if (settings.data) { setOn(settings.data.separateSettlement); setOver(settings.data.settlementApprovalOver == null ? "" : String(settings.data.settlementApprovalOver)); setCancelOn(!!settings.data.approveCancel); setLowerOn(!!settings.data.approveLowerSum) } }, [settings.data])
  const save = useMutation({
    mutationFn: () => apiClient.put(BASE, settingsRequest(on, over, cancelOn, lowerOn)),
    onSuccess: () => { toast.success("Settings saved"); qc.invalidateQueries({ queryKey: ["ins-settings"] }) },
    onError: async e => setErr(await errorText(e, "That did not work")),
  })
  const scope = useMutation({
    mutationFn: (v: { id: string; lines: string[] }) => apiClient.put(`${BASE}/users/${v.id}/scope`, { lines: v.lines }),
    onSuccess: () => { toast.success("Access saved"); qc.invalidateQueries({ queryKey: ["ins-settings-users"] }) },
    onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const entities = useQuery<{ id: string; name: string }[]>({ queryKey: ["ins-entities"], queryFn: async () => { const d = ((await apiClient.get("/api/v1/insurance/policies/entities")).data as any)?.data; return Array.isArray(d) ? d : [] } })
  const entityScope = useMutation({
    mutationFn: (v: { id: string; entityIds: string[] }) => apiClient.put(`${BASE}/users/${v.id}/entities`, { entityIds: v.entityIds }),
    onSuccess: () => { toast.success("Access saved"); qc.invalidateQueries({ queryKey: ["ins-settings-users"] }) },
    onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const go = () => { const p = settingsProblem(over); if (p) { setErr(p); return } setErr(""); save.mutate() }
  if (settings.isLoading) return <Empty>Loading…</Empty>
  if (settings.isError) return <Empty>Could not load the settings. Only Insurance administrators can see this page.</Empty>
  return (
    <div>
      <SectionTitle>Insurance settings</SectionTitle>
      <div style={{ ...card, marginBottom: 16 }}>
        <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 6 }}>Second person for claim settlements</div>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
          <input type="checkbox" checked={on} onChange={e => setOn(e.target.checked)} /> Settling a claim needs a claims approver, and not the person who recorded the insurer's decision
        </label>
        {on && <div style={{ maxWidth: 280, marginTop: 10 }}>
          <label style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>Only for settlements above (R), optional</label>
          <input type="number" min="0" value={over} onChange={e => setOver(e.target.value)} style={inp} aria-label="Threshold" />
        </div>}
        <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Second person for policy changes</div>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, marginBottom: 6 }}>
          <input type="checkbox" checked={cancelOn} onChange={e => setCancelOn(e.target.checked)} aria-label="Approve cancelling" /> Cancelling a policy needs another approver to approve it
        </label>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
          <input type="checkbox" checked={lowerOn} onChange={e => setLowerOn(e.target.checked)} aria-label="Approve lowering" /> Lowering a sum insured needs another approver to approve it
        </label>
        <div style={{ ...muted, marginTop: 8 }}>All three are off by default. Requests wait in Approvals and nothing changes until they are approved. If you are the only person who can approve, you are let through and it is noted in the audit trail.</div>
        {err && <ErrorLine text={err} />}
        <div style={{ marginTop: 10 }}><Btn kind="primary" disabled={save.isPending} onClick={go}>{save.isPending ? "Saving…" : "Save"}</Btn></div>
      </div>

      <div style={{ ...card, marginBottom: 16 }}>
        <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 6 }}>Premiums to Accounts</div>
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
          <input type="checkbox" checked={postOn} onChange={e => setPostOn(e.target.checked)} aria-label="Post premiums to Accounts" /> When a premium is marked paid, post it to Accounts
        </label>
        {accounts.isError ? <div style={{ ...muted, marginTop: 8 }}>Could not load your Accounts. Check that Accounts is set up and try again.</div> : postOn && (
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, marginTop: 10, maxWidth: 560 }}>
            <div>
              <label style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>Expense account</label>
              <select value={expenseId} onChange={e => setExpenseId(e.target.value)} style={inp} aria-label="Expense account">
                <option value="">Choose…</option>
                {(accounts.data?.expenseAccounts ?? []).map(a => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
              </select>
            </div>
            <div>
              <label style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>Paid from bank account</label>
              <select value={bankId} onChange={e => setBankId(e.target.value)} style={inp} aria-label="Bank account">
                <option value="">Choose…</option>
                {(accounts.data?.bankAccounts ?? []).map(b => <option key={b.id} value={b.id}>{b.name}</option>)}
              </select>
            </div>
          </div>)}
        {postOn && !accounts.isError && (
          <div style={{ marginTop: 12 }}>
            <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13 }}>
              <input type="checkbox" checked={spreadOn} onChange={e => setSpreadOn(e.target.checked)} aria-label="Spread premiums over the months" /> Spread a premium paid in advance over the months it covers
            </label>
            {spreadOn && <div style={{ maxWidth: 270, marginTop: 8 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 600, marginBottom: 4 }}>Prepaid account</label>
              <select value={prepaidId} onChange={e => setPrepaidId(e.target.value)} style={inp} aria-label="Prepaid account">
                <option value="">Choose…</option>
                {(accounts.data?.assetAccounts ?? []).map(a => <option key={a.id} value={a.id}>{a.code} {a.name}</option>)}
              </select>
              <div style={muted}>Paid in advance goes here first, then a part moves to expense at the end of each month. Cover of under two months is charged in full.</div>
            </div>}
          </div>)}
        <div style={{ ...muted, marginTop: 8 }}>Off by default. Each payment is posted once: charged to the expense account and taken from the bank account on the day it was paid. Insurance premiums carry no VAT. Payments marked paid before this is switched on are not posted. A payment that is in Accounts cannot be put back as unpaid until its journal is reversed there.</div>
        {postErr && <ErrorLine text={postErr} />}
        <div style={{ marginTop: 10 }}><Btn kind="primary" disabled={savePosting.isPending || accounts.isError} onClick={goPosting}>{savePosting.isPending ? "Saving…" : "Save"}</Btn></div>
      </div>

      <BrokerLinksCard />

      <div style={{ fontSize: 13, fontWeight: 700, margin: "6px 0" }}>Who sees which types of cover</div>
      <div style={{ ...muted, marginBottom: 8 }}>Tick nothing to let a person see all cover. A limited person cannot see the overview, cover gaps or other types of cover.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {users.isLoading ? <Empty>Loading…</Empty> : (users.data ?? []).length === 0 ? <Empty>No staff found.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Person</th>{LINES.map(([v, l]) => <th key={v} style={th}>{l}</th>)}<th style={th}>Sees</th></tr></thead>
            <tbody>{(users.data ?? []).map(u => (
              <tr key={u.id}>
                <td style={td}><b>{u.name || u.email}</b><div style={muted}>{u.email}</div></td>
                {LINES.map(([v, l]) => (
                  <td key={v} style={td}><input type="checkbox" aria-label={`${u.name || u.email}: ${l}`} checked={u.lines.includes(v)} disabled={scope.isPending}
                    onChange={() => scope.mutate({ id: u.id, lines: toggleLine(u.lines, v) })} /></td>))}
                <td style={td}>{scopeText(u.lines)}</td>
              </tr>))}</tbody>
          </table>)}
      </div>

      {(entities.data ?? []).length > 0 && <>
        <div style={{ fontSize: 13, fontWeight: 700, margin: "14px 0 6px" }}>Who sees which entities</div>
        <div style={{ ...muted, marginBottom: 8 }}>Tick nothing to let a person see policies of every entity. A person limited to entities does not see policies that have no entity, and cannot see the overview, cover gaps or contractor certificates.</div>
        <div style={{ ...card, padding: 0, overflowX: "auto" }}>
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Person</th><th style={th}>Entities</th><th style={th}>Sees</th></tr></thead>
            <tbody>{(users.data ?? []).map(u => (
              <tr key={u.id}>
                <td style={td}><b>{u.name || u.email}</b></td>
                <td style={td}>{(entities.data ?? []).map(e => (
                  <label key={e.id} style={{ display: "inline-flex", gap: 4, alignItems: "center", marginRight: 12, fontSize: 13 }}>
                    <input type="checkbox" aria-label={`${u.name || u.email}: entity ${e.name}`} checked={(u.entityIds ?? []).includes(e.id)} disabled={entityScope.isPending}
                      onChange={() => entityScope.mutate({ id: u.id, entityIds: toggleLine(u.entityIds ?? [], e.id) })} /> {e.name}
                  </label>))}</td>
                <td style={td}>{entityScopeText(u.entityIds ?? [])}</td>
              </tr>))}</tbody>
          </table>
        </div>
      </>}
    </div>
  )
}
