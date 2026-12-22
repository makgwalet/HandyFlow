import { afterEach, describe, expect, it } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import SlipPoints from "./SlipPoints"
import { pointsByPerson, slipPointsHeading, slipPointsUrl } from "./slipPoints.logic"

afterEach(() => cleanup())

describe("slip points logic", () => {
  it("groups points by person and ignores anything that is not a list of text points", () => {
    const m = pointsByPerson([{ employeeId: "e1", points: ["paid 12 days", "benefits"] }, { employeeId: "e2", points: [] }, { employeeId: "e3", points: ["", "  ", 5] },
      { employeeId: 7, points: ["x"] }, null, { employeeId: "e4" }])
    expect([...m.keys()]).toEqual(["e1"])
    expect(m.get("e1")).toEqual(["paid 12 days", "benefits"])
    expect(pointsByPerson(undefined).size).toBe(0); expect(pointsByPerson({ a: 1 }).size).toBe(0)
    expect(pointsByPerson([{ employeeId: "e1", points: ["a", "", 3, "b"] }]).get("e1")).toEqual(["a", "b"])
  })
  it("words the heading and builds the address", () => {
    expect(slipPointsHeading(1)).toBe("1 point to check"); expect(slipPointsHeading(3)).toBe("3 points to check")
    expect(slipPointsUrl("r 1")).toBe("/api/v1/hr/pay-runs/r%201/warnings/by-person")
  })
})

describe("SlipPoints", () => {
  it("shows the person's points", () => {
    render(<SlipPoints points={["paid 12 of 22 working days", "benefits of 500.00"]} />)
    expect(screen.getByText("2 points to check")).toBeTruthy()
    expect(screen.getByLabelText("Points for this payslip").textContent).toContain("paid 12 of 22 working days")
  })
  it("shows nothing when there are none", () => {
    const a = render(<SlipPoints points={undefined} />); expect(a.container.textContent).toBe("")
    const b = render(<SlipPoints points={[]} />); expect(b.container.textContent).toBe("")
  })
})
