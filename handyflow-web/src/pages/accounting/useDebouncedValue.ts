import { useEffect, useState } from "react"

/** The value, but only after it has stopped changing for {@code ms}: keeps a search box from asking the server on every key. */
export function useDebouncedValue<T>(value: T, ms = 300): T {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}
