// src/pages/fleet/SectionBoundary.tsx
//
// Wraps one tab of a record page, so an unexpected answer from the server breaks that tab only, not the whole page.
import { Component, type ReactNode } from "react"

export default class SectionBoundary extends Component<{ name: string; children: ReactNode }, { failed: boolean }> {
  state = { failed: false }
  static getDerivedStateFromError() { return { failed: true } }
  componentDidCatch(e: unknown) { console.error(`Fleet section "${this.props.name}" failed to draw`, e) }
  render() {
    if (!this.state.failed) return this.props.children
    return (
      <div role="alert" style={{ padding: 20, border: "1px dashed var(--hf-border)", borderRadius: 10, color: "var(--hf-text-muted)", fontSize: 13 }}>
        <strong style={{ color: "var(--hf-danger-text)" }}>{this.props.name} could not be shown.</strong> The rest of the vehicle is fine. Refresh the page to try again.
      </div>)
  }
}
