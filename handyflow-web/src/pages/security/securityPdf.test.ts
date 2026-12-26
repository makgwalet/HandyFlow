import { describe, it, expect } from "vitest"
import { fileNameFrom, readBlobError } from "./securityPdf"

describe("fileNameFrom", () => {
  it("prefers the UTF-8 name", () => {
    expect(fileNameFrom(`inline; filename="x.pdf"; filename*=UTF-8''INC-1%20S%C5%8Dn.pdf`, "f.pdf")).toBe("INC-1 Sōn.pdf")
  })
  it("uses the plain name", () => {
    expect(fileNameFrom(`inline; filename="incident-7c3e91a4.pdf"`, "f.pdf")).toBe("incident-7c3e91a4.pdf")
  })
  it("falls back when the header is missing or not exposed", () => {
    expect(fileNameFrom(undefined, "checkpoint-labels.pdf")).toBe("checkpoint-labels.pdf")
  })
})

describe("readBlobError", () => {
  it("turns a JSON error blob back into an object so the page shows the server's message", async () => {
    const e = { response: { data: new Blob([JSON.stringify({ message: "Site not found" })], { type: "application/json" }) } }
    await readBlobError(e)
    expect((e.response.data as unknown as { message: string }).message).toBe("Site not found")
  })
  it("leaves a non-JSON body alone", async () => {
    const blob = new Blob(["<html>bad gateway</html>"])
    const e = { response: { data: blob } }
    await readBlobError(e)
    expect(e.response.data).toBe(blob)
  })
  it("ignores errors with no response", async () => {
    const e = new Error("network")
    expect(await readBlobError(e)).toBe(e)
  })
})
