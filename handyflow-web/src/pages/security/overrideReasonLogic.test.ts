import { describe, expect, it } from "vitest"
import { readFileSync } from "node:fs"
import { join } from "node:path"
import { actionNeedsOverrideReason, overrideReasonHint, overrideReasonOk, OVERRIDE_REASON_MIN } from "./overrideReasonLogic"

describe("the reason for an attendance override", () => {
  it("needs the same minimum the server enforces, counted after trimming", () => {
    expect(OVERRIDE_REASON_MIN).toBe(10)
    expect(overrideReasonOk("")).toBe(false)
    expect(overrideReasonOk("sick")).toBe(false)
    expect(overrideReasonOk("   123456789   ")).toBe(false)
    expect(overrideReasonOk("1234567890")).toBe(true)
  })

  it("tells the person how far they are, and goes quiet when it is enough", () => {
    expect(overrideReasonHint("sick")).toBe("At least 10 characters, so it can be understood later (4 so far).")
    expect(overrideReasonHint("Guard called in sick")).toBeNull()
  })

  it("applies to the two shift overrides and not to pulling a guard", () => {
    expect(actionNeedsOverrideReason("dismiss-no-show")).toBe(true)
    expect(actionNeedsOverrideReason("close-overtime")).toBe(true)
    expect(actionNeedsOverrideReason("pull")).toBe(false)
    expect(actionNeedsOverrideReason("cancel")).toBe(false)
  })
})

describe("the screens that ask for the reason", () => {
  const read = (name: string) => readFileSync(join(__dirname, name), "utf8")

  it("hold the button back until the reason is long enough", () => {
    expect(read("DeviceSessionsTab.tsx")).toContain("disabled={!overrideReasonOk(reason)}")
    expect(read("ShiftsTab.tsx")).toContain("disabled={interruptMut.isPending || !interruptReasonOk}")
    expect(read("ShiftsTab.tsx")).toContain("actionNeedsOverrideReason(interrupting.action) ? overrideReasonOk(interruptReason)")
  })

  it("no longer accept any non-blank text on the force-close screen", () => {
    expect(read("DeviceSessionsTab.tsx")).not.toContain("disabled={!reason.trim()}")
  })
})
