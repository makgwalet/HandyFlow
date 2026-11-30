// src/pages/catalogue/LabelsModal.tsx — barcode and shelf labels for the selected items, as a PDF for A4 sticker sheets.
import { useState } from "react"
import { useMutation } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { ErrorBanner, Field, Modal } from "./CatalogueKit"
import { cancelBtn, inp, inpErr, primaryBtn, sel } from "./catalogue.styles"
import { EMPTY_LABEL_FORM, LABEL_SHEETS, errorMessage, labelBody, labelProblem, savePdf, type LabelForm } from "./catalogue.logic"

const muted: React.CSSProperties = { fontSize: 13, color: "var(--hf-text-muted)" }

export default function LabelsModal({ ids, onClose }: { ids: string[]; onClose: () => void }) {
  const [f, setF] = useState<LabelForm>(EMPTY_LABEL_FORM)
  const [shown, setShown] = useState(false)
  const [error, setError] = useState("")
  const set = (patch: Partial<LabelForm>) => setF({ ...f, ...patch })
  const problem = shown ? labelProblem(f, ids.length) : null
  const make = useMutation({
    mutationFn: async () => (await apiClient.post("/api/v1/catalogue/labels.pdf", labelBody(ids, f), { responseType: "blob" })).data as Blob,
    onSuccess: blob => { savePdf("labels.pdf", blob); onClose() },
    onError: e => setError(errorMessage(e, "The labels could not be made.")),
  })
  const go = () => { setShown(true); setError(""); if (labelProblem(f, ids.length)) return; make.mutate() }
  const total = Number(f.copies) * ids.length

  return (
    <Modal title={`Print labels for ${ids.length} item${ids.length === 1 ? "" : "s"}`} onClose={onClose}>
      {error && <ErrorBanner message={error} />}
      <p style={{ ...muted, margin: "0 0 12px" }}>Each label shows the name, SKU, price and a barcode (the SKU is used when an item has no barcode). Cost is never printed.</p>
      <Field label="Label sheet" id="lbl-sheet">
        <select id="lbl-sheet" style={sel} value={f.sheet} onChange={e => set({ sheet: e.target.value })}>
          {LABEL_SHEETS.map(s => <option key={s.id} value={s.id}>{s.label}</option>)}
        </select>
      </Field>
      <Field label="Copies of each" id="lbl-copies"><input id="lbl-copies" style={problem ? inpErr : inp} inputMode="numeric" value={f.copies} onChange={e => set({ copies: e.target.value })} /></Field>
      <Field label="First free label on the sheet" id="lbl-start"><input id="lbl-start" style={problem ? inpErr : inp} inputMode="numeric" value={f.startAt} onChange={e => set({ startAt: e.target.value })} /></Field>
      <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, margin: "8px 0" }}>
        <input type="checkbox" checked={f.showPrice} onChange={e => set({ showPrice: e.target.checked })} /> Print the price
      </label>
      {f.showPrice && (
        <label style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, margin: "8px 0" }}>
          <input type="checkbox" checked={f.vatInclusive} onChange={e => set({ vatInclusive: e.target.checked })} /> Price includes VAT (VAT-registered companies)
        </label>
      )}
      {problem && <p role="alert" style={{ color: "var(--hf-danger)", fontSize: 13, margin: "8px 0" }}>{problem}</p>}
      {!problem && Number.isFinite(total) && total > 0 && <p style={muted}>{total} label{total === 1 ? "" : "s"}.</p>}
      <div style={{ display: "flex", justifyContent: "flex-end", gap: 8, marginTop: 14 }}>
        <button type="button" style={cancelBtn} onClick={onClose}>Cancel</button>
        <button type="button" style={primaryBtn} onClick={go} disabled={make.isPending}>{make.isPending ? "Making…" : "Download labels"}</button>
      </div>
    </Modal>
  )
}
