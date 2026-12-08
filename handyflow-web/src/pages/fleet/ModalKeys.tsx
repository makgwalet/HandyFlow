// src/pages/fleet/ModalKeys.tsx
//
// Put inside a modal overlay: Escape closes it, the first field gets focus, the dialog is named after its heading, fields are tied to their labels for screen readers, and
// focus returns to whatever opened it. (Clicking outside does not close, so a half-filled form is never lost by accident.)
import { useEffect } from "react"

export default function ModalKeys({ onClose }: { onClose: () => void }) {
  useEffect(() => {
    const opener = document.activeElement as HTMLElement | null
    const dialog = Array.from(document.querySelectorAll<HTMLElement>('[role="dialog"][data-fleet-modal]')).pop()
    const title = dialog?.querySelector("h2, h3")?.textContent
    if (dialog && title && !dialog.getAttribute("aria-label")) dialog.setAttribute("aria-label", title)
    dialog?.querySelector<HTMLElement>("input:not([type=hidden]):not([disabled]), select:not([disabled]), textarea:not([disabled])")?.focus()
    // Older forms put a label next to a field without tying them together; tie them, now and as fields appear.
    let n = 0
    const tie = () => {
      if (!dialog) return
      dialog.querySelectorAll("label").forEach(l => {
        if (l.htmlFor || l.querySelector("input, select, textarea")) return
        const ctl = (l.nextElementSibling?.matches("input, select, textarea") ? l.nextElementSibling : l.parentElement?.querySelector("input, select, textarea")) as HTMLElement | null
        if (!ctl || (document.querySelector(`label[for="${ctl.id}"]`) && ctl.id)) return
        if (!ctl.id) ctl.id = `mk-${Date.now().toString(36)}-${n++}`
        l.htmlFor = ctl.id
      })
    }
    tie()
    const watcher = dialog ? new MutationObserver(tie) : null
    if (dialog && watcher) watcher.observe(dialog, { childList: true, subtree: true })
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") { e.stopPropagation(); onClose() } }
    document.addEventListener("keydown", onKey)
    return () => { watcher?.disconnect(); document.removeEventListener("keydown", onKey); opener?.focus?.() }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  return null
}
