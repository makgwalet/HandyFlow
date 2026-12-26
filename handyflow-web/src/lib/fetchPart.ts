// src/lib/fetchPart.ts — fetches one part of the app. After a release the old parts are gone from the server, so a tab that was left open cannot fetch
// one it has not used yet. The tab then loads the new release, once; a second failure is shown to the person (components/ui/ErrorBoundary).
const RELOADED_AT = 'hf-reloaded-for-release'
const ONCE_IN_MS = 60_000

export class PartNotLoaded extends Error {
  readonly offline: boolean
  constructor(offline: boolean) {
    super(offline ? 'This page is not on this device yet, and there is no connection.' : 'This page could not be loaded.')
    this.name = 'PartNotLoaded'
    this.offline = offline
  }
}

/** True when this tab may reload: not if it did so a moment ago, and not if the browser cannot remember that it did. */
function mayReload(now: number): boolean {
  try {
    if (now - Number(sessionStorage.getItem(RELOADED_AT) ?? 0) < ONCE_IN_MS) return false
    sessionStorage.setItem(RELOADED_AT, String(now))
    return true
  } catch { return false }
}

export const reloadPage = { now: () => window.location.reload() }

export async function fetchPart<M>(load: () => Promise<M>): Promise<M> {
  try { return await load() } catch {
    // A short dropout is common on a phone: ask once more before saying anything.
    await new Promise(r => setTimeout(r, 400))
    try { return await load() } catch {
      if (navigator.onLine === false) throw new PartNotLoaded(true)
      if (mayReload(Date.now())) { reloadPage.now(); return new Promise<M>(() => { /* the page is on its way out */ }) }
      throw new PartNotLoaded(false)
    }
  }
}
