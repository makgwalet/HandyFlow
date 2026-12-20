// Park the current sale and bring it back later (POS-3b). Kept in this browser only; stock is not reserved.

import { useState } from "react"
import { dropHeld, holdSale, listHeld, resumeHeld, type CartLine, type HeldSale } from "./posCart"

export default function PosHeldSales({ cart, customer, onHold, onResume }: {
  cart: CartLine[]; customer: string; onHold: () => void; onResume: (lines: CartLine[], customer: string) => void
}) {
  const [held, setHeld] = useState<HeldSale[]>(() => listHeld())
  const [open, setOpen] = useState(false)
  const park = () => { if (holdSale(cart, customer)) { setHeld(listHeld()); onHold() } }
  const take = (id: string) => {
    if (cart.length > 0 && !window.confirm("Put the current sale on hold first? Taking this one back will replace it.")) return
    if (cart.length > 0) holdSale(cart, customer)
    const h = resumeHeld(id)
    setHeld(listHeld()); setOpen(false)
    if (h) onResume(h.lines, h.customer)
  }
  return (
    <span style={{ display: "inline-flex", gap: 6, position: "relative" }}>
      <button type="button" disabled={cart.length === 0} onClick={park}>Hold</button>
      <button type="button" disabled={held.length === 0} onClick={() => setOpen((o) => !o)}>Held ({held.length})</button>
      {open && held.length > 0 && (
        <div role="list" style={{ position: "absolute", top: "110%", right: 0, zIndex: 20, background: "var(--hf-surface, #fff)", border: "1px solid var(--hf-border)", borderRadius: 8, padding: 8, width: 260 }}>
          {held.map((h) => (
            <div key={h.id} role="listitem" style={{ display: "flex", justifyContent: "space-between", alignItems: "center", fontSize: 12, margin: "4px 0" }}>
              <span>{new Date(h.heldAt).toLocaleTimeString("en-ZA", { hour: "2-digit", minute: "2-digit" })} · {h.lines.length} item{h.lines.length === 1 ? "" : "s"}{h.customer ? ` · ${h.customer}` : ""}</span>
              <span style={{ display: "inline-flex", gap: 4 }}>
                <button type="button" onClick={() => take(h.id)}>Resume</button>
                <button type="button" aria-label="Discard held sale" onClick={() => { dropHeld(h.id); setHeld(listHeld()) }}>×</button>
              </span>
            </div>
          ))}
        </div>
      )}
    </span>
  )
}
