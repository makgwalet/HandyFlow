/** Full screen for a till that stands on its own. Inside the Tauri shell it uses the window API; in a plain browser it uses the browser's own full screen. Never throws: a till that cannot go full screen still sells. */
export async function setFullScreen(on: boolean): Promise<boolean> {
  try {
    const w = await import('@tauri-apps/api/window')
    await w.appWindow.setFullscreen(on)
    return true
  } catch { /* not in the Tauri shell, or not allowed */ }
  try {
    if (on) await document.documentElement.requestFullscreen()
    else if (document.fullscreenElement) await document.exitFullscreen()
    return true
  } catch { return false }
}

/** In kiosk mode the right-click menu is switched off so staff cannot reach "Inspect" or "Back" from the till. */
export function blockContextMenu(on: boolean): () => void {
  if (!on) return () => {}
  const h = (e: Event) => e.preventDefault()
  window.addEventListener('contextmenu', h)
  return () => window.removeEventListener('contextmenu', h)
}
