import { describe, expect, it } from "vitest"
import { canCloseMessage, deliveryLine, emptyMessageForm, messageFormError, messageRequest, unreadOf } from "./messages.logic"

const ok = { ...emptyMessageForm(), callerName: "Thandi", callerPhone: "082 555 1234", body: "Please call me back." }

describe("taking a message", () => {
  it("accepts a name, a phone number and some text", () => {
    expect(messageFormError(ok)).toBeNull()
    expect(messageFormError({ ...ok, callerPhone: "", callerEmail: "t@example.com" })).toBeNull()
  })
  it("says what is missing, in the server's words", () => {
    expect(messageFormError({ ...ok, callerName: " " })).toMatch(/name/)
    expect(messageFormError({ ...ok, callerPhone: "", callerEmail: "" })).toMatch(/phone number or an email/)
    expect(messageFormError({ ...ok, callerPhone: "12345" })).toMatch(/too short/)
    expect(messageFormError({ ...ok, callerPhone: "", callerEmail: "nope" })).toMatch(/email/)
    expect(messageFormError({ ...ok, body: "  " })).toMatch(/Write the message/)
    expect(messageFormError({ ...ok, body: "x".repeat(4001) })).toMatch(/too long/)
    expect(messageFormError({ ...ok, body: "x".repeat(4000) })).toBeNull()
  })
  it("sends blank phone or email as null and urgency as a word", () => {
    expect(messageRequest({ ...ok, callerPhone: " ", callerEmail: "t@example.com", urgent: true })).toEqual({
      callerName: "Thandi", callerPhone: null, callerEmail: "t@example.com", body: "Please call me back.", urgency: "URGENT",
    })
    expect(messageRequest(ok).urgency).toBe("NORMAL")
  })
})

describe("where a message has got to", () => {
  const fmt = (iso: string) => iso.slice(0, 10)
  it("tells staff when nothing could be emailed", () => {
    expect(deliveryLine({ status: "NEW", emailedAt: null, readAt: null, readBy: null, closedByName: null }, fmt)).toMatch(/no contact email/)
  })
  it("shows emailed, read and closed", () => {
    expect(deliveryLine({ status: "NEW", emailedAt: "2026-12-14T08:00:00Z", readAt: null, readBy: null, closedByName: null }, fmt)).toBe("Emailed 2026-12-14, not read yet")
    expect(deliveryLine({ status: "READ", emailedAt: "x", readAt: "2026-12-14T09:00:00Z", readBy: "lerato@glow.co.za", closedByName: null }, fmt)).toBe("Read by lerato@glow.co.za on 2026-12-14")
    expect(deliveryLine({ status: "CLOSED", emailedAt: "x", readAt: null, readBy: null, closedByName: "Sam" }, fmt)).toBe("Closed by Sam")
  })
  it("closes only open messages and counts unread", () => {
    expect(canCloseMessage({ status: "NEW" })).toBe(true)
    expect(canCloseMessage({ status: "READ" })).toBe(true)
    expect(canCloseMessage({ status: "CLOSED" })).toBe(false)
    expect(unreadOf([{ status: "NEW" }, { status: "READ" }, { status: "NEW" }, { status: "CLOSED" }])).toBe(2)
  })
})
