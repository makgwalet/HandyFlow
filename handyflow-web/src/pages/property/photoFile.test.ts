import { describe, it, expect } from "vitest"
import { isHeic, preparePhoto, HEIC_HELP } from "./photoFile"

const f = (name: string, type: string) => new File([new Uint8Array([1, 2, 3])], name, { type })

describe("photoFile", () => {
  it("knows a HEIC file by type or by name", () => {
    expect(isHeic(f("a.heic", "image/heic"))).toBe(true)
    expect(isHeic(f("a.HEIF", ""))).toBe(true)
    expect(isHeic(f("a.jpg", "image/jpeg"))).toBe(false)
  })
  it("leaves a JPEG alone", async () => {
    const jpg = f("a.jpg", "image/jpeg")
    expect(await preparePhoto(jpg, async () => { throw new Error("must not be called") })).toBe(jpg)
  })
  it("turns HEIC into a JPEG when the browser can open it", async () => {
    const out = await preparePhoto(f("IMG_1.HEIC", "image/heic"), async () => new Blob([new Uint8Array([9, 9])], { type: "image/jpeg" }))
    expect(out.type).toBe("image/jpeg")
    expect(out.name).toBe("IMG_1.jpg")
  })
  it("says so plainly when the browser cannot", async () => {
    await expect(preparePhoto(f("x.heic", "image/heic"), async () => null)).rejects.toThrow(HEIC_HELP)
  })
})
