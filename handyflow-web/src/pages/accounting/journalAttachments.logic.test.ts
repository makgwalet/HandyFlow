import { describe, expect, it } from "vitest"
import { MAX_BYTES, MAX_PER_JOURNAL, asList, canRemove, errorText, fileProblem, sizeText, typeFor } from "./journalAttachments.logic"

const f = (name: string, type: string, size = 1000) => ({ name, type, size })

describe("fileProblem", () => {
  it("accepts the allowed kinds", () => {
    expect(fileProblem(f("a.pdf", "application/pdf"), 0)).toBeNull()
    expect(fileProblem(f("a.png", "image/png"), 9)).toBeNull()
  })
  it("accepts a csv the browser gave no type for", () => {
    expect(fileProblem(f("bank.CSV", ""), 0)).toBeNull()
  })
  it("refuses empty, too big, wrong kind and a full journal", () => {
    expect(fileProblem(f("a.pdf", "application/pdf", 0), 0)).toContain("empty")
    expect(fileProblem(f("a.pdf", "application/pdf", MAX_BYTES + 1), 0)).toContain("5 MB")
    expect(fileProblem(f("a.exe", "application/x-msdownload"), 0)).toContain("Attach a PDF")
    expect(fileProblem(f("a.pdf", "application/pdf"), MAX_PER_JOURNAL)).toContain("at most 10")
  })
})

describe("helpers", () => {
  it("fills in a missing type from the extension", () => {
    expect(typeFor(f("x.csv", ""))).toBe("text/csv")
    expect(typeFor(f("x.pdf", "application/pdf"))).toBe("application/pdf")
  })
  it("shows sizes plainly", () => {
    expect(sizeText(500)).toBe("500 B")
    expect(sizeText(2048)).toBe("2 KB")
    expect(sizeText(3 * 1024 * 1024)).toBe("3.0 MB")
  })
  it("lets only a manager remove from a draft", () => {
    expect(canRemove("DRAFT", true)).toBe(true)
    expect(canRemove("DRAFT", false)).toBe(false)
    expect(canRemove("POSTED", true)).toBe(false)
  })
  it("copes with an unexpected list or error shape", () => {
    expect(asList({ content: [] })).toEqual([])
    expect(asList(undefined)).toEqual([])
    expect(errorText({ response: { data: { message: "Too big" } } }, "x")).toBe("Too big")
    expect(errorText(new Error("n"), "fallback")).toBe("fallback")
  })
})
