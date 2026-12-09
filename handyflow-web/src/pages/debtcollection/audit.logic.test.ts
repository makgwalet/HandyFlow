import { describe, it, expect } from "vitest"
import { eventLabel, actorLabel, newestFirst, filterEvents, type AuditEvent } from "./audit.logic"

const ev = (o: Partial<AuditEvent> = {}): AuditEvent => ({ id: "1", eventType: "STATUS_CHANGED", detail: "OPEN → CONTACTED", actorUserName: "Thandi", createdAt: "2026-12-01T08:00:00Z", ...o })

describe("audit logic", () => {
  it("labels known types and turns unknown ones into words", () => {
    expect(eventLabel("PAYMENT_REVERSED")).toBe("Payment reversed")
    expect(eventLabel("SOMETHING_NEW")).toBe("Something new")
  })
  it("labels notice, handover and promise events by where they came from", () => {
    expect(eventLabel("RECORDED", "NOTICE")).toBe("Notice recorded")
    expect(eventLabel("CANCELLED", "HANDOVER")).toBe("Handover cancelled")
    expect(eventLabel("CANCELLED", "PROMISE")).toBe("Promise cancelled")
    expect(eventLabel("RECORDED", "PROMISE")).toBe("Recorded")
    expect(eventLabel("STATUS_CHANGED", "CASE")).toBe("Status changed")
  })
  it("shows System when nobody is recorded", () => {
    expect(actorLabel(ev({ actorUserName: null }))).toBe("System")
    expect(actorLabel(ev({ actorUserName: "  " }))).toBe("System")
    expect(actorLabel(ev())).toBe("Thandi")
  })
  it("sorts newest first and keeps server order for equal times", () => {
    const out = newestFirst([ev({ id: "a", createdAt: "2026-12-01T08:00:00Z" }), ev({ id: "b", createdAt: "2026-12-03T08:00:00Z" }), ev({ id: "c", createdAt: "2026-12-03T08:00:00Z" })])
    expect(out.map(e => e.id)).toEqual(["b", "c", "a"])
  })
  it("filters by label, detail or person", () => {
    const list = [ev({ id: "a" }), ev({ id: "b", eventType: "FEE_CHARGED", detail: "R50 under LOD", actorUserName: "Sam" })]
    expect(filterEvents(list, "fee").map(e => e.id)).toEqual(["b"])
    expect(filterEvents(list, "contacted").map(e => e.id)).toEqual(["a"])
    expect(filterEvents(list, "SAM").map(e => e.id)).toEqual(["b"])
    expect(filterEvents(list, "  ")).toHaveLength(2)
  })
})
