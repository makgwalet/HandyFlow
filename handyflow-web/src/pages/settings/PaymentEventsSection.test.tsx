import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(); const post = vi.fn(); const put = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: any[]) => get(...a), post: (...a: any[]) => post(...a), put: (...a: any[]) => put(...a) } }))
const perms: Record<string, boolean> = {}
vi.mock("../../hooks/usePermission", () => ({ usePermission: (p: string) => !!perms[p] }))
import PaymentEventsSection from "./PaymentEventsSection"

const ep = (o: any = {}) => ({ id: "e1", provider: "PAYFAST", label: "Live", tokenPrefix: "hfpe_abcdefg", scheme: "HMAC_SHA256_BODY", signatureHeader: "X-Signature", timestampHeader: null,
  eventIdPath: "data.id", status: "ACTIVE", lastReceivedAt: null, rejectedCount: 0, lastRejectedAt: null, ...o })
const ev = (o: any = {}) => ({ id: "v1", endpointId: "e1", provider: "PAYFAST", providerEventId: "evt_1", eventType: "payment.completed", paymentReference: "INV-42", bodySha256: "a".repeat(64),
  receivedAt: "2026-12-25T08:00:00Z", handling: "CONTRADICTORY", conflictCount: 1, ...o })
let endpoints: any[] = [], events: any[] = [], detail: any = null
beforeEach(() => {
  get.mockReset(); post.mockReset(); put.mockReset(); endpoints = [ep()]; events = [ev()]
  detail = { event: ev(), redactedBody: '{"id":"evt_1","card":"[masked]"}', lastConflictSha256: "b".repeat(64) }
  for (const k of Object.keys(perms)) delete perms[k]; perms.PAYMENT_EVENTS_MANAGE = true
  get.mockImplementation(async (u: string) => {
    if (u.endsWith("/endpoints")) return { data: { data: endpoints } }
    if (u.includes("/events/")) return { data: { data: detail } }
    return { data: { data: events } }
  })
})
afterEach(cleanup)
const show = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><PaymentEventsSection /></QueryClientProvider>)
const fill = (label: string, v: string) => fireEvent.change(screen.getByLabelText(label), { target: { value: v } })

