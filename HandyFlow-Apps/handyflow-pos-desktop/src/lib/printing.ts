import { slipBytes } from './escpos'
import { slipHtml, slipLines, type SlipData } from './slip'
import type { TillSettings } from '../store/settings'

type Invoke = (cmd: string, args: Record<string, unknown>) => Promise<unknown>

async function tauriInvoke(): Promise<Invoke | null> {
  if (typeof window === 'undefined' || !('__TAURI__' in window)) return null
  try { return (await import('@tauri-apps/api/tauri')).invoke as Invoke } catch { return null }
}

function systemPrint(html: string): void {
  const frame = document.createElement('iframe')
  frame.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0'
  document.body.appendChild(frame)
  frame.srcdoc = html
  frame.onload = () => { frame.contentWindow?.focus(); frame.contentWindow?.print(); setTimeout(() => frame.remove(), 2000) }
}

/**
 * Prints a slip the way this till is set up. Returns a message when it could not print (the sale is already saved either way: a printing
 * fault never loses a sale), or null when all is well. The drawer opens only with the slip of a cash sale, and only when it is switched on.
 */
export async function printSlip(slip: SlipData, s: TillSettings): Promise<string | null> {
  if (s.printMode === 'none') return null
  if (s.printMode === 'system') { systemPrint(slipHtml(slip, s.paper)); return null }
  const invoke = await tauriInvoke()
  if (!invoke) return 'Direct printing works only in the installed app. Choose "System print" in Settings to print from a browser.'
  if (!s.printerTarget.trim()) return 'No printer is set. Choose one in Settings.'
  const bytes = slipBytes(slipLines(slip, s.paper), { openDrawer: s.drawerOnCash && slip.method === 'CASH' && !slip.reprint, drawerPin: s.drawerPin })
  try { await invoke('print_raw', { target: s.printerTarget, bytes }); return null }
  catch (e) { return typeof e === 'string' ? e : 'The slip could not be printed.' }
}
