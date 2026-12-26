// src/components/ui/ErrorBoundary.tsx — keeps a failure where it happened. Without it one broken component blanks the whole page (M6).
import { Component, Suspense, type ErrorInfo, type ReactNode } from 'react'
import { PartNotLoaded } from '../../lib/fetchPart'
import { ErrorState } from './ErrorState'
import { Skeleton, type SkeletonShape } from './Skeleton'

interface BoundaryProps {
  /** What failed, for the person and for the console: "Fuel", "Tanks". */
  name: string
  /** When this changes, for example the address, the content gets a new chance. */
  resetKey?: string
  children: ReactNode
}

export class ErrorBoundary extends Component<BoundaryProps, { error: Error | null; at: string | undefined }> {
  state = { error: null as Error | null, at: undefined as string | undefined }

  static getDerivedStateFromError(error: Error) { return { error } }

  static getDerivedStateFromProps(props: BoundaryProps, state: { error: Error | null; at: string | undefined }) {
    return props.resetKey === state.at ? null : { error: null, at: props.resetKey }
  }

  componentDidCatch(error: Error, info: ErrorInfo) { console.error(`[HandyFlow] ${this.props.name} failed`, error, info.componentStack) }

  render() {
    const { error } = this.state
    if (!error) return this.props.children
    // A part that was not fetched stays failed inside React.lazy, so trying again means loading the page again.
    const notLoaded = error instanceof PartNotLoaded
    return (
      <ErrorState title={notLoaded ? error.message : `${this.props.name} ran into a problem`}
        text={notLoaded ? (error.offline ? 'Open it once with a connection, and it also works without one.' : 'Check your connection and try again.') : 'The rest of HandyFlow still works, and what you saved is safe. Try again, or go to another page.'}
        onRetry={() => { if (notLoaded) window.location.reload(); else this.setState({ error: null }) }} />
    )
  }
}

/** A page or a section that is fetched when it is opened: its place while it is on its way, and its own failure when it breaks. */
export function Part({ name, resetKey, shape = 'page', children }: BoundaryProps & { shape?: SkeletonShape }) {
  return (
    <ErrorBoundary name={name} resetKey={resetKey}>
      <Suspense fallback={<Skeleton shape={shape} label={`Loading ${name}`} />}>{children}</Suspense>
    </ErrorBoundary>
  )
}
