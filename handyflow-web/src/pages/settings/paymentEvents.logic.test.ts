import { describe, it, expect } from "vitest"
import { APPLY_NOTE, canApplyEvent, BODY, EMPTY_FORM, canApprove, canRevoke, endpointState, TIMESTAMPED, canChange, closeProblem, endpointBody, endpointProblem, eventsUrl, handlingLabel, handlingTone, isOpen, schemeLabel, receivePath, INTAKE_NOTE, matchSummaryText, matchText, handlingTone as tone, MATCH_NOTE, QUEUE_VIEWS, mappingForm, mappingProblem, mappingBody, proposalTone, type EndpointForm } from "./paymentEvents.logic"

const ok = (o: Partial<EndpointForm> = {}): EndpointForm => ({ ...EMPTY_FORM, provider: "PAYFAST", label: "Live", signatureHeader: "X-Signature", eventIdPath: "data.id", ...o })

describe("endpoint form", () => {
  it("accepts a good form, with or without the optional fields", () => {
    expect(endpointProblem(ok())).toBeNull()
    expect(endpointProblem(ok({ typePath: "type", referencePath: "data.reference" }))).toBeNull()
    expect(endpointProblem(ok({ scheme: TIMESTAMPED, timestampHeader: "X-Time" }))).toBeNull()
    expect(endpointProblem(ok({ label: "x".repeat(100) }))).toBeNull()
  })
  it("checks every field", () => {
    expect(endpointProblem(ok({ provider: "payfast" }))).toMatch(/provider code/)
    expect(endpointProblem(ok({ provider: "" }))).toMatch(/provider code/)
    expect(endpointProblem(ok({ label: "  " }))).toMatch(/name/)
    expect(endpointProblem(ok({ label: "x".repeat(101) }))).toMatch(/name/)
    expect(endpointProblem(ok({ signatureHeader: "X Sig" }))).toMatch(/signature/)
    expect(endpointProblem(ok({ signatureHeader: "" }))).toMatch(/signature/)
    expect(endpointProblem(ok({ scheme: TIMESTAMPED, timestampHeader: "" }))).toMatch(/header that carries the time/)
    expect(endpointProblem(ok({ scheme: TIMESTAMPED, timestampHeader: "x-signature" }))).toMatch(/must be different/)
    expect(endpointProblem(ok({ eventIdPath: "" }))).toMatch(/event ID/)
    expect(endpointProblem(ok({ eventIdPath: "a..b" }))).toMatch(/event ID/)
    expect(endpointProblem(ok({ eventIdPath: "a.b.c.d.e.f.g" }))).toMatch(/event ID/)
    expect(endpointProblem(ok({ typePath: "t[0]" }))).toMatch(/event type/)
    expect(endpointProblem(ok({ referencePath: "a b" }))).toMatch(/payment reference/)
  })
  it("sends trimmed values, no time header for a body-only scheme, and nulls for blanks", () => {
    expect(endpointBody(ok({ provider: " PAYFAST ", label: " Live ", signatureHeader: " X-Signature ", timestampHeader: "X-Time" }))).toEqual({
      provider: "PAYFAST", label: "Live", scheme: BODY, signatureHeader: "X-Signature", timestampHeader: null, eventIdPath: "data.id", typePath: null, referencePath: null })
    expect(endpointBody(ok({ scheme: TIMESTAMPED, timestampHeader: " X-Time ", typePath: " type ", referencePath: "ref" }))).toEqual({
      provider: "PAYFAST", label: "Live", scheme: TIMESTAMPED, signatureHeader: "X-Signature", timestampHeader: "X-Time", eventIdPath: "data.id", typePath: "type", referencePath: "ref" })
  })
})

