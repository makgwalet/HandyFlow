// Dashboard card: the guided setup. Hidden once every required step is done.

import { useEffect, useState } from "react"
import { apiClient } from "../../api/client"
import { Meter as Bar, Panel } from "./auditUi"
import { type SetupView, nextStep, progressLine, setupComplete } from "./setup.logic"

const MUTED = "var(--hf-text-muted)"

export function SetupChecklist({ onGo }: { onGo?: (section: string) => void }) {
  const [v, setV] = useState<SetupView | null>(null)
  const [open, setOpen] = useState(false)
  useEffect(() => {
    // An extra: if it cannot be loaded the dashboard is unaffected.
    Promise.resolve().then(() => apiClient.get("/api/v1/internal-audit/setup")).then(r => setV(((r?.data?.data ?? r?.data) as SetupView) ?? null)).catch(() => setV(null))
  }, [])
  if (!v || !Array.isArray(v.steps) || setupComplete(v.progress)) return null
  const next = nextStep(v)
  return (
    <Panel title="Getting set up">
      <div style={{ display: "grid", gap: 8, fontSize: 13 }}>
        <Bar pct={v.progress.percent} label={progressLine(v.progress)} />
        {next && (
          <div>
            <strong>Next: {next.title}.</strong> <span style={{ color: MUTED }}>{next.why}</span>{" "}
            {onGo && <button onClick={() => onGo(next.section)} style={{ border: "none", background: "none", color: "var(--hf-primary-text)", fontWeight: 700, cursor: "pointer", padding: 0 }}>Go there</button>}
          </div>
        )}
        <button onClick={() => setOpen(!open)} aria-expanded={open} style={{ justifySelf: "start", border: "none", background: "none", color: MUTED, cursor: "pointer", padding: 0, fontSize: 12, textDecoration: "underline" }}>{open ? "Hide all steps" : "Show all steps"}</button>
        {open && (
          <ul style={{ margin: 0, paddingLeft: 18, display: "grid", gap: 4 }}>
            {v.steps.map(s => <li key={s.key} style={{ color: s.done ? MUTED : undefined }}>{s.done ? "Done: " : s.required ? "To do: " : "Optional: "}{s.title} <span style={{ color: MUTED }}>({s.detail})</span></li>)}
          </ul>
        )}
      </div>
    </Panel>
  )
}
