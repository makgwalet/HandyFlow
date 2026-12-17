import { afterEach, describe, expect, it, vi } from "vitest"
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import PosSettingsMore from "./PosSettingsMore"

vi.mock("./PosStockSourcePanel", () => ({ default: () => null }))
vi.mock("./PosTillsPanel", () => ({ default: () => null }))

afterEach(cleanup)

describe("automatic posting retry setting", () => {
  it("shows no numbers while off, and no default value when on", () => {
    const { rerender } = render(<PosSettingsMore form={{}} setForm={() => {}} onChanged={() => {}} />)
    expect(screen.queryByText(/Most attempts per shift/)).toBeNull()
    rerender(<PosSettingsMore form={{ autoRetryPosting: true }} setForm={() => {}} onChanged={() => {}} />)
    const boxes = screen.getAllByRole("spinbutton") as HTMLInputElement[]
    expect(boxes.every((b) => b.value === "")).toBe(true)
  })
  it("turns the flag on and keeps whole numbers of at least one", () => {
    const setForm = vi.fn()
    render(<PosSettingsMore form={{ autoRetryPosting: true, autoRetryGapMinutes: 15 }} setForm={setForm} onChanged={() => {}} />)
    fireEvent.change(screen.getByLabelText(/Most attempts per shift/), { target: { value: "0" } })
    expect(setForm).toHaveBeenLastCalledWith({ autoRetryPosting: true, autoRetryGapMinutes: 15, autoRetryMaxAttempts: 1 })
    fireEvent.change(screen.getByLabelText(/Minutes before the next try/), { target: { value: "" } })
    expect(setForm).toHaveBeenLastCalledWith({ autoRetryPosting: true, autoRetryGapMinutes: null })
  })
})
