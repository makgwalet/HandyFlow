/**
 * The customer picker asks the server for a short, searchable list instead of the first 500 customers, so a company with
 * more customers than that never loses any. Pure helpers.
 */

export const PICKER_SIZE = 25

export interface PickerCustomer { id: string; name: string }

export function pickerPath(search: string): string {
  const q = search.trim()
  return `/api/v1/crm/customers?size=${PICKER_SIZE}&sort=name,asc${q ? `&search=${encodeURIComponent(q)}` : ""}`
}

/** The list, with the chosen customer kept in it even when the current search does not return them. */
export function withSelected<T extends PickerCustomer>(list: T[], selected: T | null | undefined): T[] {
  if (!selected || !selected.id || list.some(c => c.id === selected.id)) return list
  return [selected, ...list]
}

/** A hint when the list is cut, so the person knows to type; null when everything matching is shown. */
export function moreText(shown: number, total: number): string | null {
  return total > shown ? `Showing the first ${shown} of ${total} customers. Type to narrow the list.` : null
}
