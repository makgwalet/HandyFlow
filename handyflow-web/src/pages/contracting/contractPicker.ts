// Choosing a contract from a list that may be longer than one page. Pure helpers; the page does the fetching.
export interface PickerContract { id: string; contractNumber: string; title: string; status: string }

const ENDED = ['TERMINATED', 'EXPIRED', 'DECLINED', 'CANCELLED']

/** Contracts someone can still attach an obligation to, narrowed by what was typed (number or title, any case). */
export function pickable<T extends PickerContract>(all: T[], typed: string): T[] {
  const q = typed.trim().toLowerCase()
  return all
    .filter(c => !ENDED.includes(c.status))
    .filter(c => !q || c.contractNumber.toLowerCase().includes(q) || c.title.toLowerCase().includes(q))
}

/** Whether another page should be fetched: the server says this was not the last one, and we have not hit our own cap. */
export function wantsNextPage(page: { last?: boolean; number?: number } | undefined, fetchedPages: number, maxPages = 10): boolean {
  if (!page || page.last !== false) return false
  return fetchedPages < maxPages
}
