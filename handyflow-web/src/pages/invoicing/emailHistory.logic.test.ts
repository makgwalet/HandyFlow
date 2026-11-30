import { describe, it, expect } from "vitest"
import { canAllowAgain, canReportBounce, canRetry, itemTone, detailLine, kindLabel, problemCount, statusLabel, statusTone } from "./emailHistory.logic"

describe("email history", () => {
  it("names the kinds of email", () => {
    expect(kindLabel("REMINDER")).toBe("Overdue reminder")
    expect(kindLabel("RECEIPT")).toBe("Payment receipt")
    expect(kindLabel("SOMETHING_NEW")).toBe("Email")
  })
  it("says how each one went", () => {
    expect(statusLabel({ status: "SENT", attempts: 1 })).toBe("Sent")
    expect(statusLabel({ status: "PENDING", attempts: 0 })).toBe("Queued")
    expect(statusLabel({ status: "PENDING", attempts: 2 })).toBe("Retrying (try 2 failed)")
    expect(statusLabel({ status: "FAILED", attempts: 5 })).toBe("Not delivered")
    expect(statusLabel({ status: "ERROR", attempts: 1 })).toBe("Not sent")
  })
  it("colours them", () => {
    expect(statusTone("SENT")).toBe("ok")
    expect(statusTone("PENDING")).toBe("info")
    expect(statusTone("FAILED")).toBe("bad")
    expect(statusTone("ERROR")).toBe("bad")
  })
  it("offers a retry only for a delivery we gave up on, and only to someone allowed to send", () => {
    expect(canRetry({ status: "FAILED" }, true)).toBe(true)
    expect(canRetry({ status: "FAILED" }, false)).toBe(false)
    for (const status of ["SENT", "PENDING", "ERROR"]) expect(canRetry({ status }, true)).toBe(false)
  })
  it("shows where it went and why it failed", () => {
    expect(detailLine({ to: "a@b.co", status: "SENT", lastError: null })).toBe("To a@b.co")
    expect(detailLine({ to: "a@b.co", status: "FAILED", lastError: "Mailbox full" })).toBe("To a@b.co · Mailbox full")
    expect(detailLine({ to: "", status: "ERROR", lastError: null })).toBe("No address")
  })
  it("counts the emails that need attention", () => {
    expect(problemCount([{ status: "SENT" }, { status: "FAILED" }, { status: "PENDING" }, { status: "FAILED" }])).toBe(2)
  })
  it("treats a bounce as a failure, whatever the send said", () => {
    const b = { status: "SENT", attempts: 1, bouncedAt: "2026-11-20T09:00:00Z", to: "a@b.co", lastError: null, bounceReason: "550 no such user" }
    expect(statusLabel(b)).toBe("Bounced")
    expect(itemTone(b)).toBe("bad")
    expect(itemTone({ status: "SENT" })).toBe("ok")
    expect(detailLine(b)).toBe("To a@b.co · 550 no such user")
    expect(detailLine({ ...b, bounceReason: null })).toMatch(/could not receive/)
    expect(problemCount([b, { status: "SENT" }, { status: "FAILED" }])).toBe(2)
  })
  it("offers to report a bounce only on a sent email, and to allow the address again only after one", () => {
    expect(canReportBounce({ status: "SENT" }, true)).toBe(true)
    expect(canReportBounce({ status: "SENT" }, false)).toBe(false)
    expect(canReportBounce({ status: "FAILED" }, true)).toBe(false)
    expect(canReportBounce({ status: "SENT", bouncedAt: "x" }, true)).toBe(false)
    expect(canAllowAgain({ bouncedAt: "x" }, true)).toBe(true)
    expect(canAllowAgain({ bouncedAt: null }, true)).toBe(false)
    expect(canAllowAgain({ bouncedAt: "x" }, false)).toBe(false)
  })
})
