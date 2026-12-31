import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { useInvoiceVat } from "./useInvoiceVat"
import { vatText } from "./companyVat"

const get = vi.hoisted(() => vi.fn())
vi.mock("../../api/client", () => ({ apiClient: { get } }))

const answer = (v: object) => get.mockResolvedValue({ data: { data: { on: true, registered: true, ratePercent: 15, statusSet: true, open: [], ...v } } })
function Page({ supplies = ["BOOKKEEPING"], lines = ["Fees"] }: { supplies?: string[]; lines?: string[] }) {
  const v = useInvoiceVat({ day: "2027-01-15", lines, supplies })
  return <div>{v.view}<pre>{JSON.stringify({ on: v.on, body: v.body, problem: v.problem })}</pre></div>
}
const out = () => JSON.parse(document.querySelector("pre")!.textContent ?? "{}")

describe("VAT on a module's invoice", () => {
  beforeEach(() => get.mockReset())
  afterEach(cleanup)

  it("shows nothing until the company's setting counts here", async () => {
    answer({ on: false })
    render(<Page />)
    await waitFor(() => expect(get).toHaveBeenCalledWith("/api/v1/invoicing/vat-settings/all-modules", { params: { on: "2027-01-15" } }))
    expect(screen.queryByLabelText("VAT")).toBeNull()
    expect(out()).toMatchObject({ on: false, body: {} })
  })

  it("asks for a reason before a line can be lowered, and never offers to add VAT", async () => {
    answer({})
    render(<Page lines={["storage", "handling"]} />)
    const pick = await screen.findByLabelText("VAT on handling")
    expect([...pick.querySelectorAll("option")].map(o => o.textContent)).toEqual(["15% added", "Zero-rated", "Exempt"])
    fireEvent.change(pick, { target: { value: "ZERO_RATED" } })
    expect(screen.getByRole("status")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Reason, VAT on handling"), { target: { value: " Export to Namibia " } })
    expect(document.querySelector("pre")!.textContent).toContain('"lowerVat":[{"line":2,"type":"ZERO_RATED","reason":"Export to Namibia"}]')
  })

  it("says that a company that is not registered charges none, and that an open question waits", async () => {
    answer({ registered: false, ratePercent: 0 })
    const { unmount } = render(<Page />)
    expect(await screen.findByText(/not registered for VAT/)).toBeTruthy()
    unmount()
    answer({ open: ["TRAINING"] })
    render(<Page supplies={["TRAINING"]} />)
    expect(await screen.findByText(/tax adviser/)).toBeTruthy()
    expect(screen.queryByLabelText("VAT")).toBeNull()
  })

  it("keeps the page as it was without an answer", async () => {
    get.mockResolvedValue(undefined)
    render(<Page />)
    await waitFor(() => expect(get).toHaveBeenCalled())
    expect(out()).toMatchObject({ on: false })
  })

  it("puts the VAT of an invoice in words", () => {
    expect(vatText({ subtotal: 99.99, vatAmount: 15, vatType: "STANDARD", vatRate: 15 })).toMatch(/VAT 15%/)
    expect(vatText({ vatAmount: 0, vatType: "NOT_REGISTERED" })).toBe("No VAT: not registered")
    expect(vatText({ subtotal: 100, vatAmount: 0 })).toBeNull()
    expect(vatText({ subtotal: 100, vatAmount: 15 })).toMatch(/VAT/)
  })
})
