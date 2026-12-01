import { describe, expect, it } from "vitest"
import { currentSubmission, methodLabel, receiptProblem, receiptWarning, recordBody, recordProblem, statusLabel } from "./submission.logic"

const NOW = new Date("2026-12-10T10:00:00Z")
const at = (hoursAgo: number) => new Date(NOW.getTime() - hoursAgo * 3_600_000).toISOString()

describe("receiptWarning", () => {
  it("says nothing records the submission when there are no records", () => {
    expect(receiptWarning([], NOW)).toContain("Nothing records")
  })
  it("does not nag a fresh submission, then asks for the receipt after two days", () => {
    expect(receiptWarning([{ status: "SUBMITTED", submittedAt: at(5) }], NOW)).toBeNull()
    expect(receiptWarning([{ status: "SUBMITTED", submittedAt: at(49) }], NOW)).toContain("No receipt")
  })
  it("is quiet once a receipt is confirmed, even with older attempts around", () => {
    expect(receiptWarning([{ status: "RECEIPT_CONFIRMED", submittedAt: at(1) }, { status: "FAILED", submittedAt: at(100) }], NOW)).toBeNull()
  })
  it("asks for a new record when the only attempt failed", () => {
    expect(receiptWarning([{ status: "FAILED", submittedAt: at(3) }], NOW)).toContain("did not go through")
  })
})

describe("currentSubmission", () => {
  it("prefers the confirmed one, then the one waiting, else none", () => {
    const list = [{ status: "SUBMITTED", submittedAt: at(1), id: "a" }, { status: "RECEIPT_CONFIRMED", submittedAt: at(9), id: "b" }]
    expect(currentSubmission(list)?.id).toBe("b")
    expect(currentSubmission([list[0]])?.id).toBe("a")
    expect(currentSubmission([{ status: "FAILED", submittedAt: at(1) }])).toBeNull()
  })
})

describe("receiptProblem", () => {
  it("accepts a PDF or image under 10 MB and explains everything else", () => {
    expect(receiptProblem({ type: "application/pdf", size: 1000 })).toBeNull()
    expect(receiptProblem(null)).toContain("Choose")
    expect(receiptProblem({ type: "application/pdf", size: 0 })).toContain("empty")
    expect(receiptProblem({ type: "application/pdf", size: 11 * 1024 * 1024 })).toContain("10 MB")
    expect(receiptProblem({ type: "text/html", size: 10 })).toContain("PDF, PNG or JPEG")
  })
})

describe("record form", () => {
  it("needs a method and a destination", () => {
    expect(recordProblem({ method: "", destination: "x", when: "", confirmationNumber: "" })).toContain("how")
    expect(recordProblem({ method: "EMAIL", destination: "  ", when: "", confirmationNumber: "" })).toContain("where")
    expect(recordProblem({ method: "EMAIL", destination: "bids@city.gov.za", when: "", confirmationNumber: "" })).toBeNull()
  })
  it("sends trimmed text, no time when none was chosen, and an ISO time when one was", () => {
    expect(recordBody({ method: "PORTAL", destination: " etenders.gov.za ", when: "", confirmationNumber: " " }))
      .toEqual({ method: "PORTAL", destination: "etenders.gov.za", submittedAt: null, confirmationNumber: null })
    expect(recordBody({ method: "PORTAL", destination: "x", when: "2026-12-10T09:00", confirmationNumber: "A1" }).submittedAt).toMatch(/^2026-12-10T/)
  })
})

describe("labels", () => {
  it("are readable and fall back to the code", () => {
    expect(methodLabel("HAND_DELIVERY")).toBe("Hand delivery")
    expect(statusLabel("SUBMITTED")).toBe("Waiting for receipt")
    expect(statusLabel("WHATEVER")).toBe("WHATEVER")
  })
})
