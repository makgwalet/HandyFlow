// src/pages/hr/EmployeesTab.tsx
// KEY FIXES:
// 1. API unwrap — was r.data / page?.content, needs r.data?.data?.content (ApiResponse wrapper)
// 2. SA ID Luhn validation with DOB/gender auto-fill
// 3. Net salary live preview
// 4. Edit employee modal
// 5. Status SUSPENDED added
// 6. Rejection reason on terminate
import { useEffect, useState } from "react"
import { useLocation, useNavigate } from "react-router-dom"
import { PortalInviteDialog } from "./PortalInviteDialog"
import MedicalSchemeModal from "./MedicalSchemeModal"
import EmployeeBenefitsModal from "./EmployeeBenefitsModal"
import PayAdjustmentsModal from "./PayAdjustmentsModal"
import EtiModal from "./EtiModal"
import { keepPreviousData, useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import { DataGrid, type Column } from "../../components/ui/DataGrid"
import { Dialog } from "../../components/ui/Dialog"
import { Drop } from "../../components/ui/Drop"
import { EmptyState } from "../../components/ui/EmptyState"
import { SelectField, TextField } from "../../components/ui/fields"
import { useGrid } from "../../components/ui/grid"
import StatTile from "../../components/ui/StatTile"
import { useAuth } from "../../hooks/useAuth"
import ForeignIdentityFields from "./ForeignIdentityFields"
import EmployeeProfileModal from "./EmployeeProfileModal"
import { EMPTY_FOREIGN, EXPIRING_FILTERS, endingBadge, expiringParam, expiryState, expiryText, foreignBody, fromServer, permitLabel, type ForeignBody } from "./foreignIdentity.logic"
import HrRoleTemplates from "./HrRoleTemplates"
import { canSeeUserRights, userRightsHeadline, userRightsLossText, type UserRightsReview } from "./userRights.logic"
import { END_TYPES, employeeRights, terminationProblem, terminationQuery, today } from "./employees.logic"
import TerminationApprovals from "./TerminationApprovals"
import StatusChanges, { StatusChangeDialog } from "./StatusChanges"
import { ApprovalsModal, HistoryModal, ReportingModal, RequestChangeModal } from "./EmployeeChanges"
import { Plus, Users, AlertCircle } from "lucide-react"

interface Employee {
  id: string; employeeNumber: string; firstName: string; lastName: string; fullName: string
  idNumber: string | null; taxNumber: string | null; dateOfBirth: string | null
  gender: string | null; race: string | null; email: string | null; phone: string | null
  employmentType: string; jobTitle: string | null; department: string | null
  startDate: string; endDate: string | null; status: string
  // Personal data and pay are null when the caller may not see them; these flags say which it is.
  canSeeSensitive: boolean; canSeeCompensation: boolean
  grossSalary: number | null; payFrequency: string | null
  medicalAidContribution: number | null; pensionContribution: number | null; travelAllowance: number | null
  bankName: string | null; bankAccountMasked: string | null; bankBranchCode: string | null
  emergencyContactName: string | null; emergencyContactPhone: string | null; notes?: string | null
  managerId: string | null; managerName: string | null; userId: string | null; terminationReason: string | null
  bankAccountType?: string | null
  foreign?: ForeignBody | null   // passport and work permit; null when the caller may not see personal data
}

// Correct ApiResponse unwrap — handles both wrapped and bare responses
const pageOf = (r: any): { rows: Employee[]; total: number } => { const p = r.data?.data ?? r.data, rows: Employee[] = p?.content ?? (Array.isArray(p) ? p : []); return { rows, total: p?.totalElements ?? rows.length } }
const readable = (code: string) => code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, " ")
const COUNTED = ["ACTIVE", "ON_LEAVE", "PROBATION", "SUSPENDED"]
const unwrapList = (r: any): any[] => { const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : (d?.content ?? []) }
const fmtR    = (n: any) => n != null ? `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}` : "—"
const fmtDate = (d: any) => d ? new Date(d).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" }) : "—"

const STATUS_CFG: Record<string, { tone: ChipTone; label: string }> = {
  ACTIVE: { tone: "ok", label: "Active" }, ON_LEAVE: { tone: "warn", label: "On leave" }, PROBATION: { tone: "accent", label: "Probation" },
  SUSPENDED: { tone: "info", label: "Suspended" }, TERMINATED: { tone: "bad", label: "Terminated" },
}

const EMP_TYPES   = ["PERMANENT","FIXED_TERM","PART_TIME","CASUAL","CONTRACTOR"]
const GENDERS     = ["MALE","FEMALE","NON_BINARY","PREFER_NOT_TO_SAY"]
const RACES       = ["AFRICAN","COLOURED","INDIAN","WHITE","OTHER"]
const DEPARTMENTS = ["MANAGEMENT","FINANCE","HR","OPERATIONS","TECHNICAL","SALES","ADMIN","LOGISTICS","OTHER"]
const PAY_FREQS   = ["MONTHLY","FORTNIGHTLY","WEEKLY"]
const SA_BANKS    = ["ABSA","FNB","STANDARD BANK","NEDBANK","CAPITEC","INVESTEC","AFRICAN BANK","OTHER"]

