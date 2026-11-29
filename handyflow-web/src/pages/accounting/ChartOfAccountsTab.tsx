// src/pages/accounting/ChartOfAccountsTab.tsx
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { BookOpen, Pencil, Plus, Power, X } from "lucide-react"
import { usePermission } from "../../hooks/usePermission"
import { balanceText, canActivate, canChangeCode, canChangeType, canDeactivate, visible } from "./account.logic"

interface Account {
  id: string; accountCode: string; accountName: string
  accountType: string; accountSubtype: string; isSystem: boolean
  openingBalance: number; description: string | null
  active: boolean; debit: number; credit: number; balance: number
}

const TYPE_COLOR: Record<string, { bg: string; color: string }> = {
  ASSET:     { bg: "var(--hf-info-soft)", color: "var(--hf-info-text)" },
  LIABILITY: { bg: "var(--hf-danger-soft)", color: "var(--hf-danger-text)" },
  EQUITY:    { bg: "var(--hf-violet-soft-strong)", color: "var(--hf-violet-text)" },
  INCOME:    { bg: "var(--hf-success-soft)", color: "var(--hf-success-text-strong)" },
  EXPENSE:   { bg: "var(--hf-warning-soft-strong)", color: "var(--hf-warning-text-deep)" },
}

const fmtR = (n: number) =>
  n == null ? "—" : `R ${n.toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`

const apiMessage = (e: unknown, fallback: string): string => {
  const m = (e as { response?: { data?: { message?: unknown } } } | null)?.response?.data?.message
  return typeof m === "string" && m.trim() ? m : fallback
}

const inp: React.CSSProperties = {
  width: "100%", padding: "8px 12px", border: "1.5px solid var(--hf-border)",
  borderRadius: 8, fontSize: 13, outline: "none", boxSizing: "border-box",
}

