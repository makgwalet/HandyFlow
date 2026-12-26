// src/lib/offlineParts.ts — the pages that people use without a signal. The app is fetched in parts, and a phone only keeps the parts it fetched (public/sw.js).
// So a driver or a field worker who opened the app in the office gets these as well, quietly, before they drive off.
const PARTS: { needs: string[]; load: () => Promise<unknown>[] }[] = [
  { needs: ['FUEL_DRIVER'], load: () => [import('../components/shell/AppShell'), import('../pages/fuel/FuelPage'), import('../pages/fuel/DriverTab')] },
  { needs: ['EARTHMOVING_WRITE', 'EARTHMOVING_MAINTAIN'], load: () => [import('../components/shell/AppShell'), import('../pages/earthmoving/EarthMovingPage')] },
]

let done = false

/** Once per page load, when the browser has nothing else to do, and only where the service worker keeps what is fetched. */
export function prepareForOffline(permissions: string[]) {
  if (done || typeof navigator === 'undefined' || !navigator.serviceWorker?.controller || navigator.onLine === false) return
  done = true
  const run = () => { for (const p of PARTS) if (p.needs.some(n => permissions.includes(n))) p.load().forEach(l => l.catch(() => { /* another time */ })) }
  if ('requestIdleCallback' in window) window.requestIdleCallback(run, { timeout: 10_000 }); else setTimeout(run, 3000)
}
