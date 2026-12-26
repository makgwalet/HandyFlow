// src/pages/hr/HrDashboard.tsx — the first screen of HR: what waits for a decision, four figures, and who works where. Each figure opens the records behind it.
import { Link } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { CalendarClock, CalendarOff, Users, Wallet } from "lucide-react"
import { apiClient } from "../../api/client"
import { ChartCard } from "../../components/ui/ChartCard"
import Chip, { type ChipTone } from "../../components/ui/Chip"
import { EmptyState } from "../../components/ui/EmptyState"
import { FactTable } from "../../components/ui/FactTable"
import { Skeleton } from "../../components/ui/Skeleton"
import StatTile from "../../components/ui/StatTile"
import { payrollCard, type DashRun } from "./hrDashboard.logic"
import "./hrDashboard.css"

interface Person { id: string; status: string; department: string | null; employmentType: string | null }
interface Leave { id: string; status: string; employeeName: string; leaveType: string; startDate: string; endDate: string; daysRequested: number }

/** Undefined while it loads or when it may not be seen: that is not the same as nothing. */
const useList = <T,>(key: string[], path: string) => useQuery<T[]>({
  queryKey: key, retry: false,
  queryFn: async () => { const r = await apiClient.get(path), p = r.data?.data ?? r.data; return (Array.isArray(p) ? p : p?.content ?? []) as T[] },
})
const rand = (n: number | string | null | undefined) => n == null ? "—" : `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const day = (iso: string) => new Date(iso).toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
const words = (code: string) => code.length < 4 ? code : code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, " ")
const LEAVE: Record<string, ChipTone> = { PENDING: "warn", APPROVED: "ok", REJECTED: "bad" }

/** How many of each, most first. */
function tally(people: Person[], of: (p: Person) => string | null) {
  const n = new Map<string, number>()
  for (const p of people) { const k = of(p) || "Not recorded"; n.set(k, (n.get(k) ?? 0) + 1) }
  return [...n].sort((a, b) => b[1] - a[1]).map(([k, v]) => ({ label: words(k), values: [v] }))
}

export default function HrDashboard({ onNavigate }: { onNavigate: (section: string) => void }) {
  const people = useList<Person>(["hr-employees", "dashboard"], "/api/v1/hr/employees?size=200&status=ACTIVE")
  const leave = useList<Leave>(["hr-leave-requests"], "/api/v1/hr/leave-requests?size=200")
  const runs = useList<DashRun>(["hr-pay-runs"], "/api/v1/hr/pay-runs?size=24")
  const now = new Date(), active = people.data ?? []
  const waiting = leave.data?.filter(l => l.status === "PENDING")
  const away = leave.data?.filter(l => l.status === "APPROVED" && new Date(l.startDate) <= now && new Date(l.endDate) >= now)
  const card = payrollCard(runs.data ?? []), run = card.run

  return (
    <div className="hf-hr-home">
      {!!waiting?.length && (
        <div className="hf-say warn" role="status">
          <span><strong>{waiting.length} leave {waiting.length === 1 ? "request waits" : "requests wait"} for a decision.</strong> {waiting.slice(0, 3).map(l => `${l.employeeName}, ${words(l.leaveType).toLowerCase()}`).join("; ")}</span>
          <button type="button" className="hf-btn secondary" onClick={() => onNavigate("leave")}>Look at them</button>
        </div>
      )}
      <div className="tiles">
        <StatTile label="Active employees" value={people.data?.length} icon={<Users size={19} />} to="/hr/employees?status=ACTIVE" loading={people.isLoading} />
        <StatTile label="Leave to decide" value={waiting?.length} tone={waiting?.length ? "warn" : "neutral"} icon={<CalendarClock size={19} />} to="/hr/leave" loading={leave.isLoading} />
        <StatTile label="On leave today" value={away?.length} icon={<CalendarOff size={19} />} to="/hr/leave" loading={leave.isLoading} />
        <StatTile label={card.label} value={run ? rand(run.totalNet) : undefined} hint={run ? undefined : "No pay run yet"} icon={<Wallet size={19} />} to="/hr/payroll" loading={runs.isLoading} />
      </div>

      <div className="two">
        <ChartCard question="Where do our people work?" unit="Active employees" period="Today" kind="bars" series={["Employees"]} rows={tally(active, p => p.department)} to="/hr/employees" loading={people.isLoading} empty="Nobody is registered yet." />
        <ChartCard question="How are they employed?" unit="Active employees" period="Today" kind="parts" series={["Employees"]} rows={tally(active, p => p.employmentType)} loading={people.isLoading} empty="Nobody is registered yet." />
      </div>

      <div className="two">
        <section>
          <div className="head"><h3>Latest leave requests</h3><Link to="/hr/leave">All leave</Link></div>
          {leave.isLoading ? <Skeleton shape="rows" count={3} /> : !leave.data?.length ? <EmptyState title="No leave requests" text="A request appears here as soon as somebody asks." />
            : <FactTable caption="Latest leave requests" showCaption={false} columns={[{ title: "Who" }, { title: "When" }, { title: "Status" }]}
              rows={leave.data.slice(0, 5).map(l => ({ key: l.id, cells: [<>{l.employeeName}<span className="sub">{words(l.leaveType)}</span></>, <>{day(l.startDate)} to {day(l.endDate)}<span className="sub">{l.daysRequested} {l.daysRequested === 1 ? "day" : "days"}</span></>, <Chip tone={LEAVE[l.status]}>{words(l.status)}</Chip>] }))} />}
        </section>
        <section>
          <div className="head"><h3>{run ? `${card.label}, ${run.payRunNumber}` : "Payroll"}</h3><Link to="/hr/payroll">All pay runs</Link></div>
          {runs.isLoading ? <Skeleton shape="rows" count={3} /> : !run ? <EmptyState title="No pay runs yet" text="Your first pay run shows here with its totals." action={<Link to="/hr/payroll" className="hf-btn secondary">Go to payroll</Link>} />
            : <FactTable caption={`Totals of ${run.payRunNumber}`} showCaption={false} columns={[{ title: "Total" }, { title: "Amount", number: true }]}
              rows={[["Gross pay", rand(run.totalGross)], ["PAYE", rand(run.totalPaye)], ["UIF", rand(run.totalUif)], ["Employees", String(run.employeeCount ?? "—")], ["Net pay", rand(run.totalNet)]].map(([k, v]) => ({ key: k, cells: [k, v], strong: k === "Net pay" }))} />}
          {card.note && <p>{card.note}</p>}
        </section>
      </div>

      <nav aria-label="Often used" className="often">
        <Link to="/hr/employees/new" className="hf-btn secondary">Add employee</Link>
        <Link to="/hr/leave" className="hf-btn secondary">Decide on leave</Link>
        <Link to="/hr/payroll" className="hf-btn secondary">Run payroll</Link>
        <Link to="/hr/compliance" className="hf-btn secondary">Download EMP201</Link>
      </nav>
    </div>
  )
}
