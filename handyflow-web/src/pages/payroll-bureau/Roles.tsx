// Bureau roles: four named roles built on HandyFlow's own roles and permissions. All changes go through the identity
// endpoints, so its grant limits, last-administrator guard, audit trail and sign-out of changed users all still apply.
import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { Table, Empty, ErrorBox, StatusBadge } from "./ui"
import { INK, MUTED, FAINT, inputStyle, btnPrimary, btnSecondary, rowStyle, cellStyle, card, pageTitle } from "./uiStyles"
import { BUREAU_ROLES, classifyAccess, accessLabel, roleMatches, type BureauRoleTemplate } from "./bureauRoles"

interface IdentityRole { id: string; name: string; permissions: string[]; userCount: number }
interface IdentityPermission { id: string; name: string }
interface IdentityUser { id: string; email: string; firstName: string; lastName: string; status: string; roles: string[]; permissions: string[] }

const message = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback
const list = <T,>(d: unknown): T[] => (Array.isArray(d) ? d : Array.isArray((d as { content?: unknown })?.content) ? (d as { content: T[] }).content : []) as T[]

export function BureauRolesPage() {
  const [version, setVersion] = useState(0)
  const [loaded, setLoaded] = useState<{ version: number; roles?: IdentityRole[]; perms?: IdentityPermission[]; users?: IdentityUser[]; error?: string } | null>(null)
  useEffect(() => {
    Promise.all([apiClient.get("/api/v1/identity/roles"), apiClient.get("/api/v1/identity/permissions"), apiClient.get("/api/v1/identity/users")])
      .then(([r, p, u]) => setLoaded({ version, roles: list<IdentityRole>(r.data), perms: list<IdentityPermission>(p.data), users: list<IdentityUser>(u.data) }))
      .catch(e => setLoaded({ version, error: message(e, "Could not load users and roles. You need permission to view users and roles in HandyFlow.") }))
  }, [version])
  const cur = loaded?.version === version ? loaded : null
  const reload = () => setVersion(v => v + 1)

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <h1 style={pageTitle}>Roles</h1>
        <p style={{ margin: "4px 0 0", fontSize: 13, color: MUTED }}>Who can do what in the bureau. A user has one HandyFlow role, so choosing a bureau role replaces their current role, including access to other modules. People are signed out when their role changes.</p>
      </div>
      {!cur ? <Empty text="Loading…" /> : cur.error || !cur.roles || !cur.perms || !cur.users ? <ErrorBox text={cur.error ?? "Could not load roles"} /> : (
        <div style={{ display: "grid", gap: 18 }}>
          <Templates roles={cur.roles} perms={cur.perms} onChanged={reload} />
          <Users roles={cur.roles} users={cur.users} onChanged={reload} />
        </div>
      )}
    </div>
  )
}

