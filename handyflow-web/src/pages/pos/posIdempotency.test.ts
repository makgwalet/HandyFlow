import { describe, it, expect } from "vitest"
import { renderHook, act } from "@testing-library/react"
import { useIdempotencyKey } from "../fleet/idempotency"
import { afterPosWriteError, isStillProcessing } from "./posIdempotency"

const inProgress = { response: { status: 409, data: { success: false, message: "A request with this Idempotency-Key is already being processed." } } }
const conflict = { response: { status: 409, data: { success: false, message: "This record was updated by someone else — please reload and try again." } } }

describe("POS idempotency key", () => {
  it("recognises the in-progress answer only", () => {
    expect(isStillProcessing(inProgress)).toBe(true)
    expect(isStillProcessing(conflict)).toBe(false)
    expect(isStillProcessing(new Error("Network Error"))).toBe(false)
    expect(isStillProcessing({ response: { status: 422, data: "already being processed" } })).toBe(false)
  })

  it("keeps the key while the first request is still running", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => afterPosWriteError(result.current, inProgress))
    expect(result.current.config().headers["Idempotency-Key"]).toBe(first)
  })

  it("renews the key after a refusal, so the corrected sale is a new sale", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => afterPosWriteError(result.current, { response: { status: 422, data: {} } }))
    expect(result.current.config().headers["Idempotency-Key"]).not.toBe(first)
  })

  it("keeps the key when the connection dropped with no answer", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => afterPosWriteError(result.current, new Error("Network Error")))
    expect(result.current.config().headers["Idempotency-Key"]).toBe(first)
  })
})
