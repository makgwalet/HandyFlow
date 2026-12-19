import { describe, expect, it } from "vitest"
import { channelLabel, followUpNote, looksLikeIdNumber, noteProblem, noteRequest, openFollowUpsNote } from "./profile.logic"

const today = "2026-12-19"
const ok = { occurredOn: "2026-12-18", channel: "CALL", summary: "Asked about the renewal", followUpOn: "" }

describe("identity numbers in a note", () => {
  it("spots 13 digits whatever the spacing", () => {
    expect(looksLikeIdNumber("id 8001015009087 given")).toBe(true)
    expect(looksLikeIdNumber("800101 5009 087")).toBe(true)
    expect(looksLikeIdNumber("800101-5009-087")).toBe(true)
  })
  it("leaves shorter numbers alone", () => {
    expect(looksLikeIdNumber("policy 123456789012 renewed")).toBe(false)
    expect(looksLikeIdNumber("1234567 then words 123456")).toBe(false)
  })
})

describe("checking a note", () => {
  it("accepts a good note", () => expect(noteProblem(ok, today)).toBeNull())
  it("accepts a note dated today with a follow-up the same day", () => expect(noteProblem({ ...ok, occurredOn: today, followUpOn: today }, today)).toBeNull())
  it("needs a date that is not in the future", () => {
    expect(noteProblem({ ...ok, occurredOn: "" }, today)).toBe("Enter the date of the contact")
    expect(noteProblem({ ...ok, occurredOn: "2026-12-20" }, today)).toBe("The date of the contact cannot be in the future")
  })
  it("needs a known channel", () => expect(noteProblem({ ...ok, channel: "FAX" }, today)).toBe("Choose how you were in touch"))
  it("needs a real note, not too long", () => {
    expect(noteProblem({ ...ok, summary: " ok " }, today)).toBe("Write a short note about what was discussed")
    expect(noteProblem({ ...ok, summary: "x".repeat(1001) }, today)).toBe("The note is too long")
    expect(noteProblem({ ...ok, summary: "x".repeat(1000) }, today)).toBeNull()
  })
  it("refuses an identity number", () => expect(noteProblem({ ...ok, summary: "ID 8001015009087" }, today)).toBe("Do not put identity numbers in a note"))
  it("refuses a follow-up before the contact", () => expect(noteProblem({ ...ok, followUpOn: "2026-12-17" }, today)).toBe("The follow-up date cannot be before the contact"))
  it("sends a trimmed note and no follow-up as null", () => expect(noteRequest({ ...ok, summary: "  hello there  " })).toEqual({ occurredOn: "2026-12-18", channel: "CALL", summary: "hello there", followUpOn: null }))
})

describe("follow-up wording", () => {
  it("says nothing without a follow-up", () => expect(followUpNote(null, false, today)).toBeNull())
  it("says done once done, even if the date has passed", () => expect(followUpNote("2026-12-01", true, today)).toEqual({ text: "Follow-up done", tone: "success" }))
  it("flags overdue, today and later", () => {
    expect(followUpNote("2026-12-18", false, today)?.tone).toBe("danger")
    expect(followUpNote("2026-12-19", false, today)).toEqual({ text: "Follow-up due today", tone: "warning" })
    expect(followUpNote("2026-12-25", false, today)).toEqual({ text: "Follow up on 2026-12-25", tone: "neutral" })
  })
  it("counts open follow-ups", () => {
    expect(openFollowUpsNote(0)).toBe("")
    expect(openFollowUpsNote(1)).toBe("1 follow-up is still open")
    expect(openFollowUpsNote(4)).toBe("4 follow-ups are still open")
  })
  it("labels channels", () => expect(channelLabel("WHATSAPP")).toBe("WhatsApp"))
})
