// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"

const setPayeMethod = vi.fn()
vi.mock("../../api/payrollBureau.api", () => ({ payrollBureauApi: { setPayeMethod: (...a: unknown[]) => setPayeMethod(...a) } }))
import { PayeMethodToggle } from "./PayeMethodToggle"

beforeEach(() => { setPayeMethod.mockReset() })
afterEach(cleanup)

const box = () => screen.getByLabelText("Work out PAYE on the year to date") as HTMLInputElement

describe("PayeMethodToggle", () => {
  it("starts off for the default method", () => {
    render(<PayeMethodToggle clientId="c1" />)
    expect(box().checked).toBe(false)
  })
  it("starts on when the client already averages", () => {
    render(<PayeMethodToggle clientId="c1" initial="AVERAGING" />)
    expect(box().checked).toBe(true)
  })
  it("switches averaging on and says it applies from now on", async () => {
    setPayeMethod.mockResolvedValue({})
    render(<PayeMethodToggle clientId="c1" />)
    fireEvent.click(box())
    await waitFor(() => expect(setPayeMethod).toHaveBeenCalledWith("c1", "AVERAGING"))
    expect((await screen.findByRole("status")).textContent).toContain("from now on")
    expect(box().checked).toBe(true)
  })
  it("switches back to the periodic method", async () => {
    setPayeMethod.mockResolvedValue({})
    render(<PayeMethodToggle clientId="c1" initial="AVERAGING" />)
    fireEvent.click(box())
    await waitFor(() => expect(setPayeMethod).toHaveBeenCalledWith("c1", "PERIODIC"))
  })
  it("keeps the old choice and shows the reason when it is refused", async () => {
    setPayeMethod.mockRejectedValue({ response: { data: { message: "Not allowed" } } })
    render(<PayeMethodToggle clientId="c1" />)
    fireEvent.click(box())
    expect((await screen.findByRole("alert")).textContent).toContain("Not allowed")
    expect(box().checked).toBe(false)
  })
})
