// src/pages/projects/snagPhotos.ts
// What a snag photo file may be. The server checks the same rules (SnagRules.fileProblem).
export const MAX_PHOTO_MB = 10
const OK = /^image\/(jpeg|png|webp|heic|heif)$/i

/** Why a chosen file cannot be uploaded, or null. */
export function photoProblem(file: { type: string; size: number }): string | null {
  if (!OK.test(file.type)) return 'Only photos (JPG, PNG, WebP or HEIC) can be added.'
  if (file.size <= 0) return 'The photo is empty.'
  if (file.size > MAX_PHOTO_MB * 1024 * 1024) return `A photo can be at most ${MAX_PHOTO_MB} MB.`
  return null
}