describe("words and states", () => {
  it("labels schemes and handling", () => {
    expect(schemeLabel(BODY)).toBe("Signed body"); expect(schemeLabel(TIMESTAMPED)).toBe("Signed with a time"); expect(schemeLabel("X")).toBe("X")
    expect(handlingLabel("DONE")).toBe("Handled by hand"); expect(handlingLabel("CONTRADICTORY")).toBe("Contradicts an earlier copy"); expect(handlingLabel("NEW_THING")).toBe("new_thing")
    expect(handlingTone("FAILED")).toBe("bad"); expect(handlingTone("UNMATCHED")).toBe("warn"); expect(handlingTone("DONE")).toBe("ok"); expect(handlingTone("zzz")).toBe("muted")
  })
  it("knows what can still change", () => {
    expect(canChange({ status: "ACTIVE" })).toBe(true); expect(canChange({ status: "REVOKED" })).toBe(false)
    expect(canChange({ status: "PENDING_APPROVAL" })).toBe(false); expect(canChange({ status: "ACTIVE", newSecretWaiting: true })).toBe(false)
    expect(canRevoke({ status: "PENDING_APPROVAL" })).toBe(true); expect(canRevoke({ status: "ACTIVE" })).toBe(true); expect(canRevoke({ status: "REVOKED" })).toBe(false)
    expect(canApprove({ status: "PENDING_APPROVAL" })).toBe(true); expect(canApprove({ status: "ACTIVE", newSecretWaiting: true })).toBe(true)
    expect(canApprove({ status: "ACTIVE" })).toBe(false); expect(canApprove({ status: "REVOKED", newSecretWaiting: true })).toBe(false)
    expect(endpointState({ status: "PENDING_APPROVAL" })).toEqual({ label: "Waiting for a second person", tone: "warn" })
    expect(endpointState({ status: "ACTIVE", newSecretWaiting: true }).label).toBe("Active · new secret waiting for a second person")
    expect(endpointState({ status: "ACTIVE" })).toEqual({ label: "Active", tone: "ok" }); expect(endpointState({ status: "REVOKED" }).tone).toBe("muted")
    expect(isOpen("FAILED")).toBe(true); expect(isOpen("RECEIVED")).toBe(true); expect(isOpen("DONE")).toBe(false); expect(isOpen("IGNORED")).toBe(false)
  })
  it("asks the server for the chosen view", () => {
    expect(eventsUrl("")).toBe("/api/v1/platform/payment-events/events")
    expect(eventsUrl("DONE")).toBe("/api/v1/platform/payment-events/events?handling=DONE")
  })
})

describe("closing an event", () => {
  const note = "Matched to invoice by hand"
  it("needs an open event, an outcome and a note", () => {
    expect(closeProblem("UNMATCHED", "DONE", note)).toBeNull()
    expect(closeProblem("CONTRADICTORY", "IGNORED", note)).toBeNull()
    expect(closeProblem("DONE", "DONE", note)).toMatch(/already been closed/)
    expect(closeProblem("IGNORED", "DONE", note)).toMatch(/already been closed/)
    expect(closeProblem("FAILED", "", note)).toMatch(/Choose how/)
    expect(closeProblem("FAILED", "RECEIVED", note)).toMatch(/Choose how/)
    expect(closeProblem("FAILED", "DONE", "123456789")).toMatch(/at least 10/)
    expect(closeProblem("FAILED", "DONE", "1234567890")).toBeNull()
    expect(closeProblem("FAILED", "DONE", "   short   ")).toMatch(/at least 10/)
    expect(closeProblem("FAILED", "DONE", "x".repeat(500))).toBeNull()
    expect(closeProblem("FAILED", "DONE", "x".repeat(501))).toMatch(/at most 500/)
    expect(closeProblem("FAILED", "DONE", "card 4111111111111 seen")).toMatch(/Do not type/)
    expect(closeProblem("FAILED", "DONE", "ref 123456789012 only")).toBeNull()
  })
})

describe("where the screen is placed and how secrets are dropped", () => {
  it("is in Settings, only for people who hold the manage right", async () => {
    const { readFileSync } = await import("node:fs")
    expect(readFileSync("src/pages/settings/SettingsPage.tsx", "utf8")).toContain('PAYMENT_EVENTS: lazyPage(() => import("./PaymentEventsSection"), "default")')
    // The server leaves the card out for everybody else.
    expect(readFileSync("../platform/src/main/java/za/co/handyflow/platform/identity/application/internal/CompanySettings.java", "utf8")).toMatch(/"PAYMENT_EVENTS", Set\.of\("PAYMENT_EVENTS_MANAGE"\)/)
  })
  it("forgets the token and secret when their window is closed", async () => {
    const { readFileSync } = await import("node:fs")
    const src = readFileSync("src/pages/settings/PaymentEventsSection.tsx", "utf8")
    expect(src).toContain("onClick={() => { setSecret(null); create.reset(); rotate.reset() }}")
  })
})

describe("the address and the note", () => {
  it("builds the public address from the token", () => {
    expect(receivePath("hfpe_abc")).toBe("/api/v1/public/payment-events/hfpe_abc")
  })
  it("says the receiver is off until the platform owner switches it on, and that nothing is paid or posted", () => {
    expect(INTAKE_NOTE).toContain("switched the receiver on")
    expect(INTAKE_NOTE).toContain("every call is refused")
    expect(INTAKE_NOTE).toContain("Nothing here pays, refunds or posts anything")
    expect(INTAKE_NOTE).not.toContain("not open")
  })
})

