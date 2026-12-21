import { useState } from "react"
import { csDownload } from "./csDownload"

/** One button that downloads a file and says plainly if it failed. */
export default function DownloadButton({ path, fileName, label, style }: { path: string; fileName: string; label: string; style?: React.CSSProperties }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  async function go() {
    setBusy(true); setError(null)
    setError(await csDownload(path, fileName))
    setBusy(false)
  }
  return (
    <span style={{ display: "inline-flex", gap: 8, alignItems: "center" }}>
      <button type="button" style={{ padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer", opacity: busy ? 0.5 : 1, ...style }}
        disabled={busy} onClick={go}>{busy ? "Preparing..." : label}</button>
      {error && <span role="alert" style={{ fontSize: 11, color: "var(--hf-danger-text, #B91C1C)" }}>{error}</span>}
    </span>
  )
}
