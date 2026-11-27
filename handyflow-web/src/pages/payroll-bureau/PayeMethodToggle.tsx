// How PAYE on regular pay is worked out for a client: each period on its own (the default), or on the year to date.
import { useState } from "react"
import { payrollBureauApi } from "../../api/payrollBureau.api"
import { MUTED } from "./uiStyles"

type Method = "PERIODIC" | "AVERAGING"

export function PayeMethodToggle({ clientId, initial }: { clientId: string; initial?: Method }) {
  const [method, setMethod] = useState<Method>(initial ?? "PERIODIC")
  const [error, setError] = useState("")
  const [note, setNote] = useState("")
  const change = async (next: Method) => {
    setError(""); setNote("")
    try {
      await payrollBureauApi.setPayeMethod(clientId, next)
      setMethod(next)
      setNote("Saved. It applies to pay runs processed from now on; payslips already made are not changed.")
    } catch (e) {
      setError((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? "Could not change the PAYE method")
    }
  }
  return (
    <div style={{ fontSize: 12.5, color: MUTED, marginBottom: 12 }}>
      <label style={{ display: "flex", gap: 6, alignItems: "center" }}>
        <input type="checkbox" aria-label="Work out PAYE on the year to date" checked={method === "AVERAGING"} onChange={e => change(e.target.checked ? "AVERAGING" : "PERIODIC")} />
        Work out PAYE on the year to date (averaging), so bonuses, part years and changing pay are taxed as the year goes
      </label>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginTop: 4 }}>{error}</div>}
      {note && <div role="status" style={{ marginTop: 4 }}>{note}</div>}
    </div>
  )
}
