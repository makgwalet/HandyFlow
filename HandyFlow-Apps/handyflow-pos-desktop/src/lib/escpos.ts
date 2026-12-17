/** ESC/POS bytes for a thermal receipt printer. Plain text only: accents are folded to plain letters so every printer prints something readable. */
const ESC = 0x1b, GS = 0x1d, LF = 0x0a

const FOLD: Record<string, string> = { 'à': 'a', 'á': 'a', 'â': 'a', 'ä': 'a', 'è': 'e', 'é': 'e', 'ê': 'e', 'ë': 'e', 'ì': 'i', 'í': 'i', 'î': 'i', 'ï': 'i',
  'ò': 'o', 'ó': 'o', 'ô': 'o', 'ö': 'o', 'ù': 'u', 'ú': 'u', 'û': 'u', 'ü': 'u', 'ç': 'c', 'ñ': 'n', 'À': 'A', 'Á': 'A', 'È': 'E', 'É': 'E', 'Ö': 'O', 'Ü': 'U', '–': '-', '—': '-', '·': '-', '’': "'", '‘': "'", '“': '"', '”': '"' }

/** One printable ASCII byte per character; anything else becomes '?'. */
export function asciiBytes(text: string): number[] {
  const out: number[] = []
  for (const ch of text) {
    const c = FOLD[ch] ?? ch
    const code = c.charCodeAt(0)
    out.push(c.length === 1 && code >= 0x20 && code < 0x7f ? code : 0x3f)
  }
  return out
}

export const init = (): number[] => [ESC, 0x40]
export const align = (a: 'left' | 'center'): number[] => [ESC, 0x61, a === 'center' ? 1 : 0]
export const bold = (on: boolean): number[] => [ESC, 0x45, on ? 1 : 0]
export const feed = (lines: number): number[] => [ESC, 0x64, Math.max(0, Math.min(255, lines))]
/** Partial cut after feeding a few lines. */
export const cut = (): number[] => [GS, 0x56, 0x42, 0x03]
/** Opens the cash drawer wired to the printer (pin 2, a short pulse). Pin 5 drawers: use pin 1 below. */
export const drawerKick = (pin: 0 | 1 = 0): number[] => [ESC, 0x70, pin, 0x32, 0x32]

export function textLine(text: string): number[] { return [...asciiBytes(text), LF] }

/** A whole slip: lines of text, optional bold title lines (those starting with "# "), cut at the end, and the drawer pulse first when asked. */
export function slipBytes(lines: string[], opts: { openDrawer: boolean; drawerPin?: 0 | 1 }): number[] {
  const out: number[] = [...init()]
  if (opts.openDrawer) out.push(...drawerKick(opts.drawerPin ?? 0))
  for (const l of lines) {
    if (l.startsWith('# ')) out.push(...align('center'), ...bold(true), ...textLine(l.slice(2)), ...bold(false), ...align('left'))
    else out.push(...textLine(l))
  }
  out.push(...feed(4), ...cut())
  return out
}

/** Only the drawer pulse, for "no sale". */
export const drawerOnly = (pin: 0 | 1 = 0): number[] => [...init(), ...drawerKick(pin)]
