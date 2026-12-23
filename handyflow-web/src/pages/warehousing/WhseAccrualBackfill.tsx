// src/pages/warehousing/WhseAccrualBackfill.tsx
//
// "Make up missed days": runs storage accrual for finished days the nightly job missed. It covers the whole warehouse, not one client.
// Safe to repeat: days already accrued are skipped. It changes no invoice and deletes nothing; days made up now go onto each client's next invoice.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { CalendarCheck } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermissions } from "../../hooks/usePermission"
import { btnGhost, btnPrimary, ErrorLine, inputStyle, Modal } from "./whseUi"
import { WHSE_BILLING_PREPARE } from "./whsePermissions"

interface Result { days: { date: string; rowsWritten: number; failed: boolean }[]; totalRowsWritten: number; failedDays: number }

const dayStr = (back: number) => { const d = new Date(); d.setDate(d.getDate() - back); return d.toISOString().slice(0, 10) }

export default function WhseAccrualBackfill() {
  const allowed = usePermissions(WHSE_BILLING_PREPARE)
  const [open, setOpen] = useState(false)
  const [from, setFrom] = useState(dayStr(7))
  const [to, setTo] = useState(dayStr(1))
  const run = useMutation({
    mutationFn: async () => (await apiClient.post("/api/v1/warehousing/billing/accrual/backfill", { from, to })).data?.data as Result,
  })
  if (!allowed) return null
  const close = () => { setOpen(false); run.reset() }
  return (
    <>
      <button onClick={() => setOpen(true)} style={btnGhost}><CalendarCheck size={14} /> Make up missed days</button>
      {open && (
        <Modal title="Make up missed storage days" onClose={close}>
          <p style={{ fontSize: 12.5, color: "var(--hf-text-muted)", margin: "0 0 12px" }}>
            Runs storage accrual for finished days the nightly job missed, for every client. Days already accrued are skipped, so running it twice is safe.
            Nothing is deleted or invoiced; the days go onto each client's next invoice. Yesterday is the latest day allowed, and at most 62 days at a time.
          </p>
          <div style={{ display: "flex", gap: 10 }}>
            <label style={{ fontSize: 12, flex: 1 }}>From<input aria-label="From" type="date" style={{ ...inputStyle, width: "100%", boxSizing: "border-box" }} value={from} onChange={e => setFrom(e.target.value)} /></label>
            <label style={{ fontSize: 12, flex: 1 }}>To<input aria-label="To" type="date" style={{ ...inputStyle, width: "100%", boxSizing: "border-box" }} value={to} onChange={e => setTo(e.target.value)} /></label>
          </div>
          <ErrorLine error={run.error} fallback="Could not make up these days" />
          {run.data && (
            <div role="status" style={{ marginTop: 12, fontSize: 12.5, color: "var(--hf-text)" }}>
              <p style={{ margin: 0, fontWeight: 700 }}>{run.data.totalRowsWritten} accrual row{run.data.totalRowsWritten === 1 ? "" : "s"} written over {run.data.days.length} day{run.data.days.length === 1 ? "" : "s"}.</p>
              {run.data.failedDays > 0 && (
                <p role="alert" style={{ margin: "4px 0 0", color: "var(--hf-danger-text)" }}>
                  {run.data.failedDays} day{run.data.failedDays === 1 ? "" : "s"} failed: {run.data.days.filter(d => d.failed).map(d => d.date).join(", ")}. Run it again, and ask support if it keeps failing.
                </p>
              )}
            </div>
          )}
          <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 16 }}>
            <button onClick={close} style={btnGhost}>Close</button>
            <button onClick={() => run.mutate()} disabled={!from || !to || run.isPending} style={btnPrimary}>{run.isPending ? "Working…" : "Make up days"}</button>
          </div>
        </Modal>
      )}
    </>
  )
}
