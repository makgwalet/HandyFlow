import { useEffect, useState } from 'react'

/** True on a phone-sized screen (default 768px, the same break the customer list uses). False where matchMedia does not exist. */
export function useIsNarrow(maxWidth = 768): boolean {
  const query = `(max-width: ${maxWidth}px)`
  const read = () => typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia(query).matches
  const [narrow, setNarrow] = useState(read)
  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
    const mq = window.matchMedia(query)
    const on = () => setNarrow(mq.matches)
    on()
    mq.addEventListener?.('change', on)
    return () => mq.removeEventListener?.('change', on)
  }, [query])
  return narrow
}
