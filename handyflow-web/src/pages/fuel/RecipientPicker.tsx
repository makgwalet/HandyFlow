import { useQuery } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { useModule } from "../../hooks/useModule"
import { fetchAllPages, unwrapList } from "../fleet/apiShape"
import { KIND_LABEL, availableKinds, customerChoice, machineChoice, vehicleChoice, type RecipientChoice, type RecipientKind } from "./recipientOps"

/** The people, vehicles or machines the operator can pick for the chosen kind. Loads only the list in use. */
export function useRecipientChoices(kind: RecipientKind): { choices: RecipientChoice[]; loading: boolean; failed: boolean } {
  const q = useQuery<RecipientChoice[]>({
    queryKey: ["fuel-recipient-choices", kind],
    enabled: kind !== "OTHER",
    retry: false,
    staleTime: 60_000,
    queryFn: async () => {
      if (kind === "VEHICLE") return (await fetchAllPages<any>(u => apiClient.get(u), "/api/v1/fleet/vehicles")).items.map(vehicleChoice)
      if (kind === "MACHINE") return (await fetchAllPages<any>(u => apiClient.get(u), "/api/v1/earthmoving/assets")).items.map(machineChoice)
      return unwrapList<any>(await apiClient.get("/api/v1/fuel/customer-accounts")).map(customerChoice).filter((c): c is RecipientChoice => c !== null)
    },
  })
  return { choices: q.data ?? [], loading: q.isLoading && kind !== "OTHER", failed: q.isError }
}

interface Props {
  kind: RecipientKind
  id: string
  text: string
  choices: RecipientChoice[]
  loading: boolean
  failed: boolean
  onKind: (k: RecipientKind) => void
  onId: (id: string) => void
  onText: (t: string) => void
  inputStyle: React.CSSProperties
  labelStyle: React.CSSProperties
}

/** Who the fuel is for: a fleet vehicle, a machine or a customer from the list, or free text. Fleet and Machine appear only when the company has those modules. */
export function RecipientPicker(p: Props) {
  const fleet = useModule("fleet").on
  const earth = useModule("earthmoving").on
  const kinds = availableKinds(fleet, earth)
  return (
    <>
      <div>
        <label style={p.labelStyle} htmlFor="dsp-kind">Issued to *</label>
        <select id="dsp-kind" value={p.kind} onChange={e => p.onKind(e.target.value as RecipientKind)} style={p.inputStyle}>
          {kinds.map(k => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}
        </select>
      </div>
      <div>
        {p.kind === "OTHER" ? (
          <>
            <label style={p.labelStyle} htmlFor="dsp-recipient">Name *</label>
            <input id="dsp-recipient" value={p.text} onChange={e => p.onText(e.target.value)} placeholder="Contractor bakkie / GP 34 56 JHB" style={p.inputStyle} />
          </>
        ) : (
          <>
            <label style={p.labelStyle} htmlFor="dsp-pick">{KIND_LABEL[p.kind]} *</label>
            <select id="dsp-pick" value={p.id} onChange={e => p.onId(e.target.value)} disabled={p.loading} style={p.inputStyle}>
              <option value="">{p.loading ? "Loading…" : "Choose…"}</option>
              {p.choices.map(c => <option key={c.id} value={c.id}>{c.label}</option>)}
            </select>
            {p.failed && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 4 }}>Could not load the list. Choose "Someone else" to type a name.</div>}
          </>
        )}
      </div>
    </>
  )
}
