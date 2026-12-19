import { describe, expect, it } from "vitest"
import { actionLabel, actorLabel } from "./history.logic"

describe("history wording", () => {
  it("labels known actions", () => {
    expect(actionLabel("QUOTE_CREATED")).toBe("Quote created")
    expect(actionLabel("PAYMENT_RECORDED")).toBe("Payment recorded")
    expect(actionLabel("RENEWED_AS")).toBe("Renewed as a new term")
    expect(actionLabel("UPDATED")).toBe("Details changed")
  })
  it("shows an unknown action as plain words, not blank", () => expect(actionLabel("SOMETHING_NEW")).toBe("Something new"))
  it("names the system when no person did it", () => {
    expect(actorLabel(null)).toBe("The system")
    expect(actorLabel("  ")).toBe("The system")
    expect(actorLabel("Thandi Nkosi")).toBe("Thandi Nkosi")
  })
})
