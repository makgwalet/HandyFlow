export const DELETED_PAGE_SIZE = 50

/** The request for one page of deleted customers (most recently deleted first, so no sort is sent). */
export function deletedUrl(page: number): string {
  return `/api/v1/crm/customers/deleted?page=${Math.max(0, page)}&size=${DELETED_PAGE_SIZE}`
}

/** "51–100 of 120" for the footer; empty when there is nothing. */
export function deletedRange(page: number, shown: number, total: number): string {
  if (total <= 0 || shown <= 0) return ''
  const from = page * DELETED_PAGE_SIZE + 1
  return `${from}–${from + shown - 1} of ${total}`
}

/** After restoring the last row on a page, step back so the person is not left on an empty page. */
export function pageAfterRestore(page: number, shown: number): number {
  return shown <= 1 && page > 0 ? page - 1 : page
}
