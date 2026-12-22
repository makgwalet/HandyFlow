// The points about one person on a pay run's payslip list. Opens to show them; nothing is shown when there are none.
import { slipPointsHeading } from "./slipPoints.logic"

export default function SlipPoints({ points }: { points: string[] | undefined }) {
  if (!points || points.length === 0) return null
  return (
    <details style={{ marginTop: 4, fontSize: 11, color: "var(--hf-warning-text)" }}>
      <summary style={{ cursor: "pointer" }}>{slipPointsHeading(points.length)}</summary>
      <ul aria-label="Points for this payslip" style={{ margin: "3px 0 0", paddingLeft: 16 }}>{points.map((p, i) => <li key={i}>{p}</li>)}</ul>
    </details>)
}