describe("matching", () => {
  it("reads a summary in plain words", () => {
    expect(matchSummaryText({ matched: 0, unmatched: 0, retry: 0, failed: 0 })).toBe("No new events to match.")
    expect(matchSummaryText({ matched: 2, unmatched: 1, retry: 0, failed: 0 })).toBe("2 matched, 1 not matched.")
    expect(matchSummaryText({ matched: 0, unmatched: 0, retry: 3, failed: 1 })).toBe("0 matched, 0 not matched, 3 to try again, 1 failed.")
  })
  it("says who owns a matched event, or why it was not matched", () => {
    expect(matchText({ matchedModule: "EVENTS", matchNote: "x" })).toBe("matched to EVENTS")
    expect(matchText({ matchedModule: null, matchNote: "No module recognised the payment reference." })).toBe("No module recognised the payment reference.")
    expect(matchText({})).toBe("")
  })
  it("labels the new state and says matching acts on nothing", () => {
    expect(handlingLabel("MATCHED")).toBe("Matched")
    expect(tone("MATCHED")).toBe("ok")
    expect(QUEUE_VIEWS.map(v => v.value)).toContain("MATCHED")
    expect(MATCH_NOTE).toContain("does not pay, refund, change a booking or post anything")
    expect(MATCH_NOTE).toContain("Event ticket payments are recognised by the provider reference")
  })
})

describe("field mapping", () => {
  const f = (o: any = {}) => ({ ...mappingForm({}), ...o })
  it("starts empty and reads an endpoint", () => {
    expect(mappingForm({})).toEqual({ statusPath: "", amountPath: "", amountInCents: false, paidValues: "", failedValues: "", refundValues: "" })
    expect(mappingForm({ statusPath: "a.b", amountInCents: true, paidValues: "PAID" }).amountInCents).toBe(true)
  })
  it("needs a paid word with a status field, and a status field with words", () => {
    expect(mappingProblem(f())).toBeNull()
    expect(mappingProblem(f({ statusPath: "data.status" }))).toBe("Say which status word means paid.")
    expect(mappingProblem(f({ failedValues: "FAILED" }))).toBe("Give the status field the words belong to.")
    expect(mappingProblem(f({ statusPath: "data.status", paidValues: "PAID" }))).toBeNull()
  })
  it("trims what it sends", () => {
    expect(mappingBody(f({ statusPath: " a.b ", amountPath: " a.c ", failedValues: " F ", refundValues: " R ", paidValues: " PAID " }))).toEqual({ statusPath: "a.b", amountPath: "a.c", amountInCents: false, paidValues: "PAID", failedValues: "F", refundValues: "R" })
  })
  it("colours proposals by what they mean", () => {
    expect(proposalTone("PAID")).toBe("ok"); expect(proposalTone("REVIEW")).toBe("warn"); expect(proposalTone("REFUND")).toBe("warn")
    expect(proposalTone("FAILED")).toBe("bad"); expect(proposalTone("NONE")).toBe("muted"); expect(proposalTone("UNCLEAR")).toBe("muted")
  })
})

describe("applying a matched notification", () => {
  const paid = { kind: "PAID", text: "R150.00 received, as due.", amount: 150 }
  it("is offered only to someone with the right, for a matched event whose proposal is to mark paid", () => {
    expect(canApplyEvent({ handling: "MATCHED" }, paid, true)).toBe(true)
    expect(canApplyEvent({ handling: "MATCHED" }, paid, false)).toBe(false)
    expect(canApplyEvent({ handling: "RECEIVED" }, paid, true)).toBe(false)
    expect(canApplyEvent({ handling: "DONE" }, paid, true)).toBe(false)
    expect(canApplyEvent({ handling: "MATCHED" }, null, true)).toBe(false)
    expect(canApplyEvent({ handling: "MATCHED" }, undefined, true)).toBe(false)
    for (const kind of ["REFUND", "FAILED", "REVIEW", "NONE", "UNCLEAR"]) expect(canApplyEvent({ handling: "MATCHED" }, { kind, text: "x" }, true)).toBe(false)
  })
  it("says what applying does and what it never does", () => {
    expect(APPLY_NOTE).toMatch(/marks the waiting ticket payment as paid, once/)
    expect(APPLY_NOTE).toMatch(/provider is asked first/)
    expect(APPLY_NOTE).toMatch(/refund or reversal is never applied here/)
  })
})
