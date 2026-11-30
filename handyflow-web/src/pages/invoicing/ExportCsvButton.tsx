// src/pages/invoicing/ExportCsvButton.tsx
//
// "Export CSV" for a report. `build` returns the file's text (and says if it had to stop early); the button saves it and shows
// what happened next to itself.
import { useState } from "react"
import { Download } from "lucide-react"
import { downloadCsv } from "./csv"
import { Btn } from "./ui"

export interface BuiltCsv { csv: string; truncated?: boolean }

export default function ExportCsvButton({ fileName, build, disabled }: { fileName: string; build: () => Promise<BuiltCsv> | BuiltCsv; disabled?: boolean }) {
  const [busy, setBusy] = useState(false)
  const [note, setNote] = useState<{ text: string; bad: boolean } | null>(null)
  async function run() {
    setBusy(true); setNote(null)
    try {
      const b = await build()
      downloadCsv(fileName, b.csv)
      if (b.truncated) setNote({ text: "Saved the first part only: there are more rows than one file holds. Narrow the dates and export again.", bad: false })
    } catch {
      setNote({ text: "The file could not be made. Please try again.", bad: true })
    } finally { setBusy(false) }
  }
  return (
    <span style={{ display: "inline-flex", alignItems: "center", gap: 8 }}>
      <Btn variant="secondary" icon={Download} onClick={run} disabled={disabled || busy}>{busy ? "Preparing..." : "Export CSV"}</Btn>
      {note && <span role={note.bad ? "alert" : "status"} style={{ fontSize: 12, color: note.bad ? "var(--hf-danger-text)" : "var(--hf-text-faint)" }}>{note.text}</span>}
    </span>
  )
}
