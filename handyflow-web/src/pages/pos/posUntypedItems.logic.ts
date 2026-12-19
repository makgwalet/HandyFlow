// S1: items POS sold that the catalogue holds no type for. POS counts them as stock. Read-only; fix the type in the Catalogue.

export interface UntypedLine { itemId: string; name: string | null; sku: string | null; kind: "NO_TYPE" | "NOT_FOUND"; qtySold: number | string; lastSold: string | null }
export interface Untyped {
  from: string; to: string; timeZone: string; itemsChecked: number; itemsCapped: boolean; items: UntypedLine[]; notes: string[]
}

export function kindText(k: UntypedLine["kind"]): string {
  return k === "NO_TYPE" ? "No type set" : "No longer in the catalogue"
}

export function itemLabel(l: Pick<UntypedLine, "name" | "kind">): string {
  return l.name || (l.kind === "NOT_FOUND" ? "(item not found)" : "(no name)")
}

/** The line above the table. It says how many were checked, so "none" is never read as "everything is fine". */
export function summaryText(r: Pick<Untyped, "itemsChecked" | "itemsCapped" | "items">): string {
  if (r.itemsChecked === 0) return "No catalogue items were sold in this period."
  const checked = `${r.itemsChecked} item${r.itemsChecked === 1 ? "" : "s"} sold${r.itemsCapped ? " (the most sold; more exist)" : ""} checked.`
  const n = r.items.length
  return n === 0 ? `${checked} None has an unset type.` : `${checked} ${n} need${n === 1 ? "s" : ""} a look.`
}
