// Test helper: the bytes of a saved Blob (jsdom's Blob has no stream or text methods).
export const blobBytes = (b: Blob): Promise<Uint8Array> => new Promise((res, rej) => {
  const r = new FileReader(); r.onload = () => res(new Uint8Array(r.result as ArrayBuffer)); r.onerror = () => rej(r.error); r.readAsArrayBuffer(b)
})
/** The text, and whether the file starts with the UTF-8 byte order mark. */
export async function blobText(b: Blob): Promise<{ text: string; bom: boolean }> {
  const bytes = await blobBytes(b)
  const bom = bytes[0] === 0xef && bytes[1] === 0xbb && bytes[2] === 0xbf
  return { text: new TextDecoder().decode(bom ? bytes.slice(3) : bytes), bom }
}