function Templates({ roles, perms, onChanged }: { roles: IdentityRole[]; perms: IdentityPermission[]; onChanged: () => void }) {
  const [busy, setBusy] = useState("")
  const [error, setError] = useState("")
  const create = async (t: BureauRoleTemplate) => {
    setBusy(t.key); setError("")
    try {
      const ids = t.permissions.map(n => perms.find(p => p.name === n)?.id).filter((x): x is string => !!x)
      if (ids.length !== t.permissions.length) throw new Error("missing")
      await apiClient.post("/api/v1/identity/roles", { name: t.roleName, description: `Payroll Bureau: ${t.label}`, permissionIds: ids })
      onChanged()
    } catch (e) { setError(message(e, "Could not create the role. Some bureau permissions are missing from HandyFlow.")) }
    finally { setBusy("") }
  }
  const fix = async (t: BureauRoleTemplate, role: IdentityRole) => {
    setBusy(t.key); setError("")
    try {
      const keep = role.permissions.filter(n => !n.startsWith("PAYROLLBUREAU_"))
      const names = [...keep, ...t.permissions]
      const ids = names.map(n => perms.find(p => p.name === n)?.id).filter((x): x is string => !!x)
      await apiClient.put(`/api/v1/identity/roles/${role.id}/permissions`, ids)
      onChanged()
    } catch (e) { setError(message(e, "Could not update the role")) }
    finally { setBusy("") }
  }
  return (
    <div style={card}>
      <h2 style={{ margin: 0, fontSize: 16, color: INK }}>The four bureau roles</h2>
      {error && <div style={{ marginTop: 10 }}><ErrorBox text={error} /></div>}
      <div style={{ marginTop: 10 }}>
        <Table headers={["Role", "What it can do", "HandyFlow role", ""]}>
          {BUREAU_ROLES.map(t => {
            const role = roles.find(r => r.name === t.roleName)
            const ok = role ? roleMatches(t, role.permissions) : false
            return (
              <tr key={t.key} style={rowStyle}>
                <td style={{ ...cellStyle, fontWeight: 700 }}>{t.label}</td>
                <td style={{ ...cellStyle, maxWidth: 420 }}>{t.summary}</td>
                <td style={cellStyle}>
                  {!role ? <span style={{ color: FAINT }}>Not set up</span> : <>{role.name} <span style={{ color: FAINT }}>({role.userCount} user{role.userCount === 1 ? "" : "s"})</span>{!ok && <div style={{ color: "var(--hf-warning-text)", fontSize: 12 }}>Permissions differ from the standard</div>}</>}
                </td>
                <td style={cellStyle}>
                  {!role && t.key !== "ADMINISTRATOR" && <button style={btnSecondary} disabled={busy === t.key} onClick={() => create(t)}>{busy === t.key ? "Creating…" : "Create role"}</button>}
                  {role && !ok && t.key !== "ADMINISTRATOR" && <button style={btnSecondary} disabled={busy === t.key} onClick={() => fix(t, role)}>{busy === t.key ? "Updating…" : "Reset to standard"}</button>}
                </td>
              </tr>
            )
          })}
        </Table>
      </div>
    </div>
  )
}

function Users({ roles, users, onChanged }: { roles: IdentityRole[]; users: IdentityUser[]; onChanged: () => void }) {
  const [choice, setChoice] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState("")
  const [error, setError] = useState("")
  const available = BUREAU_ROLES.filter(t => roles.some(r => r.name === t.roleName))
  const apply = async (u: IdentityUser) => {
    const t = BUREAU_ROLES.find(x => x.key === choice[u.id]); const role = t && roles.find(r => r.name === t.roleName)
    if (!t || !role) return
    if (!confirm(`Give ${u.firstName} ${u.lastName} the ${t.label} role? This replaces their current role (${u.roles.join(", ") || "none"}) and signs them out.`)) return
    setBusy(u.id); setError("")
    try { await apiClient.put(`/api/v1/identity/users/${u.id}`, { firstName: u.firstName, lastName: u.lastName, roleId: role.id }); onChanged() }
    catch (e) { setError(message(e, "Could not change the role")) }
    finally { setBusy("") }
  }
  return (
    <div style={card}>
      <h2 style={{ margin: 0, fontSize: 16, color: INK }}>People</h2>
      {error && <div style={{ marginTop: 10 }}><ErrorBox text={error} /></div>}
      <div style={{ marginTop: 10 }}>
        <Table headers={["Name", "HandyFlow role", "Bureau access", "Change to", ""]}>
          {users.map(u => {
            const access = classifyAccess(u.permissions)
            return (
              <tr key={u.id} style={rowStyle}>
                <td style={cellStyle}><span style={{ fontWeight: 700 }}>{u.firstName} {u.lastName}</span><div style={{ fontSize: 11.5, color: FAINT }}>{u.email}</div></td>
                <td style={cellStyle}>{u.roles.join(", ") || "—"} {u.status !== "ACTIVE" && <StatusBadge status={u.status} />}</td>
                <td style={cellStyle}>{accessLabel(access)}</td>
                <td style={cellStyle}>
                  <select aria-label={`New role for ${u.firstName} ${u.lastName}`} value={choice[u.id] ?? ""} onChange={e => setChoice(c => ({ ...c, [u.id]: e.target.value }))} style={{ ...inputStyle, width: 170 }}>
                    <option value="">Choose a role</option>
                    {available.map(t => <option key={t.key} value={t.key}>{t.label}</option>)}
                  </select>
                </td>
                <td style={cellStyle}><button style={btnPrimary} disabled={!choice[u.id] || busy === u.id} onClick={() => apply(u)}>{busy === u.id ? "Saving…" : "Apply"}</button></td>
              </tr>
            )
          })}
        </Table>
      </div>
    </div>
  )
}
