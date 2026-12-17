import { describe, it, expect } from "vitest"
import { renderHook, act } from "@testing-library/react"
import { newKey, useIdempotencyKey } from "./idempotency"

describe("idempotency key", () => {
  it("makes a different key each time", () => { expect(newKey()).not.toBe(newKey()) })

  it("keeps the same key for a double-click or retry, and sends it as the Idempotency-Key header", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    expect(first).toBeTruthy()
    expect(result.current.config().headers["Idempotency-Key"]).toBe(first)
  })

  it("gives the next write a new key after a success", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => result.current.renew())
    expect(result.current.config().headers["Idempotency-Key"]).not.toBe(first)
  })

  it("renews after the server refused the write, so the corrected form is not answered from memory", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => result.current.afterError({ response: { status: 400 } }))
    expect(result.current.config().headers["Idempotency-Key"]).not.toBe(first)
  })

  it("keeps the key when the network dropped and nothing was answered", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    const first = result.current.config().headers["Idempotency-Key"]
    act(() => result.current.afterError(new Error("Network Error")))
    expect(result.current.config().headers["Idempotency-Key"]).toBe(first)
  })

  it("offers the current key for a write that carries it in its body, the same one the header uses", () => {
    const { result } = renderHook(() => useIdempotencyKey())
    expect(result.current.key()).toBe(result.current.config().headers["Idempotency-Key"])
    const first = result.current.key()
    act(() => result.current.renew())
    expect(result.current.key()).not.toBe(first)
  })
})
