// Ring up something that is not in the catalogue (POS-3b). Price control may refuse it; the server decides.

import { useState } from "react"
import { TAX_CLASSES, makeCustomItem, type CartLine } from "./posCart"

export default function PosCustomItem({ onAdd }: { onAdd: (l: CartLine) => void }) {
  const [open, setOpen] = useState(false)
  const [name, setName] = useState("")
  const [price, setPrice] = useState("")
  const [taxClass, setTaxClass] = useState("STANDARD")
  const item = makeCustomItem(name, price, taxClass)
  const add = () => { if (!item) return; onAdd(item); setName(""); setPrice(""); setTaxClass("STANDARD"); setOpen(false) }
  if (!open) return <button type="button" onClick={() => setOpen(true)}>Custom item</button>
  return (
    <div role="dialog" aria-label="Custom item" style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,.4)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
      <div style={{ background: "var(--hf-surface, #fff)", padding: 18, borderRadius: 10, width: 340, display: "flex", flexDirection: "column", gap: 8 }}>
        <div style={{ fontWeight: 700 }}>Custom item</div>
        <label style={{ fontSize: 12 }}>What is it? <input value={name} onChange={(e) => setName(e.target.value)} style={{ width: "100%" }} autoFocus /></label>
        <label style={{ fontSize: 12 }}>Price (R, as the customer pays) <input type="number" min="0" step="0.01" value={price} onChange={(e) => setPrice(e.target.value)} style={{ width: "100%" }} /></label>
        <label style={{ fontSize: 12 }}>VAT
          <select value={taxClass} onChange={(e) => setTaxClass(e.target.value)} style={{ width: "100%" }}>
            {TAX_CLASSES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
          </select>
        </label>
        <div style={{ display: "flex", gap: 8, justifyContent: "flex-end" }}>
          <button type="button" onClick={() => setOpen(false)}>Cancel</button>
          <button type="button" disabled={!item} onClick={add}>Add to sale</button>
        </div>
      </div>
    </div>
  )
}
