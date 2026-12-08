import { describe, it, expect } from "vitest"
import { idFromQuery } from "./fleet.logic"

describe("alert links", () => {
  it("reads the record id from the address", () => {
    expect(idFromQuery("?id=abc-123")).toBe("abc-123")
    expect(idFromQuery("?vehicleId=x&id=y")).toBe("y")
  })
  it("is null when there is none", () => {
    expect(idFromQuery("")).toBeNull()
    expect(idFromQuery("?id=")).toBeNull()
    expect(idFromQuery("?vehicleId=x")).toBeNull()
  })
})
