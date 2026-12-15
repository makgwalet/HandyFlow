import { describe, expect, it } from "vitest"
import { createBody, updateBody } from "./staff.logic"

const form = { name: " Nomsa ", email: "", phone: " 0821234567 ", userId: "" }

describe("staff form bodies", () => {
  it("adds a person with no login", () => {
    expect(createBody(form)).toEqual({ name: "Nomsa", email: null, phone: "0821234567", userId: null })
  })
  it("adds a person with a login", () => {
    expect(createBody({ ...form, userId: "u1" }).userId).toBe("u1")
  })
  it("links a login on save", () => {
    expect(updateBody({ ...form, userId: "u2" }, null)).toMatchObject({ userId: "u2", unlinkUser: false })
  })
  it("unlinks only when one was linked before", () => {
    expect(updateBody(form, "u1")).toMatchObject({ userId: null, unlinkUser: true })
    expect(updateBody(form, null)).toMatchObject({ userId: null, unlinkUser: false })
  })
})