describe("payment notifications screen", () => {
  it("shows nothing and asks for nothing without the right", () => {
    delete perms.PAYMENT_EVENTS_MANAGE; const { container } = show()
    expect(container.textContent).toBe(""); expect(get).not.toHaveBeenCalled()
  })
  it("says plainly that the receiver is off until the platform owner switches it on", async () => {
    show(); expect(await screen.findByText(/only when the platform owner has switched the receiver on/)).toBeTruthy()
  })
  it("lists endpoints with their settings and counts, never a token or secret", async () => {
    endpoints = [ep({ rejectedCount: 3, lastRejectedAt: "2026-12-25T08:00:00Z", lastReceivedAt: "2026-12-25T07:00:00Z" }), ep({ id: "e2", label: "Old", status: "REVOKED", tokenPrefix: "hfpe_zzzzzzz" })]
    const { container } = show()
    expect(await screen.findByText("Live")).toBeTruthy()
    expect(screen.getByText("hfpe_abcdefg")).toBeTruthy()
    expect(screen.getByText("Active")).toBeTruthy(); expect(screen.getByText("Revoked")).toBeTruthy()
    expect(screen.getByText(/Refused calls: 3 \(last/)).toBeTruthy()
    expect(screen.getByText(/Last received: never/)).toBeTruthy()
    expect(screen.getAllByText(/Signed body · signature in X-Signature · event ID at data.id/).length).toBe(2)
    expect(screen.getByRole("button", { name: "Replace the secret of Live" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Replace the secret of Old" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Revoke Old" })).toBeNull()
    expect(container.textContent).not.toMatch(/hfps_/)
  })
  it("says so when there are none, and when they cannot be loaded", async () => {
    endpoints = []; events = []; show()
    expect(await screen.findByText("No endpoints yet.")).toBeTruthy(); expect(await screen.findByText("Nothing needs a person.")).toBeTruthy()
    cleanup(); get.mockReset(); get.mockRejectedValue(new Error("x")); show()
    expect(await screen.findByText(/endpoints could not be loaded/)).toBeTruthy(); expect(await screen.findByText(/events could not be loaded/)).toBeTruthy()
  })
  it("adds an endpoint: checks first, posts the body, shows the token and secret once and drops them on close", async () => {
    post.mockResolvedValue({ data: { data: { endpoint: ep({ id: "e9", label: "New" }), callbackToken: "hfpe_TOKENTOKENTOKEN", signingSecret: "hfps_SECRETSECRET" } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Add an endpoint" }))
    const add = screen.getByRole("button", { name: "Add the endpoint" }) as HTMLButtonElement
    expect(add.disabled).toBe(true); expect(screen.getByText(/provider code must be capital/)).toBeTruthy()
    expect(screen.queryByLabelText("Header that carries the time")).toBeNull()
    fill("Provider code (capitals, like PAYFAST)", "payfast"); expect((screen.getByLabelText("Provider code (capitals, like PAYFAST)") as HTMLInputElement).value).toBe("PAYFAST")
    fill("Name", "New"); fill("Header that carries the signature", "X-Sig"); fill("Field with the provider's event ID (like data.id)", "id")
    expect(add.disabled).toBe(false)
    fill("How the provider signs its calls", "HMAC_SHA256_TIMESTAMPED"); expect(add.disabled).toBe(true)
    fill("Header that carries the time", "X-Time"); expect(add.disabled).toBe(false)
    fireEvent.click(add)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/endpoints", {
      provider: "PAYFAST", label: "New", scheme: "HMAC_SHA256_TIMESTAMPED", signatureHeader: "X-Sig", timestampHeader: "X-Time", eventIdPath: "id", typePath: null, referencePath: null }))
    expect((await screen.findByLabelText("Token") as HTMLInputElement).value).toBe("hfpe_TOKENTOKENTOKEN")
    expect((screen.getByLabelText(/Address to give the provider/) as HTMLInputElement).value).toBe("/api/v1/public/payment-events/hfpe_TOKENTOKENTOKEN")
    expect(screen.queryByRole("dialog", { name: "Add an endpoint" })).toBeNull()
    expect((screen.getByLabelText("Signing secret") as HTMLInputElement).value).toBe("hfps_SECRETSECRET")
    expect(screen.getByText(/They are not shown again/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "I have copied them" }))
    expect(screen.queryByLabelText("Signing secret")).toBeNull(); expect(document.body.textContent).not.toMatch(/hfps_SECRETSECRET|hfpe_TOKENTOKEN/)
  })
  it("shows the server's refusal when adding", async () => {
    post.mockRejectedValue({ response: { data: { message: "A company can have at most 20 active endpoints. Revoke one first." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Add an endpoint" }))
    fill("Provider code (capitals, like PAYFAST)", "PAYFAST"); fill("Name", "N"); fill("Header that carries the signature", "X-Sig"); fill("Field with the provider's event ID (like data.id)", "id")
    fireEvent.click(screen.getByRole("button", { name: "Add the endpoint" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/at most 20/)
  })
  it("asks for a new secret after a warning and shows only the new secret, no token, saying it does not work yet", async () => {
    post.mockResolvedValue({ data: { data: { endpoint: ep(), callbackToken: null, signingSecret: "hfps_NEWNEW" } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Replace the secret of Live" }))
    expect(screen.getByText(/works only after a second person approves it/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Ask for a new secret" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/endpoints/e1/rotate-secret"))
    expect((await screen.findByLabelText("Signing secret") as HTMLInputElement).value).toBe("hfps_NEWNEW")
    expect(screen.queryByLabelText("Token")).toBeNull()
    expect(screen.queryByLabelText(/Address to give the provider/)).toBeNull()
    expect(screen.getByText(/a second person must approve it first/)).toBeTruthy()
  })
  it("shows what waits for a second person, and offers Approve only to someone who may approve", async () => {
    endpoints = [ep({ status: "PENDING_APPROVAL" }), ep({ id: "e2", label: "Busy", newSecretWaiting: true }), ep({ id: "e3", label: "Plain" }), ep({ id: "e4", label: "Gone", status: "REVOKED" })]
    show(); await screen.findByText("Busy")
    expect(screen.getByText("Waiting for a second person")).toBeTruthy()
    expect((screen.getByText("Waiting for a second person") as HTMLElement).style.color).toBe("var(--hf-warning-text)")
    expect((screen.getByText("Active") as HTMLElement).style.color).toBe("var(--hf-success-text-strong)")
    expect(screen.getByText("Active · new secret waiting for a second person")).toBeTruthy()
    expect(screen.queryByRole("button", { name: /^Approve/ })).toBeNull()
    // a pending endpoint can be revoked but not given a new secret; one with a secret waiting cannot ask again
    expect(screen.getByRole("button", { name: "Revoke Live" })).toBeTruthy(); expect(screen.queryByRole("button", { name: "Replace the secret of Live" })).toBeNull()
    expect(screen.getByRole("button", { name: "Revoke Busy" })).toBeTruthy(); expect(screen.queryByRole("button", { name: "Replace the secret of Busy" })).toBeNull()
    expect(screen.getByRole("button", { name: "Replace the secret of Plain" })).toBeTruthy()
    cleanup(); perms.PAYMENT_EVENTS_APPROVE = true; post.mockResolvedValue({ data: {} }); show()
    expect(await screen.findByRole("button", { name: "Approve Live" })).toBeTruthy(); expect(screen.getByRole("button", { name: "Approve Busy" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Approve Plain" })).toBeNull(); expect(screen.queryByRole("button", { name: "Approve Gone" })).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: "Approve Live" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/endpoints/e1/approve"))
  })
  it("shows the server's refusal when the same person tries to approve", async () => {
    endpoints = [ep({ status: "PENDING_APPROVAL" })]; perms.PAYMENT_EVENTS_APPROVE = true
    post.mockRejectedValue({ response: { data: { message: "A second person must approve this; you asked for it." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Approve Live" }))
    expect((await screen.findByRole("alert")).textContent).toMatch(/second person must approve this/)
  })
  it("revokes an endpoint after a warning, and Cancel changes nothing", async () => {
    post.mockResolvedValue({ data: {} })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Revoke Live" }))
    fireEvent.click(screen.getByRole("button", { name: "Cancel" })); expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "Revoke Live" }))
    expect(screen.getByText(/stops working at once/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Revoke the endpoint" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/endpoints/e1/revoke"))
  })
  it("lists events that need a person by default, and the chosen view when changed", async () => {
    show(); expect(await screen.findByText("evt_1")).toBeTruthy()
    expect(screen.getByText("Contradicts an earlier copy")).toBeTruthy(); expect(screen.getByText(/ref INV-42/)).toBeTruthy(); expect(screen.getByText(/1 contradicting/)).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/platform/payment-events/events")
    fireEvent.change(screen.getByLabelText("Show"), { target: { value: "DONE" } })
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/platform/payment-events/events?handling=DONE"))
  })
  it("opens an event to see the redacted body and closes it with a note", async () => {
    post.mockResolvedValue({ data: {} })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    expect((await screen.findByLabelText("Received body")).textContent).toBe('{"id":"evt_1","card":"[masked]"}')
    expect(screen.getByText(/later copy with the same event ID had different contents/)).toBeTruthy()
    const close = screen.getByRole("button", { name: "Close the event" }) as HTMLButtonElement
    expect(close.disabled).toBe(true); expect(close.title).toMatch(/Choose how/)
    fill("How it was dealt with", "DONE"); expect(close.title).toMatch(/at least 10/)
    fill("What was done", "  Matched to invoice 42 by hand  "); expect(close.disabled).toBe(false)
    fireEvent.click(close)
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/events/v1/resolve", { outcome: "DONE", note: "Matched to invoice 42 by hand" }))
  })
  it("closes the open event window when another view is chosen", async () => {
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" })); await screen.findByLabelText("Received body")
    fireEvent.change(screen.getByLabelText("Show"), { target: { value: "RECEIVED" } })
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Payment event" })).toBeNull())
  })
  it("offers no closing form for an event that is already closed", async () => {
    detail = { event: ev({ handling: "DONE", handledAt: "2026-12-25T09:00:00Z", handledNote: "Done by hand" }), redactedBody: "{}", lastConflictSha256: null }
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    await screen.findByLabelText("Received body")
    expect(screen.queryByRole("button", { name: "Close the event" })).toBeNull(); expect(screen.getByText(/Done by hand/)).toBeTruthy()
    expect(screen.queryByText(/later copy with the same event ID/)).toBeNull()
  })
  it("shows the server's refusal when closing", async () => {
    post.mockRejectedValue({ response: { data: { message: "This event has already been closed." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" })); await screen.findByLabelText("Received body")
    fill("How it was dealt with", "IGNORED"); fill("What was done", "Duplicate of a test call"); fireEvent.click(screen.getByRole("button", { name: "Close the event" }))
    expect((await screen.findAllByRole("alert")).some(a => /already been closed/.test(a.textContent ?? ""))).toBe(true)
  })

  it("runs matching on request, says what happened, and shows who owns a matched event", async () => {
    events = [ev({ id: "v2", handling: "MATCHED", matchedModule: "EVENTS", conflictCount: 0 }), ev({ id: "v3", providerEventId: "evt_3", handling: "UNMATCHED", matchNote: "No module recognised the payment reference.", conflictCount: 0 })]
    post.mockResolvedValue({ data: { data: { matched: 2, unmatched: 1, retry: 1, failed: 0 } } })
    show()
    expect(await screen.findByText(/matched to EVENTS/)).toBeTruthy()
    expect(screen.getByText(/No module recognised the payment reference\./)).toBeTruthy()
    expect(screen.getByText(/does not pay, refund, change a booking or post anything/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Run matching" }))
    expect((await screen.findByRole("status")).textContent).toBe("2 matched, 1 not matched, 1 to try again.")
    expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/events/match")
  })
  it("says so when matching fails", async () => {
    post.mockRejectedValue({ response: { data: { message: "Not allowed here." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Run matching" }))
    expect(await screen.findByText(/Not allowed here\.|Matching could not be run\./)).toBeTruthy()
    expect(screen.queryByRole("status")).toBeNull()
  })
  it("offers a Matched view", async () => {
    show(); const sel = await screen.findByLabelText("Show") as HTMLSelectElement
    expect(Array.from(sel.options).map(o => o.value)).toContain("MATCHED")
  })

  it("shows what a matched notification would mean, labelled as proposed only", async () => {
    events = [ev({ id: "v9", handling: "MATCHED", matchedModule: "EVENTS", conflictCount: 0 })]
    detail = { event: ev({ id: "v9", handling: "MATCHED", matchedModule: "EVENTS", conflictCount: 0 }), redactedBody: "{}", lastConflictSha256: null,
      proposal: { kind: "REVIEW", text: "The amount differs: R149.99 received, R150.00 due. The ticket would not be issued and a refund decision would be flagged." } }
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    expect(await screen.findByText(/The amount differs: R149.99 received/)).toBeTruthy()
    expect(screen.getByText("Proposed only: nothing has been applied to the payment.")).toBeTruthy()
    expect(screen.getByText(/What this would mean:/).style.color).toBe("var(--hf-warning-text)")
  })
  it("shows no proposal when there is none", async () => {
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    await screen.findByText(/A later copy with the same event ID/)
    expect(screen.queryByText(/What this would mean:/)).toBeNull()
  })
  it("saves the fields of an endpoint, and holds back a mapping that cannot work", async () => {
    endpoints = [ep({ statusPath: "data.status", paidValues: "COMPLETE" })]
    put.mockResolvedValue({ data: { data: ep() } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Fields of Live" }))
    const dlg = await screen.findByRole("dialog", { name: "Fields of Live" })
    expect((screen.getByLabelText(/Status field/) as HTMLInputElement).value).toBe("data.status")
    expect(dlg.textContent).toContain("never changes a payment")
    fireEvent.change(screen.getByLabelText(/Status words that mean paid/), { target: { value: "" } })
    expect(screen.getByRole("alert").textContent).toBe("Say which status word means paid.")
    expect((screen.getByRole("button", { name: "Save fields" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Status words that mean paid/), { target: { value: " COMPLETE, PAID " } })
    fireEvent.change(screen.getByLabelText(/Amount field/), { target: { value: "data.amount" } })
    fireEvent.click(screen.getByLabelText(/The amount is in cents/))
    fireEvent.click(screen.getByRole("button", { name: "Save fields" }))
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/v1/platform/payment-events/endpoints/e1/mapping",
      { statusPath: "data.status", amountPath: "data.amount", amountInCents: true, paidValues: "COMPLETE, PAID", failedValues: "", refundValues: "" }))
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Fields of Live" })).toBeNull())
  })
  it("says so when the fields cannot be saved, and a revoked endpoint has no Fields button", async () => {
    endpoints = [ep(), ep({ id: "e2", label: "Old", status: "REVOKED" })]
    put.mockRejectedValue({ response: { data: { message: "The status word PAID is in more than one list." } } })
    show(); fireEvent.click(await screen.findByRole("button", { name: "Fields of Live" }))
    expect(screen.queryByRole("button", { name: "Fields of Old" })).toBeNull()
    fireEvent.click(await screen.findByRole("button", { name: "Save fields" }))
    expect(await screen.findByText("The status word PAID is in more than one list.")).toBeTruthy()
    expect(screen.getByRole("dialog", { name: "Fields of Live" })).toBeTruthy()
  })

  it("says so when the stored body was cleared, and still shows the event", async () => {
    detail = { event: ev({ handling: "DONE", handledNote: "Handled by hand", conflictCount: 0, bodyClearedAt: "2027-12-26T01:00:00Z" }), redactedBody: null, lastConflictSha256: null, proposal: null }
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    expect(await screen.findByText(/The stored body text was cleared after the retention period\. The event, its fingerprint, reference and history are kept\. Cleared /)).toBeTruthy()
    expect(screen.queryByLabelText("Received body")).toBeNull()
    expect(screen.queryByText(/What was received/)).toBeNull()
  })
  it("still shows the body while it is kept", async () => {
    show(); fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
    expect((await screen.findByLabelText("Received body")).textContent).toContain("evt_1")
    expect(screen.queryByText(/stored body text was cleared/)).toBeNull()
  })
})

describe("applying a matched notification", () => {
  const matched = (kind = "PAID") => {
    events = [ev({ id: "v9", handling: "MATCHED", matchedModule: "EVENTS", conflictCount: 0 })]
    detail = { event: ev({ id: "v9", handling: "MATCHED", matchedModule: "EVENTS", conflictCount: 0 }), redactedBody: "{}", lastConflictSha256: null,
      proposal: { kind, text: "R150.00 received, as due. Once applied, the payment would be marked paid.", amount: 150 } }
  }
  const open = async () => fireEvent.click(await screen.findByRole("button", { name: "Open event evt_1" }))
  it("offers nothing without the apply right", async () => {
    matched(); show(); await open(); await screen.findByText(/What this would mean:/)
    expect(screen.queryByRole("button", { name: /Apply: mark the payment as paid/ })).toBeNull()
  })
  it("offers nothing for a proposal that is not to mark paid", async () => {
    perms.PAYMENT_EVENTS_APPLY = true; matched("REFUND"); show(); await open(); await screen.findByText(/What this would mean:/)
    expect(screen.queryByRole("button", { name: /Apply: mark the payment as paid/ })).toBeNull()
  })
  it("asks again before applying, and goes back without sending anything", async () => {
    perms.PAYMENT_EVENTS_APPLY = true; matched(); show(); await open()
    fireEvent.click(await screen.findByRole("button", { name: /Apply: mark the payment as paid/ }))
    expect(post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole("button", { name: "No, go back" }))
    expect(post).not.toHaveBeenCalled()
    expect(screen.getByRole("button", { name: /Apply: mark the payment as paid/ })).toBeTruthy()
  })
  it("sends the apply only after the second click", async () => {
    perms.PAYMENT_EVENTS_APPLY = true; matched(); post.mockResolvedValue({ data: { data: {} } }); show(); await open()
    fireEvent.click(await screen.findByRole("button", { name: /Apply: mark the payment as paid/ }))
    fireEvent.click(screen.getByRole("button", { name: "Yes, mark it as paid" }))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/platform/payment-events/events/v9/apply", {}))
  })
  it("shows the server's refusal and sends nothing more", async () => {
    perms.PAYMENT_EVENTS_APPLY = true; matched(); show(); await open()
    post.mockRejectedValue({ response: { data: { message: "There is no provider check for PAYFAST yet, so nothing was applied." } } })
    fireEvent.click(await screen.findByRole("button", { name: /Apply: mark the payment as paid/ }))
    fireEvent.click(screen.getByRole("button", { name: "Yes, mark it as paid" }))
    expect((await screen.findByText(/There is no provider check for PAYFAST yet/)).getAttribute("role")).toBe("alert")
    expect(post).toHaveBeenCalledTimes(1)
    expect(screen.getByRole("button", { name: /Apply: mark the payment as paid/ })).toBeTruthy()
  })
  it("shows what applying does, disables the button while it works, and reloads the event afterwards", async () => {
    perms.PAYMENT_EVENTS_APPLY = true; matched(); show(); await open()
    await screen.findByRole("button", { name: /Apply: mark the payment as paid/ })
    expect(screen.getByText(/marks the waiting ticket payment as paid, once/)).toBeTruthy()
    let done: (v: any) => void = () => {}
    post.mockReturnValue(new Promise(r => { done = r }))
    fireEvent.click(screen.getByRole("button", { name: /Apply: mark the payment as paid/ }))
    const yes = screen.getByRole("button", { name: "Yes, mark it as paid" })
    fireEvent.click(yes)
    const busy = await screen.findByRole("button", { name: "Applying…" }) as HTMLButtonElement
    expect(busy.disabled).toBe(true)
    expect((screen.getByRole("button", { name: "No, go back" }) as HTMLButtonElement).disabled).toBe(true)
    const before = get.mock.calls.filter(c => String(c[0]).includes("/events/v9")).length
    done({ data: { data: {} } })
    await waitFor(() => expect(get.mock.calls.filter(c => String(c[0]).includes("/events/v9")).length).toBeGreaterThan(before))
  })
})

