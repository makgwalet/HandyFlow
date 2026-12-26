// src/pages/projects/TabErrorBoundary.tsx — one broken tab does not take the project page with it. The shared boundary, by the name of the tab.
import type { ReactNode } from 'react'
import { ErrorBoundary } from '../../components/ui/ErrorBoundary'

export const TabErrorBoundary = ({ tab, children }: { tab: string; children: ReactNode }) => <ErrorBoundary name="This tab" resetKey={tab}>{children}</ErrorBoundary>
