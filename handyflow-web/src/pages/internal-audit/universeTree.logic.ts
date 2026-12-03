// Ordering and labels for the audit universe tree (V1097). Pure functions, no React.

export interface TreeEntry { id: string; name: string; parentId?: string | null }
export interface TreeRow<T extends TreeEntry> { entry: T; depth: number }

export const ENTITY_TYPES: { value: string; label: string }[] = [
  { value: "ORGANISATION", label: "Organisation" }, { value: "LEGAL_ENTITY", label: "Legal entity" },
  { value: "DEPARTMENT", label: "Department" }, { value: "BRANCH", label: "Branch or site" },
  { value: "PROCESS", label: "Business process" }, { value: "SYSTEM", label: "System" },
  { value: "PROJECT", label: "Project" }, { value: "THIRD_PARTY", label: "Third party" }, { value: "OTHER", label: "Other" },
]

export const entityTypeLabel = (t: string | null | undefined): string => ENTITY_TYPES.find(x => x.value === t)?.label ?? "Business process"

/** Parents first, children indented under them, siblings by name. An entry whose parent is not in the list is shown at the top level. */
export function orderTree<T extends TreeEntry>(entries: T[]): TreeRow<T>[] {
  const ids = new Set(entries.map(e => e.id))
  const kids = new Map<string | null, T[]>()
  for (const e of entries) {
    const key = e.parentId && ids.has(e.parentId) && e.parentId !== e.id ? e.parentId : null
    kids.set(key, [...(kids.get(key) ?? []), e])
  }
  const out: TreeRow<T>[] = []
  const seen = new Set<string>()
  const walk = (parent: string | null, depth: number) => {
    for (const e of [...(kids.get(parent) ?? [])].sort((a, b) => a.name.localeCompare(b.name))) {
      if (seen.has(e.id)) continue
      seen.add(e.id)
      out.push({ entry: e, depth })
      walk(e.id, depth + 1)
    }
  }
  walk(null, 0)
  return out
}

/** Areas that may be chosen as the parent of `selfId`: not itself and not one of its own descendants. */
export function parentChoices<T extends TreeEntry>(entries: T[], selfId: string | null): T[] {
  if (!selfId) return entries
  const blocked = new Set<string>([selfId])
  let grew = true
  while (grew) {
    grew = false
    for (const e of entries) if (e.parentId && blocked.has(e.parentId) && !blocked.has(e.id)) { blocked.add(e.id); grew = true }
  }
  return entries.filter(e => !blocked.has(e.id))
}

/** "Due 12 Mar 2027", "Overdue since 12 Mar 2026" or "" when no review date is known. */
export function reviewLabel(nextReviewDate: string | null | undefined, today: Date = new Date()): string {
  if (!nextReviewDate) return ""
  const d = new Date(nextReviewDate + "T00:00:00")
  const text = d.toLocaleDateString("en-ZA", { day: "numeric", month: "short", year: "numeric" })
  return d < new Date(today.getFullYear(), today.getMonth(), today.getDate()) ? `Overdue since ${text}` : `Due ${text}`
}
