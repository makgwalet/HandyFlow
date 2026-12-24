// The practice's switch for AI help with lab results. Off by default; only a practice administrator can change it, and every change is audited.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { BORDER, GRAY } from "./patientFile.shared"
import { LAB_AI_KEY, LAB_AI_NOT_SENT, LAB_AI_SENT, LAB_AI_URL, type LabAiSettings } from "./labAi"

export default function AiSettingsTab() {
  const qc = useQueryClient()
  const [ack, setAck] = useState(false)
  const [error, setError] = useState("")
  const q = useQuery<LabAiSettings>({ queryKey: LAB_AI_KEY, retry: false, queryFn: async () => { const r: any = await apiClient.get(LAB_AI_URL); return r.data?.data ?? r.data } })
  const save = useMutation({
    mutationFn: async (on: boolean) => apiClient.put(LAB_AI_URL, { labAiEnabled: on }),
    onSuccess: () => { setAck(false); setError(""); qc.invalidateQueries({ queryKey: LAB_AI_KEY }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "Could not save the setting."),
  })
  const on = q.data?.labAiEnabled === true
  return (
    <div style={{ maxWidth: 640 }}>
      <div style={{ fontWeight: 700 }}>AI help with lab results</div>
      <div style={{ fontSize: 13, color: GRAY, margin: "6px 0 14px", lineHeight: 1.55 }}>
        When this is on, a clinician can ask for a plain-language summary of a lab result. To make the summary, {LAB_AI_SENT} are sent to an outside AI provider.
        Never sent: {LAB_AI_NOT_SENT}. The summary is a help for the clinician to check, not a clinical decision.
        Make sure your patients' consent and your agreement with the provider are in place before you switch this on. Each change here is recorded.
      </div>
      {q.isLoading && <div style={{ fontSize: 13, color: GRAY }}>Loading…</div>}
      {q.isError && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>The setting could not be loaded.</div>}
      {q.data && (
        <div style={{ border: `1px solid ${BORDER}`, borderRadius: 10, padding: 14 }}>
          <div style={{ fontSize: 14, fontWeight: 700, marginBottom: 10 }}>{on ? "Switched on" : "Switched off"}</div>
          {on ? (
            <button disabled={save.isPending} onClick={() => save.mutate(false)} style={{ padding: "8px 14px", borderRadius: 8, border: `1px solid ${BORDER}`, background: "var(--hf-surface)", cursor: "pointer", fontWeight: 600 }}>
              {save.isPending ? "Saving…" : "Switch off"}
            </button>
          ) : (
            <div>
              <label style={{ display: "flex", gap: 8, alignItems: "flex-start", fontSize: 13, marginBottom: 10 }}>
                <input type="checkbox" checked={ack} onChange={e => setAck(e.target.checked)} />
                <span>I understand that lab results will be sent to an outside AI provider, and our patient consent and provider agreement are in place.</span>
              </label>
              <button disabled={!ack || save.isPending} onClick={() => save.mutate(true)} style={{ padding: "8px 14px", borderRadius: 8, border: "none", background: "var(--hf-accent-solid-strong)", color: "var(--hf-text-on-solid)", cursor: ack ? "pointer" : "not-allowed", opacity: ack ? 1 : 0.5, fontWeight: 600 }}>
                {save.isPending ? "Saving…" : "Switch on"}
              </button>
            </div>
          )}
          {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text)", marginTop: 8 }}>{error}</div>}
        </div>
      )}
    </div>
  )
}