// SA ID Luhn validation — 13 digits, checksum, DOB+gender decode
const validateSaId = (id: string): { valid: boolean; dob?: string; gender?: string } => {
  if (!/^\d{13}$/.test(id)) return { valid: false }
  const d = id.split("").map(Number)
  let sum = 0
  for (let i = 0; i < 12; i++) {
    let x = d[i]
    if (i % 2 !== 0) { x *= 2; if (x > 9) x -= 9 }
    sum += x
  }
  if ((10 - (sum % 10)) % 10 !== d[12]) return { valid: false }
  const yr = parseInt(id.slice(0, 2))
  const mo = parseInt(id.slice(2, 4))
  const dy = parseInt(id.slice(4, 6))
  const fullYr = yr < 30 ? 2000 + yr : 1900 + yr
  const dob = `${fullYr}-${String(mo).padStart(2, "0")}-${String(dy).padStart(2, "0")}`
  const gender = parseInt(id.slice(6, 10)) >= 5000 ? "MALE" : "FEMALE"
  return { valid: true, dob, gender }
}

const EMPTY_FORM = {
  firstName: "", lastName: "", idNumber: "", taxNumber: "", dateOfBirth: "", gender: "",
  race: "", email: "", phone: "", startDate: "", employmentType: "PERMANENT",
  jobTitle: "", department: "", grossSalary: "", payFrequency: "MONTHLY",
  bankName: "", bankAccountNumber: "", bankBranchCode: "",
  medicalAidContribution: "", pensionContribution: "", travelAllowance: "",
  emergencyContactName: "", emergencyContactPhone: "", notes: "",
  foreign: EMPTY_FOREIGN,
}

