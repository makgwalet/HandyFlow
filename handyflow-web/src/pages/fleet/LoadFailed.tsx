// src/pages/fleet/LoadFailed.tsx
//
// Shown when a list could not be loaded, so a network or server problem never looks like "no records". Offers a retry.
export default function LoadFailed({ what, onRetry }: { what: string; onRetry?: () => void }) {
  return (
    <div role="alert" style={{ textAlign: "center", padding: 32, border: "1px dashed var(--hf-border)", borderRadius: 10, color: "var(--hf-text-muted)" }}>
      <div style={{ fontWeight: 700, color: "var(--hf-danger-text)", marginBottom: 4 }}>Couldn't load {what}.</div>
      <div style={{ fontSize: 12.5, marginBottom: 10 }}>Check your connection and try again. Nothing has been lost.</div>
      {onRetry && <button type="button" onClick={onRetry} style={{ padding: "6px 14px", borderRadius: 8, border: "1px solid var(--hf-border)", background: "var(--hf-surface)", cursor: "pointer", fontSize: 12.5, fontWeight: 600 }}>Try again</button>}
    </div>
  )
}
