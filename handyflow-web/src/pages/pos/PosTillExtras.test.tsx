import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { useState } from "react"
import PosSplitTender from "./PosSplitTender"
import PosCustomItem from "./PosCustomItem"
import PosHeldSales from "./PosHeldSales"
import { newLeg, type CartLine, type Leg } from "./posCart"

function Split({ total, start }: { total: number; start: Leg[] }) {
  const [legs, setLegs] = useState(start)
  return <PosSplitTender total={total} legs={legs} onLegs={setLegs} />
}

describe("split tender", () => {
  afterEach(cleanup)
  it("shows what is left and fills the next part with it", () => {
    render(<Split total={100} start={[newLeg("CASH", "60"), newLeg("CARD", "")]} />)
    expect(screen.getByText("R40.00 to pay")).toBeTruthy()
    fireEvent.click(screen.getByText("Add a part"))
    expect((screen.getByLabelText("Part 3 amount") as HTMLInputElement).value).toBe("40.00")
  })
  it("says fully paid only when the parts add up, and too much when over", () => {
    render(<Split total={100} start={[newLeg("CASH", "60"), newLeg("CARD", "40")]} />)
    expect(screen.getByText("Fully paid")).toBeTruthy()
    fireEvent.change(screen.getByLabelText("Part 2 amount"), { target: { value: "55" } })
    expect(screen.getByText("R15.00 too much")).toBeTruthy()
  })
  it("never drops below two parts", () => {
    render(<Split total={10} start={[newLeg("CASH", "5"), newLeg("CARD", "5")]} />)
    expect((screen.getByLabelText("Remove part 1") as HTMLButtonElement).disabled).toBe(true)
  })
})

describe("custom item", () => {
  afterEach(cleanup)
  it("adds only with a name and a price", () => {
    const onAdd = vi.fn()
    render(<PosCustomItem onAdd={onAdd} />)
    fireEvent.click(screen.getByText("Custom item"))
    expect((screen.getByText("Add to sale") as HTMLButtonElement).disabled).toBe(true)
    const [name, price] = Array.from(screen.getByRole("dialog").querySelectorAll("input")) as HTMLInputElement[]
    fireEvent.change(name, { target: { value: "Gift wrap" } })
    fireEvent.change(price, { target: { value: "15" } })
    fireEvent.click(screen.getByText("Add to sale"))
    expect(onAdd).toHaveBeenCalledTimes(1)
    expect(onAdd.mock.calls[0][0]).toMatchObject({ itemName: "Gift wrap", unitPrice: 15, qty: 1, taxClass: "STANDARD" })
  })
})

describe("held sales", () => {
  const lines: CartLine[] = [{ catalogueItemId: "a", itemName: "Tea", unitPrice: 10, qty: 2, discountPct: 0 }]
  beforeEach(() => { localStorage.clear() })
  afterEach(cleanup)
  it("holds, then brings the sale back", () => {
    const onHold = vi.fn(); const onResume = vi.fn()
    const { rerender } = render(<PosHeldSales cart={lines} customer="Ann" onHold={onHold} onResume={onResume} />)
    fireEvent.click(screen.getByText("Hold"))
    expect(onHold).toHaveBeenCalled()
    rerender(<PosHeldSales cart={[]} customer="" onHold={onHold} onResume={onResume} />)
    fireEvent.click(screen.getByText("Held (1)"))
    fireEvent.click(screen.getByText("Resume"))
    expect(onResume).toHaveBeenCalledWith(lines, "Ann")
    expect(screen.getByText("Held (0)")).toBeTruthy()
  })
  it("cannot hold an empty sale", () => {
    render(<PosHeldSales cart={[]} customer="" onHold={() => {}} onResume={() => {}} />)
    expect((screen.getByText("Hold") as HTMLButtonElement).disabled).toBe(true)
  })
})