export default function EmployeesTab() {
  const qc = useQueryClient()
  const nav = useNavigate(), location = useLocation()
  const grid = useGrid({ filters: ["status", "ending"] })
  const [editing, setEditing]       = useState<Employee | null>(null)
  const [selected, setSelected]     = useState<Employee | null>(null)
  const [profileOf, setProfileOf]     = useState<Employee | null>(null)
  const [terminating, setTerminating] = useState<Employee | null>(null)
  const [statusFor, setStatusFor] = useState<Employee | null>(null)
  const [inviting, setInviting] = useState<Employee | null>(null)
  const [medicalFor, setMedicalFor] = useState<Employee | null>(null)
  const [benefitsFor, setBenefitsFor] = useState<Employee | null>(null)
  const [payItemsFor, setPayItemsFor] = useState<Employee | null>(null)
  const [etiFor, setEtiFor] = useState<Employee | null>(null)
  const [endDate, setEndDate]       = useState("")
  const [reason, setReason]         = useState("")
  const [endType, setEndType]       = useState("")
  const [noticeOn, setNoticeOn]       = useState("")
  const [outcome, setOutcome]         = useState("")
  useEffect(() => {
    const st = location.state as { registered?: string; schemeFailed?: string } | null
    if (st?.registered) { setOutcome(`${st.registered} was registered.${st.schemeFailed ? ` The medical scheme was not saved (${st.schemeFailed}). Add it from the employee's Medical scheme button.` : ""}`); nav(location.pathname, { replace: true, state: null }) }
  }, [location, nav])
  const { user } = useAuth() as { user?: { permissions?: string[] } }
  const rights = employeeRights(user?.permissions ?? [])
  const seesUserRights = canSeeUserRights(user?.permissions ?? [])
  const userRights = useQuery<UserRightsReview>({
    queryKey: ["hr-user-rights-review"],
    queryFn: async () => { const r: any = await apiClient.get("/api/v1/hr/access-review/user-rights"); return r.data?.data ?? r.data },
    enabled: seesUserRights,
  })
  const [changeFor, setChangeFor]   = useState<{ kind: "pay" | "bank"; emp: Employee } | null>(null)
  const [historyFor, setHistoryFor] = useState<Employee | null>(null)
  const [reportingFor, setReportingFor] = useState<Employee | null>(null)
  const [showApprovals, setShowApprovals] = useState(false)
  const [form, setForm]             = useState(EMPTY_FORM)
  const [error, setError]           = useState("")
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [idState, setIdState]       = useState<{ valid: boolean | null; msg: string }>({ valid: null, msg: "" })

  const { search } = grid, { status, ending } = grid.filters
  const employees = useQuery({
    queryKey: ["hr-employees", search, status, ending, grid.page, grid.size], placeholderData: keepPreviousData,
    queryFn: async () => {
      const params = new URLSearchParams({ page: String(grid.page), size: String(grid.size) })
      if (search) params.set("search", search)
      if (status) params.set("status", status)
      const within = rights.sensitive ? expiringParam(ending) : null
      if (within !== null) params.set("expiringWithin", within)
      return pageOf(await apiClient.get(`/api/v1/hr/employees?${params}`))
    },
  })
  // Counted by the server, so they are right however many people there are.
  const counts = useQueries({ queries: COUNTED.map(st => ({ queryKey: ["hr-employees", "count", st], queryFn: async () => pageOf(await apiClient.get(`/api/v1/hr/employees?size=1&status=${st}`)).total })) })

  const showPay = rights.compensation
  const { data: waiting = [] } = useQuery<unknown[]>({
    queryKey: ["hr-employee-changes", "pending"], enabled: showPay,
    queryFn: async () => unwrapList(await apiClient.get("/api/v1/hr/employee-changes/pending")),
  })

  const updateEmployee = useMutation({
    mutationFn: ({ id, body }: { id: string; body: any }) => apiClient.put(`/api/v1/hr/employees/${id}`, body),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ["hr-employees"] }); setEditing(null); setForm(EMPTY_FORM); setError("") },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to update employee"),
  })

  const terminateEmployee = useMutation({
    mutationFn: ({ id, date, why }: { id: string; date: string; why: string }) =>
      apiClient.post(`/api/v1/hr/employees/${id}/terminate?${terminationQuery(date, why, endType, noticeOn)}`),
    onSuccess: (res: { data?: { message?: string } }) => {
      qc.invalidateQueries({ queryKey: ["hr-employees"] }); setTerminating(null); setSelected(null); setEndDate(""); setReason(""); setEndType(""); setNoticeOn(""); setError("")
      setOutcome(res?.data?.message ?? "Employee terminated.")
    },
    onError: (e: any) => setError(e.response?.data?.message ?? "Failed to terminate employee"),
  })

  const handleIdChange = (val: string) => {
    setForm(f => ({ ...f, idNumber: val }))
    if (val.length === 13) {
      const r = validateSaId(val)
      if (r.valid) {
        setIdState({ valid: true, msg: "Valid SA ID — DOB and gender auto-filled" })
        setForm(f => ({ ...f, idNumber: val, dateOfBirth: r.dob!, gender: r.gender ?? f.gender }))
      } else {
        setIdState({ valid: false, msg: "Invalid ID number — checksum failed" })
      }
    } else { setIdState({ valid: null, msg: "" }) }
  }

  // Editing sends working details only. Pay and bank details change through a request that someone else approves.
  const toEditBody = (f: typeof EMPTY_FORM, withPersonal: boolean) => ({
    email: f.email || "", phone: f.phone || "", employmentType: f.employmentType,
    jobTitle: f.jobTitle || "", department: f.department || "",
    ...(withPersonal ? {
      idNumber: f.idNumber || "", taxNumber: f.taxNumber || "", dateOfBirth: f.dateOfBirth || null,
      gender: f.gender || "", race: f.race || "",
      emergencyContactName: f.emergencyContactName || "", emergencyContactPhone: f.emergencyContactPhone || "",
      foreign: foreignBody(f.foreign),   // the whole block, so clearing a field clears it
    } : {}),
  })

  const openEdit = (emp: Employee) => {
    setEditing(emp)
    setForm({
      firstName: emp.firstName, lastName: emp.lastName, idNumber: emp.idNumber ?? "",
      taxNumber: emp.taxNumber ?? "", dateOfBirth: emp.dateOfBirth ?? "", gender: emp.gender ?? "",
      race: emp.race ?? "", email: emp.email ?? "", phone: emp.phone ?? "",
      startDate: emp.startDate, employmentType: emp.employmentType,
      jobTitle: emp.jobTitle ?? "", department: emp.department ?? "",
      grossSalary: String(emp.grossSalary ?? ""), payFrequency: emp.payFrequency ?? "MONTHLY",
      bankName: "", bankAccountNumber: "", bankBranchCode: "",
      medicalAidContribution: String(emp.medicalAidContribution ?? 0),
      pensionContribution:    String(emp.pensionContribution ?? 0),
      travelAllowance:        String(emp.travelAllowance ?? 0),
      emergencyContactName:  emp.emergencyContactName ?? "",
      emergencyContactPhone: emp.emergencyContactPhone ?? "",
      notes: emp.notes ?? "",
      foreign: fromServer(emp.foreign),
    })
    setError(""); setSelected(null)
  }

  // Live estimated net pay — rough bracket preview only
  const netPreview = () => {
    const gross = Number(form.grossSalary) || 0
    if (!gross) return null
    const pension = Number(form.pensionContribution) || 0
    const medical = Number(form.medicalAidContribution) || 0
    const travel  = (Number(form.travelAllowance) || 0) * 0.8  // 80% taxable
    const taxable = (gross + travel - Math.min(pension * 12, (gross + travel) * 12 * 0.275, 350000) / 12) * 12
    const annualTax = Math.max(0, taxable > 237100 ? 42678 + (taxable - 237100) * 0.26 : taxable * 0.18)
    const paye = Math.max(0, annualTax / 12 - 17235 / 12 - 364)
    const uif  = Math.min(gross, 17712) * 0.01
    return gross - paye - uif - pension - medical
  }
  const net = netPreview()

  const inp = (k: string): React.CSSProperties => ({
    width: "100%", padding: "9px 12px", boxSizing: "border-box" as const,
    border: `1.5px solid ${fieldErrors[k] ? "var(--hf-danger)" : "var(--hf-border)"}`,
    borderRadius: 8, fontSize: 14, outline: "none",
    background: fieldErrors[k] ? "var(--hf-danger-soft)" : "var(--hf-surface)",
  })
  const FErr = ({ k }: { k: string }) => fieldErrors[k]
    ? <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 3, display: "flex", alignItems: "center", gap: 3 }}><AlertCircle size={11} />{fieldErrors[k]}</div>
    : null

  const isEdit = !!editing
  const personal = !isEdit || rights.sensitive
  // Called as a function, not rendered as {EmployeeForm()}: a component defined inside this one is a new type on every
  // keystroke, so React threw the whole form away and the page jumped. As plain markup the inputs keep their place.
  const EmployeeForm = () => (
    <div style={{ display: "flex", flexDirection: "column", gap: 20 }}>
      <Sect title="Personal Details">
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
          <div><label style={lbl}>First Name *</label><input autoFocus={!isEdit} readOnly={isEdit} value={form.firstName} onChange={e => { setForm(f => ({ ...f, firstName: e.target.value })); setFieldErrors(f => omit(f,"firstName")) }} style={inp("firstName")} /><FErr k="firstName" /></div>
          <div><label style={lbl}>Last Name *</label><input readOnly={isEdit} value={form.lastName} onChange={e => { setForm(f => ({ ...f, lastName: e.target.value })); setFieldErrors(f => omit(f,"lastName")) }} style={inp("lastName")} /><FErr k="lastName" /></div>
          {personal && <>
          <div>
            <label style={lbl}>SA ID Number</label>
            <input value={form.idNumber} onChange={e => handleIdChange(e.target.value)} placeholder="13 digits"
              style={{ ...inp("idNumber"), borderColor: idState.valid === false ? "var(--hf-danger)" : idState.valid === true ? "var(--hf-success)" : "var(--hf-border)" }} />
            {idState.msg && <div style={{ fontSize: 12, marginTop: 3, color: idState.valid ? "var(--hf-success-text-strong)" : "var(--hf-danger-text)", display: "flex", alignItems: "center", gap: 3 }}><AlertCircle size={11} />{idState.msg}</div>}
          </div>
          <div><label style={lbl}>Tax / SARS Number</label><input value={form.taxNumber} onChange={e => setForm(f => ({ ...f, taxNumber: e.target.value }))} placeholder="10-digit SARS number" style={inp("taxNumber")} /></div>
          <div>
            <label style={lbl}>Date of Birth</label>
            <input type="date" value={form.dateOfBirth} onChange={e => setForm(f => ({ ...f, dateOfBirth: e.target.value }))} style={inp("dateOfBirth")} />
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Auto-filled from SA ID</div>
          </div>
          <div>
            <label style={lbl}>Gender</label>
            <select value={form.gender} onChange={e => setForm(f => ({ ...f, gender: e.target.value }))} style={{ ...inp("gender"), background: "var(--hf-surface)" }}>
              <option value="">Select...</option>{GENDERS.map(g => <option key={g}>{g}</option>)}
            </select>
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Auto-filled from SA ID</div>
          </div>
          <div>
            <label style={lbl}>Race</label>
            <select value={form.race} onChange={e => setForm(f => ({ ...f, race: e.target.value }))} style={{ ...inp("race"), background: "var(--hf-surface)" }}>
              <option value="">Select...</option>{RACES.map(r => <option key={r}>{r}</option>)}
            </select>
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Required for Employment Equity</div>
          </div>
          <ForeignIdentityFields value={form.foreign} onChange={foreign => { setForm(f => ({ ...f, foreign })); setFieldErrors(f => omit(f, "foreign")) }}
            lbl={lbl} inp={inp("foreign")} problem={fieldErrors.foreign} />
          </>}
          <div><label style={lbl}>Email</label><input type="email" value={form.email} onChange={e => setForm(f => ({ ...f, email: e.target.value }))} placeholder="employee@co.za" style={inp("email")} /></div>
          <div><label style={lbl}>Phone</label><input value={form.phone} onChange={e => setForm(f => ({ ...f, phone: e.target.value }))} placeholder="+27 82 555 1234" style={inp("phone")} /></div>
        </div>
      </Sect>

      <Sect title="Employment">
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
          <div><label style={lbl}>Start Date *</label><input type="date" value={form.startDate} onChange={e => { setForm(f => ({ ...f, startDate: e.target.value })); setFieldErrors(f => omit(f,"startDate")) }} style={inp("startDate")} /><FErr k="startDate" /></div>
          <div><label style={lbl}>Employment Type</label><select value={form.employmentType} onChange={e => setForm(f => ({ ...f, employmentType: e.target.value }))} style={{ ...inp("employmentType"), background: "var(--hf-surface)" }}>{EMP_TYPES.map(t => <option key={t}>{t}</option>)}</select></div>
          <div><label style={lbl}>Job Title</label><input value={form.jobTitle} onChange={e => setForm(f => ({ ...f, jobTitle: e.target.value }))} placeholder="Operations Manager" style={inp("jobTitle")} /></div>
          <div><label style={lbl}>Department</label><select value={form.department} onChange={e => setForm(f => ({ ...f, department: e.target.value }))} style={{ ...inp("department"), background: "var(--hf-surface)" }}><option value="">Select...</option>{DEPARTMENTS.map(d => <option key={d}>{d}</option>)}</select></div>
        </div>
      </Sect>

      {isEdit && (
        <div style={{ padding: "10px 14px", background: "var(--hf-info-soft)", border: "1px solid var(--hf-info-border)", borderRadius: 8, fontSize: 13, color: "var(--hf-info-text)" }}>
          Salary, allowances and bank details are not edited here. Use "Request pay change" or "Request bank change" on the employee, so a second person approves them.
        </div>
      )}
      {!isEdit && <>
      <Sect title="Payroll & Deductions">
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
          <div>
            <label style={lbl}>Gross Salary (R/month) *</label>
            <input type="number" value={form.grossSalary} onChange={e => { setForm(f => ({ ...f, grossSalary: e.target.value })); setFieldErrors(f => omit(f,"grossSalary")) }} placeholder="25000" style={inp("grossSalary")} />
            <FErr k="grossSalary" />
          </div>
          <div><label style={lbl}>Pay Frequency</label><select value={form.payFrequency} onChange={e => setForm(f => ({ ...f, payFrequency: e.target.value }))} style={{ ...inp("payFrequency"), background: "var(--hf-surface)" }}>{PAY_FREQS.map(p => <option key={p}>{p}</option>)}</select></div>
          <div>
            <label style={lbl}>Travel Allowance (R/month)</label>
            <input type="number" value={form.travelAllowance} onChange={e => setForm(f => ({ ...f, travelAllowance: e.target.value }))} placeholder="0" style={inp("travelAllowance")} />
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>80% is taxable per SARS ITA s.8(1)(b)</div>
          </div>
          <div>
            <label style={lbl}>Medical Aid (R/month)</label>
            <input type="number" value={form.medicalAidContribution} onChange={e => setForm(f => ({ ...f, medicalAidContribution: e.target.value }))} placeholder="0" style={inp("medicalAidContribution")} />
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Medical Tax Credit applied to PAYE</div>
          </div>
          <div>
            <label style={lbl}>Pension / Provident (R/month)</label>
            <input type="number" value={form.pensionContribution} onChange={e => setForm(f => ({ ...f, pensionContribution: e.target.value }))} placeholder="0" style={inp("pensionContribution")} />
            <div style={{ fontSize: 11, color: "var(--hf-text-faint)", marginTop: 2 }}>Deducted from taxable income — s.11(k)</div>
          </div>
          {net !== null && (
            <div style={{ gridColumn: "1/-1", padding: "12px 14px", background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", borderRadius: 8 }}>
              <div style={{ fontSize: 11, fontWeight: 700, color: "var(--hf-success-text-strong)", marginBottom: 3 }}>ESTIMATED TAKE-HOME</div>
              <div style={{ fontSize: 20, fontWeight: 800, color: "var(--hf-accent-text)" }}>R {Math.max(0, net).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}</div>
              <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginTop: 2 }}>Approximate — exact amount calculated during payroll processing</div>
            </div>
          )}
        </div>
      </Sect>

      <Sect title="Banking">
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
          <div><label style={lbl}>Bank</label><select value={form.bankName} onChange={e => setForm(f => ({ ...f, bankName: e.target.value }))} style={{ ...inp("bankName"), background: "var(--hf-surface)" }}><option value="">Select...</option>{SA_BANKS.map(b => <option key={b}>{b}</option>)}</select></div>
          <div><label style={lbl}>Account Number</label><input value={form.bankAccountNumber} onChange={e => setForm(f => ({ ...f, bankAccountNumber: e.target.value }))} placeholder="1234567890" style={inp("bankAccountNumber")} /></div>
          <div><label style={lbl}>Branch Code</label><input value={form.bankBranchCode} onChange={e => setForm(f => ({ ...f, bankBranchCode: e.target.value }))} placeholder="250655" style={inp("bankBranchCode")} /></div>
        </div>
      </Sect>

      </>}

      {personal && (
      <Sect title="Emergency Contact">
        <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 14 }}>
          <div><label style={lbl}>Name</label><input value={form.emergencyContactName} onChange={e => setForm(f => ({ ...f, emergencyContactName: e.target.value }))} placeholder="Maria Dlamini" style={inp("emergencyContactName")} /></div>
          <div><label style={lbl}>Phone</label><input value={form.emergencyContactPhone} onChange={e => setForm(f => ({ ...f, emergencyContactPhone: e.target.value }))} placeholder="+27 83 555 6789" style={inp("emergencyContactPhone")} /></div>
        </div>
      </Sect>

      )}

      {!isEdit && <div><label style={lbl}>Notes</label><textarea value={form.notes} onChange={e => setForm(f => ({ ...f, notes: e.target.value }))} rows={2} placeholder="Probation period, special arrangements..." style={{ ...inp("notes"), resize: "vertical" as const }} /></div>}
    </div>
  )

  const startTermination = (emp: Employee) => { setTerminating(emp); setEndDate(""); setReason(""); setEndType(""); setNoticeOn(""); setError(""); setSelected(null) }
  const columns: Column<Employee>[] = [
    { key: "name", title: "Employee", cell: e => { const b = endingBadge(e.foreign); return <><button type="button" className="hf-link" onClick={() => setSelected(e)}>{e.fullName}</button><span className="sub">{e.employeeNumber}</span>{b && <Chip tone={b.state === "expired" ? "bad" : "warn"}>{b.text}</Chip>}</> } },
    { key: "job", title: "Job title", cell: e => e.jobTitle || "—" },
    { key: "department", title: "Department", cell: e => e.department || "—" },
    { key: "type", title: "Type", cell: e => readable(e.employmentType) },
    ...(showPay ? [{ key: "pay", title: "Gross salary", number: true, cell: (e: Employee) => fmtR(e.grossSalary) }] : []),
    { key: "status", title: "Status", cell: e => <Chip tone={STATUS_CFG[e.status]?.tone}>{STATUS_CFG[e.status]?.label ?? e.status}</Chip> },
    ...(rights.manage ? [{ key: "do", title: "Actions", quiet: true, cell: (e: Employee) => <>
      <button type="button" className="hf-btn secondary" aria-label={`Edit ${e.fullName}`} onClick={() => openEdit(e)}>Edit</button>
      {(e.status === "ACTIVE" || e.status === "SUSPENDED") && <Drop name="More" label={`More for ${e.fullName}`}>{shut => <>
        <button type="button" className="hf-btn secondary" aria-label={`${e.status === "ACTIVE" ? "Suspend" : "Reinstate"} ${e.fullName}`} onClick={() => { shut(); setStatusFor(e) }}>{e.status === "ACTIVE" ? "Suspend" : "Reinstate"}</button>
        {e.status === "ACTIVE" && <button type="button" className="hf-btn danger" onClick={() => { shut(); startTermination(e) }}>Terminate {e.fullName}</button>}
      </>}</Drop>}
    </> }] : []),
  ]

  return (
    <div>
      {outcome && (
        <div role="status" style={{ marginBottom: 14, padding: "10px 14px", background: "var(--hf-surface-sunken)", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, display: "flex", gap: 12, justifyContent: "space-between" }}>
          <span>{outcome}</span>
          <button type="button" aria-label="Dismiss" onClick={() => setOutcome("")} style={{ background: "none", border: "none", cursor: "pointer", color: "var(--hf-text-muted)" }}>×</button>
        </div>
      )}
      {seesUserRights && userRightsHeadline(userRights.data) && (
        <div role="alert" style={{ marginBottom: 14, padding: "10px 12px", borderRadius: 8, fontSize: 13,
          background: "var(--hf-warning-soft)", color: "var(--hf-warning-text)" }}>
          <strong>{userRightsHeadline(userRights.data)}</strong>
          <ul style={{ margin: "6px 0 0 18px", padding: 0 }}>
            {userRights.data!.roles.map(r => <li key={r.roleId}>{r.roleName} ({r.usersInRole} {r.usersInRole === 1 ? "person" : "people"}) can no longer {userRightsLossText(r.loses)}.</li>)}
          </ul>
          <div style={{ marginTop: 6, fontSize: 12 }}>Nothing was granted for them. In Roles, give each role the HR permissions it needs (for example HR read, HR team read or HR manage), or leave it as it is.</div>
        </div>
      )}
      {seesUserRights && <HrRoleTemplates permissions={user?.permissions ?? []} />}
      <TerminationApprovals />
      <StatusChanges />
      <div style={{ display: "flex", gap: 12, marginBottom: 22, flexWrap: "wrap" }}>
        {COUNTED.map((k, i) => <StatTile key={k} label={STATUS_CFG[k].label} value={counts[i].data} loading={counts[i].isLoading} to={`/hr/employees?status=${k}`} />)}
      </div>

      <DataGrid id="hr-employees" caption="Employees" grid={grid} query={employees} columns={columns} rowKey={e => e.id} search="Search by name or number"
        filters={<>
          <SelectField label="Status" none="Every status" options={Object.entries(STATUS_CFG).map(([value, c]) => ({ value, label: c.label }))} value={status} onChange={v => grid.setFilter("status", v)} />
          {rights.sensitive && <SelectField label="Passport or work permit" options={EXPIRING_FILTERS.map(o => ({ value: o.value, label: o.label }))} value={ending} onChange={v => grid.setFilter("ending", v)} />}
        </>}
        actions={<>
          {showPay && <button type="button" className="hf-btn secondary" onClick={() => setShowApprovals(true)}>Pay & bank changes{waiting.length ? ` (${waiting.length} waiting)` : ""}</button>}
          {rights.manage && <button type="button" className="hf-btn primary" onClick={() => nav("/hr/employees/new")}><Plus size={15} aria-hidden="true" />Add employee</button>}
        </>}
        empty={<EmptyState icon={<Users size={20} />} title="No employees yet" text={rights.manage ? "Add the people who work for you. Leave, payroll and contracts start from here." : "The people of your company appear here once HR has added them."} action={rights.manage && <button type="button" className="hf-btn primary" onClick={() => nav("/hr/employees/new")}>Add the first employee</button>} />} />

      {selected && !editing && !terminating && (
        <Dialog wide title={selected.fullName} onClose={() => setSelected(null)} actions={<>
          <button type="button" className="hf-btn secondary" onClick={() => setProfileOf(selected)}>Career &amp; family</button>
          {rights.askPay && selected.status !== "TERMINATED" && <button type="button" className="hf-btn secondary" onClick={() => { setChangeFor({ kind: "pay", emp: selected }); setSelected(null) }}>Request pay change</button>}
          {rights.askPay && selected.status !== "TERMINATED" && <button type="button" className="hf-btn secondary" onClick={() => { setChangeFor({ kind: "bank", emp: selected }); setSelected(null) }}>Request bank change</button>}
          {rights.manage && <button type="button" className="hf-btn secondary" onClick={() => { setReportingFor(selected); setSelected(null) }}>Manager & login</button>}
          {rights.manage && selected.status === "ACTIVE" && <button type="button" className="hf-btn secondary" onClick={() => { setInviting(selected); setSelected(null) }}>Employee portal</button>}
          {(rights.audit || rights.compensation) && <button type="button" className="hf-btn secondary" onClick={() => { setHistoryFor(selected); setSelected(null) }}>History</button>}
          <button type="button" className="hf-btn secondary" onClick={() => { setMedicalFor(selected); setSelected(null) }}>Medical scheme</button>
          {(rights.manage || rights.compensation) && <button type="button" className="hf-btn secondary" onClick={() => { setBenefitsFor(selected); setSelected(null) }}>Employer benefits</button>}
          {(rights.manage || rights.compensation) && (selected.status === "ACTIVE" || selected.status === "TERMINATED") && <button type="button" className="hf-btn secondary" onClick={() => { setPayItemsFor(selected); setSelected(null) }}>Bonus & back pay</button>}
          {(rights.manage || rights.compensation) && selected.status === "ACTIVE" && <button type="button" className="hf-btn secondary" onClick={() => { setEtiFor(selected); setSelected(null) }}>Tax incentive</button>}
          {rights.manage && selected.status === "ACTIVE" && <button type="button" className="hf-btn secondary" onClick={() => startTermination(selected)}>Terminate</button>}
          {rights.manage && <button type="button" className="hf-btn primary" onClick={() => openEdit(selected)}>Edit</button>}
        </>}>
          <p style={{ color: "var(--hf-text-muted)" }}>{[selected.employeeNumber, selected.jobTitle || "No title", selected.department].filter(Boolean).join(" · ")}</p>
            <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(200px, 1fr))", gap: 10 }}>
              {[
                { l: "Employment Type", v: selected.employmentType },
                { l: "Start Date",      v: fmtDate(selected.startDate) },
                { l: "Email",           v: selected.email || "—" },
                { l: "Phone",           v: selected.phone || "—" },
                { l: "Reports to",      v: selected.managerName || "—" },
                { l: "Staff login",     v: selected.userId ? "Linked" : "Not linked" },
                ...(selected.status === "TERMINATED" ? [{ l: "Last day", v: fmtDate(selected.endDate) }, { l: "Reason", v: selected.terminationReason || (selected.canSeeSensitive ? "—" : "Restricted") }] : []),
                ...(selected.canSeeSensitive ? [
                  { l: "SA ID",           v: selected.idNumber || "—" },
                  { l: "Tax Number",      v: selected.taxNumber || "—" },
                  { l: "Date of birth",   v: fmtDate(selected.dateOfBirth) },
                  ...(selected.foreign?.passportNumber ? [{ l: "Passport", v: `${selected.foreign.passportNumber} (${selected.foreign.passportCountry ?? "?"})`, note: selected.foreign.passportExpiry ? `${expiryText(selected.foreign.passportExpiry)} · ${fmtDate(selected.foreign.passportExpiry)}` : undefined, state: expiryState(selected.foreign.passportExpiry) }] : []),
                  ...(selected.foreign?.workPermitType ? [{ l: "Work permit", v: `${permitLabel(selected.foreign.workPermitType)} · ${selected.foreign.workPermitNumber ?? ""}`, note: selected.foreign.workPermitExpiry ? `${expiryText(selected.foreign.workPermitExpiry)} · ${fmtDate(selected.foreign.workPermitExpiry)}` : "No end date", state: expiryState(selected.foreign.workPermitExpiry) }] : []),
                  { l: "Emergency",       v: selected.emergencyContactName ? `${selected.emergencyContactName} · ${selected.emergencyContactPhone}` : "—" },
                ] : [{ l: "Personal data", v: "Restricted" }]),
                ...(selected.canSeeCompensation ? [
                  { l: "Gross Salary",    v: fmtR(selected.grossSalary) },
                  { l: "Pay Frequency",   v: selected.payFrequency ?? "—" },
                  { l: "Travel Allow.",   v: fmtR(selected.travelAllowance) },
                  { l: "Medical Aid",     v: fmtR(selected.medicalAidContribution) },
                  { l: "Pension",         v: fmtR(selected.pensionContribution) },
                  { l: "Bank",            v: selected.bankName ? `${selected.bankName} ${selected.bankAccountMasked ?? ""}` : "—" },
                ] : [{ l: "Pay", v: "Restricted" }]),
              ].map(item => (
                <div key={item.l} style={{ padding: "9px 12px", background: "var(--hf-surface-muted)", borderRadius: 7 }}>
                  <div style={{ fontSize: 12, color: "var(--hf-text-muted)", marginBottom: 2 }}>{item.l}</div>
                  <div style={{ fontSize: 13, fontWeight: 600, color: "var(--hf-text)" }}>{item.v}</div>
                  {"note" in item && item.note && (
                    <div style={{ fontSize: 11, marginTop: 2, color: "state" in item && item.state === "expired" ? "var(--hf-danger-text)" : "state" in item && item.state === "soon" ? "var(--hf-warning-text)" : "var(--hf-text-muted)" }}>{item.note as string}</div>
                  )}
                </div>
              ))}
            </div>
        </Dialog>
      )}

      {/* Edit modal */}
      {editing && (
        <Dialog wide title={`Edit ${editing.fullName}`} onClose={() => setEditing(null)} busy={updateEmployee.isPending} actions={<>
          <button type="button" className="hf-btn secondary" disabled={updateEmployee.isPending} onClick={() => setEditing(null)}>Cancel</button>
          <button type="button" className="hf-btn primary" disabled={updateEmployee.isPending} onClick={() => { setError(""); updateEmployee.mutate({ id: editing.id, body: toEditBody(form, rights.sensitive) }) }}>{updateEmployee.isPending ? "Saving…" : "Save changes"}</button>
        </>}>
          {EmployeeForm()}
          {error && <div role="alert" className="hf-say bad">{error}</div>}
        </Dialog>
      )}

      {inviting && <PortalInviteDialog employee={inviting} onClose={() => setInviting(null)} />}
      {medicalFor && <MedicalSchemeModal employee={medicalFor} onClose={() => setMedicalFor(null)} />}
      {benefitsFor && <EmployeeBenefitsModal employee={benefitsFor} permissions={user?.permissions ?? []} onClose={() => setBenefitsFor(null)} />}
      {etiFor && <EtiModal employee={etiFor} canEdit={rights.manage || rights.compensation} onClose={() => setEtiFor(null)} />}
      {payItemsFor && <PayAdjustmentsModal employee={payItemsFor} permissions={user?.permissions ?? []} onClose={() => setPayItemsFor(null)} />}
      {changeFor && <RequestChangeModal kind={changeFor.kind} employee={{ ...changeFor.emp, grossSalary: changeFor.emp.grossSalary }} onClose={() => setChangeFor(null)} />}
      {showApprovals && <ApprovalsModal canDecide={rights.decidePay} onClose={() => setShowApprovals(false)} />}
      {historyFor && <HistoryModal employee={historyFor} showChanges={rights.compensation} showAudit={rights.audit} onClose={() => setHistoryFor(null)} />}
      {reportingFor && <ReportingModal employee={reportingFor} managerId={reportingFor.managerId} userId={reportingFor.userId}
        managerName={reportingFor.managerName} onClose={() => setReportingFor(null)} />}

      {profileOf && <EmployeeProfileModal employeeId={profileOf.id} name={profileOf.fullName} startDate={profileOf.startDate} canSeeFamily={rights.sensitive} canEdit={rights.manage} onClose={() => setProfileOf(null)} />}

      {statusFor && <StatusChangeDialog employeeId={statusFor.id} employeeName={statusFor.fullName} currentStatus={statusFor.status} onClose={() => setStatusFor(null)} />}
      {terminating && (
        <Dialog role="alertdialog" title={`Terminate ${terminating.fullName}?`} onClose={() => { setTerminating(null); setError("") }} busy={terminateEmployee.isPending} actions={<>
          <button type="button" className="hf-btn secondary" disabled={terminateEmployee.isPending} onClick={() => { setTerminating(null); setError("") }}>Cancel</button>
          <button type="button" className="hf-btn danger" disabled={!endDate || !reason.trim() || terminateEmployee.isPending}
            onClick={() => { const p = terminationProblem(endDate, reason, terminating.startDate, today(), endType, noticeOn); if (p) { setError(p); return } setError(""); terminateEmployee.mutate({ id: terminating.id, date: endDate, why: reason }) }}>
            {terminateEmployee.isPending ? "One moment…" : `Terminate ${terminating.firstName}`}
          </button>
        </>}>
          <p>This sets {terminating.fullName} ({terminating.employeeNumber}) to Terminated. Leave balances are kept for final pay, leave booked after the last day is cancelled, and self-service portal access is closed.</p>
          <TextField label="Last working day" type="date" max={today()} value={endDate} onChange={setEndDate} required hint="Record the termination on or after the last day, so final pay is not missed." />
          <TextField label="Reason" value={reason} maxLength={200} onChange={setReason} required placeholder="Resigned, dismissed, contract ended..." />
          <SelectField label="How did employment end?" none="Not recorded" options={END_TYPES.map(t => ({ value: t.value, label: t.label }))} value={endType} onChange={setEndType}
            hint="Needed to work out notice pay. Leave after the last day is cancelled and portal access is closed whichever you choose." />
          {endType && <TextField label="Date notice was given" type="date" max={endDate || today()} value={noticeOn} onChange={setNoticeOn} />}
          {error && <div role="alert" className="hf-say bad">{error}</div>}
        </Dialog>
      )}
    </div>
  )
}

function Sect({ title, children }: { title: string; children: React.ReactNode }) {
  return <div><div style={{ fontSize: 10, fontWeight: 700, color: "var(--hf-text-faint)", letterSpacing: "0.07em", textTransform: "uppercase" as const, marginBottom: 12, paddingBottom: 8, borderBottom: "1px solid var(--hf-border-subtle)" }}>{title}</div>{children}</div>
}
const omit = (obj: Record<string, string>, key: string) => { const n = { ...obj }; delete n[key]; return n }
const lbl: React.CSSProperties = { display: "block", fontSize: 13, fontWeight: 600, color: "var(--hf-text-secondary)", marginBottom: 5 }
