// A picked photo is made ready to upload. The server accepts JPEG and PNG only (it re-saves every photo as JPEG).
// iPhone photos can be HEIC. Safari can open those, so we turn them into JPEG here; browsers that cannot open HEIC get a clear message.

export const isHeic = (f: { type: string; name: string }): boolean => /^image\/hei[cf]$/i.test(f.type) || /\.hei[cf]$/i.test(f.name)

export const HEIC_HELP = "This browser cannot open HEIC photos. On an iPhone choose Settings > Camera > Formats > Most Compatible, or share the photo as a JPEG."

export type Converter = (file: File) => Promise<Blob | null>

/** Draws the picture on a canvas and saves it as JPEG. Returns null when the browser cannot open the file. */
export const browserConverter: Converter = async file => {
  try {
    if (typeof createImageBitmap !== "function") return null
    const bmp = await createImageBitmap(file)
    const scale = Math.min(1, 2400 / Math.max(bmp.width, bmp.height))
    const canvas = document.createElement("canvas")
    canvas.width = Math.max(1, Math.round(bmp.width * scale)); canvas.height = Math.max(1, Math.round(bmp.height * scale))
    const ctx = canvas.getContext("2d")
    if (!ctx) return null
    ctx.fillStyle = "#fff"; ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(bmp, 0, 0, canvas.width, canvas.height)
    bmp.close?.()
    return await new Promise<Blob | null>(res => canvas.toBlob(b => res(b), "image/jpeg", 0.85))
  } catch { return null }
}

/** The file to upload. A HEIC photo becomes a JPEG; anything else is returned as it is. Throws an Error with plain words when it cannot be done. */
export async function preparePhoto(file: File, convert: Converter = browserConverter): Promise<File> {
  if (!isHeic(file)) return file
  const blob = await convert(file)
  if (!blob || blob.size === 0) throw new Error(HEIC_HELP)
  return new File([blob], file.name.replace(/\.hei[cf]$/i, "") + ".jpg", { type: "image/jpeg" })
}
