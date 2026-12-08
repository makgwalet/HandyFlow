// Pointers from a methodology requirement to the workpaper files that show it was met. A pointer is not proof; the outcome is still recorded by a person.

export interface EvidenceRow { itemId: string; workpaperId: string; fileName: string; reviewStatus: string; deleted: boolean; linkedBy: string; linkedAt: string }
export interface FileOption { id: string; fileName: string; reviewStatus: string }

export const evidenceFor = (rows: EvidenceRow[] | undefined, itemId: string) => (rows ?? []).filter(r => r.itemId === itemId)

const status = (s: string) => s.replace(/_/g, " ").toLowerCase()
export const evidenceText = (r: EvidenceRow) => `${r.fileName} (${r.deleted ? "deleted" : status(r.reviewStatus)})`

/** Files that can still be linked to the requirement: not already linked. */
export const linkable = (files: FileOption[], rows: EvidenceRow[] | undefined, itemId: string): FileOption[] => {
  const have = new Set(evidenceFor(rows, itemId).map(r => r.workpaperId))
  return files.filter(f => !have.has(f.id)).sort((a, b) => a.fileName.localeCompare(b.fileName))
}

export const countText = (n: number) => (n === 0 ? "No workpapers linked" : n === 1 ? "1 workpaper linked" : `${n} workpapers linked`)

/** Said once under the list so nobody reads a link as a finished requirement. */
export const POINTER_NOTE = "A linked workpaper or programme step is a pointer, not proof. The result is still recorded by a person."