export default function ChartOfAccountsTab() {
  const qc = useQueryClient()
  const [showCreate, setShowCreate] = useState(false)
  const [form, setForm] = useState({ accountCode: "", accountName: "", accountType: "EXPENSE", accountSubtype: "", description: "" })
  const [error, setError] = useState("")
  const canAdmin = usePermission("ACCOUNTING_ADMIN")
  const [showInactive, setShowInactive] = useState(false)
  const [editing, setEditing] = useState<Account | null>(null)
  const [editForm, setEditForm] = useState({ accountCode: "", accountName: "", accountType: "EXPENSE", accountSubtype: "", description: "" })
  const [editError, setEditError] = useState("")
  const [rowError, setRowError] = useState("")
  const [confirmOffId, setConfirmOffId] = useState<string | null>(null)

  // With balances, and switched-off accounts too (the other tabs keep using the active-only list under "coa").
  const { data: all = [], isLoading, isError } = useQuery<Account[]>({
    queryKey: ["coa-balances"],
    queryFn: async () => {
      const res = await apiClient.get("/api/v1/accounting/accounts/balances")
      return (res.data?.data ?? res.data) as Account[]
    },
  })
  const accounts = visible(all, showInactive)
  const refresh = () => { qc.invalidateQueries({ queryKey: ["coa"] }); qc.invalidateQueries({ queryKey: ["coa-balances"] }) }

  const createAccount = useMutation({
    mutationFn: () => apiClient.post("/api/v1/accounting/accounts", form),
    onSuccess: () => {
      refresh()
      setShowCreate(false); setError("")
      setForm({ accountCode: "", accountName: "", accountType: "EXPENSE", accountSubtype: "", description: "" })
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to create account"),
  })

  const saveEdit = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/accounting/accounts/${editing!.id}`, editForm),
    onSuccess: () => { refresh(); setEditing(null); setEditError("") },
    onError: (e: unknown) => setEditError(apiMessage(e, "Could not save the account")),
  })
  const switchOff = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accounting/accounts/${id}/deactivate`),
    onSuccess: () => { refresh(); setConfirmOffId(null); setRowError("") },
    onError: (e: unknown) => { setConfirmOffId(null); setRowError(apiMessage(e, "Could not switch the account off")) },
  })
  const switchOn = useMutation({
    mutationFn: (id: string) => apiClient.post(`/api/v1/accounting/accounts/${id}/activate`),
    onSuccess: () => { refresh(); setRowError("") },
    onError: (e: unknown) => setRowError(apiMessage(e, "Could not switch the account on")),
  })
  const openEdit = (acc: Account) => {
    setEditing(acc); setEditError("")
    setEditForm({ accountCode: acc.accountCode, accountName: acc.accountName, accountType: acc.accountType,
      accountSubtype: acc.accountSubtype ?? "", description: acc.description ?? "" })
  }

  const grouped = accounts.reduce((acc, a) => {
    if (!acc[a.accountType]) acc[a.accountType] = []
    acc[a.accountType].push(a)
    return acc
  }, {} as Record<string, Account[]>)

  const types = ["ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE"]

  if (isLoading) return <div style={{ padding: 60, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading chart of accounts...</div>
  if (isError)   return <div style={{ padding: 60, textAlign: "center", color: "var(--hf-danger-text)" }}>Failed to load accounts</div>

  return (
    <div>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
        <div>
          <h2 style={{ fontSize: 16, fontWeight: 700, color: "var(--hf-text)", margin: 0 }}>Chart of Accounts</h2>
          <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "3px 0 0" }}>
            Standard South African chart of accounts — {accounts.length} accounts across {types.length} types
          </p>
          <label style={{ display: "inline-flex", alignItems: "center", gap: 6, fontSize: 12, color: "var(--hf-text-secondary)", marginTop: 6 }}>
            <input type="checkbox" checked={showInactive} onChange={e => setShowInactive(e.target.checked)} />
            Show switched-off accounts
          </label>
        </div>
        <div style={{ display: "flex", gap: 8 }}>
          {types.map(t => {
            const c = TYPE_COLOR[t]
            return (
              <span key={t} style={{ fontSize: 11, fontWeight: 600, background: c.bg, color: c.color,
                padding: "4px 10px", borderRadius: 20 }}>
                {t} ({grouped[t]?.length ?? 0})
              </span>
            )
          })}
        </div>
        <button onClick={() => { setShowCreate(true); setError("") }}
          style={{ display: "flex", alignItems: "center", gap: 6, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)",
            border: "none", borderRadius: 9, padding: "9px 16px", fontSize: 13, fontWeight: 600, cursor: "pointer", marginLeft: 12 }}>
          <Plus size={14} /> Add Account
        </button>
      </div>

      {rowError && (
        <div role="alert" style={{ padding: "8px 12px", marginBottom: 12, background: "var(--hf-danger-soft)", borderRadius: 8,
          fontSize: 12, color: "var(--hf-danger-text)" }}>{rowError}</div>
      )}
      <div style={{ display: "flex", flexDirection: "column", gap: 16 }}>
        {types.map(type => {
          const accs = grouped[type] ?? []
          if (accs.length === 0) return null
          const c = TYPE_COLOR[type]
          return (
            <div key={type} style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
              <div style={{ background: c.bg, padding: "10px 20px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                  <BookOpen size={14} style={{ color: c.color }} />
                  <span style={{ fontSize: 13, fontWeight: 700, color: c.color }}>{type}</span>
                  <span style={{ fontSize: 12, color: c.color, opacity: 0.7 }}>({accs.length} accounts)</span>
                </div>
                <span style={{ fontSize: 13, fontWeight: 700, color: c.color }}>
                  {fmtR(accs.reduce((s, a) => s + (a.openingBalance ?? 0), 0))} opening
                </span>
              </div>
              <table style={{ width: "100%", borderCollapse: "collapse" }}>
                <thead>
                  <tr style={{ background: "var(--hf-surface-muted)", borderBottom: "1px solid var(--hf-border-subtle)" }}>
                    {["Code", "Account Name", "Subtype", "Opening Balance", "Balance", ""].map(h => (
                      <th key={h} style={{ textAlign: "left", padding: "8px 16px", fontSize: 11,
                        fontWeight: 700, color: "var(--hf-text-faint)", textTransform: "uppercase", letterSpacing: "0.05em" }}>{h}</th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {accs.map((acc, i) => (
                    <tr key={acc.id}
                      style={{ borderBottom: i < accs.length - 1 ? "1px solid var(--hf-border-subtle)" : "none" }}
                      onMouseEnter={e => (e.currentTarget.style.background = "var(--hf-surface-muted)")}
                      onMouseLeave={e => (e.currentTarget.style.background = "var(--hf-surface)")}>
                      <td style={{ padding: "10px 16px" }}>
                        <span style={{ fontFamily: "monospace", fontSize: 13, fontWeight: 600, color: c.color }}>
                          {acc.accountCode}
                        </span>
                      </td>
                      <td style={{ padding: "10px 16px" }}>
                        <span style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{acc.accountName}</span>
                        {acc.description && (
                          <p style={{ fontSize: 11, color: "var(--hf-text-faint)", margin: "1px 0 0" }}>{acc.description}</p>
                        )}
                      </td>
                      <td style={{ padding: "10px 16px" }}>
                        <span style={{ fontSize: 11, background: "var(--hf-surface-sunken)", color: "var(--hf-text-tertiary)",
                          padding: "2px 8px", borderRadius: 10, fontWeight: 500 }}>
                          {acc.accountSubtype}
                        </span>
                      </td>
                      <td style={{ padding: "10px 16px", fontSize: 13, fontWeight: 600,
                        color: acc.openingBalance > 0 ? "var(--hf-success-text-strong)" : "var(--hf-text)" }}>
                        {fmtR(acc.openingBalance)}
                      </td>
                      <td style={{ padding: "10px 16px", fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>
                        {balanceText(acc.balance)}
                        {!acc.active && <span style={{ marginLeft: 8, fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)" }}>SWITCHED OFF</span>}
                      </td>
                      <td style={{ padding: "10px 16px", whiteSpace: "nowrap" }}>
                        {canAdmin && (
                          <span style={{ display: "inline-flex", gap: 6, alignItems: "center" }}>
                            <button aria-label={`Edit ${acc.accountName}`} title="Edit" onClick={() => openEdit(acc)}
                              style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 20, padding: "4px 7px", cursor: "pointer", color: "var(--hf-text-muted)" }}>
                              <Pencil size={12} />
                            </button>
                            {canDeactivate(acc) && (confirmOffId === acc.id ? (
                              <span style={{ display: "inline-flex", gap: 6, alignItems: "center", fontSize: 11 }}>
                                <span style={{ color: "var(--hf-danger-text)", fontWeight: 600 }}>Switch off?</span>
                                <button disabled={switchOff.isPending} onClick={() => switchOff.mutate(acc.id)}
                                  style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-text-on-solid)", background: "var(--hf-danger-text)", border: "none", padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>Yes, switch off</button>
                                <button onClick={() => setConfirmOffId(null)}
                                  style={{ fontSize: 11, color: "var(--hf-text-muted)", background: "none", border: "1px solid var(--hf-border)", padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>Keep</button>
                              </span>
                            ) : (
                              <button aria-label={`Switch off ${acc.accountName}`} title="Switch off" onClick={() => { setRowError(""); setConfirmOffId(acc.id) }}
                                style={{ background: "none", border: "1px solid var(--hf-border)", borderRadius: 20, padding: "4px 7px", cursor: "pointer", color: "var(--hf-text-faint)" }}>
                                <Power size={12} />
                              </button>
                            ))}
                            {canActivate(acc) && (
                              <button aria-label={`Switch on ${acc.accountName}`} disabled={switchOn.isPending} onClick={() => { setRowError(""); switchOn.mutate(acc.id) }}
                                style={{ fontSize: 11, fontWeight: 600, color: "var(--hf-success-text-strong)", background: "var(--hf-success-soft)", border: "none", padding: "4px 10px", borderRadius: 20, cursor: "pointer" }}>Switch on</button>
                            )}
                          </span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )
        })}
      </div>

      {editing && (
        <div role="dialog" aria-label="Edit account" style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 16 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>Edit account</h3>
              <button aria-label="Close" onClick={() => setEditing(null)} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>
            {editing.isSystem && (
              <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 12px" }}>
                A standard account: other parts of the system post to it by its code, so only the name, subtype and description can change.
              </p>
            )}
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}>
                <label htmlFor="acc-edit-code" style={{ display: "block", fontSize: 12, fontWeight: 700, marginBottom: 5 }}>Code</label>
                <input id="acc-edit-code" value={editForm.accountCode} disabled={!canChangeCode(editing)}
                  onChange={e => setEditForm(f => ({ ...f, accountCode: e.target.value }))} style={inp} />
              </div>
              <div style={{ flex: 2 }}>
                <label htmlFor="acc-edit-name" style={{ display: "block", fontSize: 12, fontWeight: 700, marginBottom: 5 }}>Name</label>
                <input id="acc-edit-name" value={editForm.accountName} onChange={e => setEditForm(f => ({ ...f, accountName: e.target.value }))} style={inp} />
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label htmlFor="acc-edit-type" style={{ display: "block", fontSize: 12, fontWeight: 700, marginBottom: 5 }}>Type</label>
              <select id="acc-edit-type" value={editForm.accountType} disabled={!canChangeType(editing)}
                onChange={e => setEditForm(f => ({ ...f, accountType: e.target.value }))} style={inp}>
                {types.map(t => <option key={t} value={t}>{t}</option>)}
              </select>
              {!canChangeType(editing) && !editing.isSystem && (
                <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 4 }}>The type is fixed once an account has journals or an opening balance.</div>
              )}
            </div>
            <div style={{ marginBottom: 14 }}>
              <label htmlFor="acc-edit-subtype" style={{ display: "block", fontSize: 12, fontWeight: 700, marginBottom: 5 }}>Subtype</label>
              <input id="acc-edit-subtype" value={editForm.accountSubtype} onChange={e => setEditForm(f => ({ ...f, accountSubtype: e.target.value }))} style={inp} />
            </div>
            <div style={{ marginBottom: 16 }}>
              <label htmlFor="acc-edit-desc" style={{ display: "block", fontSize: 12, fontWeight: 700, marginBottom: 5 }}>Description</label>
              <input id="acc-edit-desc" value={editForm.description} onChange={e => setEditForm(f => ({ ...f, description: e.target.value }))} style={inp} />
            </div>
            {editError && (
              <div role="alert" style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", borderRadius: 8, fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 12 }}>{editError}</div>
            )}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={() => setEditing(null)}
                style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button disabled={saveEdit.isPending || !editForm.accountCode.trim() || !editForm.accountName.trim()} onClick={() => saveEdit.mutate()}
                style={{ padding: "9px 20px", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700, background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", cursor: "pointer" }}>
                {saveEdit.isPending ? "Saving..." : "Save"}
              </button>
            </div>
          </div>
        </div>
      )}

      {showCreate && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(15,23,42,0.5)", display: "flex",
          alignItems: "center", justifyContent: "center", zIndex: 1000, backdropFilter: "blur(2px)" }}>
          <div style={{ background: "var(--hf-surface)", borderRadius: 16, padding: 28, width: 440, boxShadow: "0 20px 60px rgba(0,0,0,0.2)" }}>
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 20 }}>
              <h3 style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>Add Custom Account</h3>
              <button onClick={() => setShowCreate(false)}
                style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-faint)" }}><X size={18} /></button>
            </div>
            <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: "0 0 16px" }}>
              The 47 seeded accounts cover most cases — this is for the one or two a real business always ends up needing.
            </p>
            <div style={{ display: "flex", gap: 12, marginBottom: 14 }}>
              <div style={{ flex: 1 }}>
                <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Code *</label>
                <input value={form.accountCode} onChange={e => setForm(f => ({ ...f, accountCode: e.target.value }))}
                  placeholder="5250" style={inp} />
              </div>
              <div style={{ flex: 2 }}>
                <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Name *</label>
                <input value={form.accountName} onChange={e => setForm(f => ({ ...f, accountName: e.target.value }))}
                  placeholder="Security Callout Fees" style={inp} />
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Type *</label>
              <div style={{ display: "flex", gap: 6 }}>
                {types.map(t => {
                  const c = TYPE_COLOR[t]
                  const active = form.accountType === t
                  return (
                    <button key={t} type="button" onClick={() => setForm(f => ({ ...f, accountType: t }))}
                      style={{ flex: 1, padding: "7px 8px", borderRadius: 8, fontSize: 11, fontWeight: 700, cursor: "pointer",
                        border: `1.5px solid ${active ? c.color : "var(--hf-border)"}`,
                        background: active ? c.bg : "var(--hf-surface)", color: active ? c.color : "var(--hf-text-faint)" }}>
                      {t}
                    </button>
                  )
                })}
              </div>
            </div>
            <div style={{ marginBottom: 14 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Subtype (optional)</label>
              <input value={form.accountSubtype} onChange={e => setForm(f => ({ ...f, accountSubtype: e.target.value }))}
                placeholder="e.g. OPERATING" style={inp} />
            </div>
            <div style={{ marginBottom: 16 }}>
              <label style={{ display: "block", fontSize: 12, fontWeight: 700, color: "var(--hf-text-secondary)", marginBottom: 5 }}>Description (optional)</label>
              <input value={form.description} onChange={e => setForm(f => ({ ...f, description: e.target.value }))} style={inp} />
            </div>
            {error && (
              <div style={{ padding: "8px 12px", background: "var(--hf-danger-soft)", borderRadius: 8,
                fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 12 }}>{error}</div>
            )}
            <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
              <button onClick={() => setShowCreate(false)}
                style={{ padding: "9px 18px", border: "1px solid var(--hf-border)", borderRadius: 9, background: "var(--hf-surface)", fontSize: 13, cursor: "pointer", color: "var(--hf-text-secondary)" }}>Cancel</button>
              <button disabled={createAccount.isPending || !form.accountCode || !form.accountName}
                onClick={() => createAccount.mutate()}
                style={{ padding: "9px 20px", border: "none", borderRadius: 9, fontSize: 13, fontWeight: 700,
                  background: "var(--hf-accent)", color: "var(--hf-text-on-solid)", cursor: "pointer",
                  opacity: (!form.accountCode || !form.accountName) ? 0.5 : 1 }}>
                {createAccount.isPending ? "Creating..." : "Create Account"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
