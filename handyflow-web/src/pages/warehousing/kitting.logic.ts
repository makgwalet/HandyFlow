// Kitting (server patch 0974). Pure helpers; the server checks everything again.
import { parseQty } from "./receiving"

export interface RecipeLineLite { componentItemId: string; sku: string; qtyPerKit: number }
export interface StockPosition { key: string; itemId: string; sku: string; lotId: string | null; lotNumber: string | null; locationId: string; locationCode: string; available: number }
export interface DraftPick { componentItemId: string; lotId: string | null; locationId: string; qty: number }

const round3 = (n: number) => Math.round(n * 1000) / 1000

/** Whole kits only, at least one, at most 100 000. Null when fine. */
export function kitsProblem(text: string): string | null {
  const q = parseQty(text)
  if (q == null || text.trim() === "" || q <= 0) return "Enter how many kits to build."
  if (!Number.isInteger(q)) return "Kits are built in whole numbers."
  if (q > 100000) return "At most 100 000 kits in one build."
  return null
}

/** What the build needs of each component. */
export function needed(recipe: RecipeLineLite[], kits: number): Record<string, number> {
  const m: Record<string, number> = {}
  for (const l of recipe) m[l.componentItemId] = round3(l.qtyPerKit * kits)
  return m
}

/** Typed quantities per stock position become picks. Blank and zero rows are left out. */
export function buildPicks(positions: StockPosition[], typed: Record<string, string>): { picks: DraftPick[]; problem: string | null } {
  const picks: DraftPick[] = []
  for (const p of positions) {
    const raw = (typed[p.key] ?? "").trim()
    if (raw === "") continue
    const q = parseQty(raw)
    if (q == null || q < 0) return { picks: [], problem: `${p.sku} at ${p.locationCode}: enter a quantity as a number.` }
    if (q === 0) continue
    if (Math.abs(q * 1000 - Math.round(q * 1000)) > 1e-6) return { picks: [], problem: `${p.sku} at ${p.locationCode}: at most three decimals.` }
    if (q > p.available) return { picks: [], problem: `${p.sku} at ${p.locationCode}: only ${p.available} is available.` }
    picks.push({ componentItemId: p.itemId, lotId: p.lotId, locationId: p.locationId, qty: q })
  }
  return { picks, problem: null }
}

/** How much of each component has been picked. */
export function picked(picks: DraftPick[]): Record<string, number> {
  const m: Record<string, number> = {}
  for (const p of picks) m[p.componentItemId] = round3((m[p.componentItemId] ?? 0) + p.qty)
  return m
}

/** Null when every component is picked exactly. Else the first component that is short or over. */
export function matchProblem(recipe: RecipeLineLite[], kits: number, picks: DraftPick[]): string | null {
  const need = needed(recipe, kits), got = picked(picks)
  for (const l of recipe) {
    const n = need[l.componentItemId], g = got[l.componentItemId] ?? 0
    if (g < n) return `${l.sku}: ${n} needed, ${g} picked.`
    if (g > n) return `${l.sku}: ${n} needed, too much picked (${g}).`
  }
  return null
}

export interface RecipeFormLine { itemId: string; qty: string }

/** Null when the recipe can be saved. Mirrors the server. */
export function recipeProblem(kitItemId: string, lines: RecipeFormLine[]): string | null {
  if (!kitItemId) return "Choose the item the kit is sold as."
  const used = lines.filter(l => l.itemId || l.qty.trim())
  if (used.length === 0) return "Add at least one component."
  if (used.length > 50) return "A kit can have at most 50 components."
  const seen = new Set<string>()
  for (const l of used) {
    if (!l.itemId) return "Every component needs an item."
    if (l.itemId === kitItemId) return "A kit cannot be a component of itself."
    if (seen.has(l.itemId)) return "The same component is on two lines. Combine them into one."
    seen.add(l.itemId)
    const q = parseQty(l.qty)
    if (q == null || q <= 0 || l.qty.trim() === "") return "Every component needs a quantity above zero."
    if (Math.abs(q * 1000 - Math.round(q * 1000)) > 1e-6) return "Quantities can have at most three decimals."
  }
  return null
}
