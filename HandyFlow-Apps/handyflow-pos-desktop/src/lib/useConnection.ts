import { useCallback, useEffect, useRef, useState } from 'react'
import { currentSession } from '../api/pos'
import { isNetworkFailure } from './offline'
import { saveShift } from './shift'
import { kv } from './shared'

/**
 * Whether the server can be reached. A browser's "online" flag only says there is a network, not that the server answers, so the till asks the
 * server itself (a cheap read) every 15 seconds, and also notes any request that fails with no answer.
 */
export function useConnection(tillId: string, onBack: () => void) {
  const [online, setOnline] = useState(true)
  const was = useRef(true)
  const back = useRef(onBack)
  back.current = onBack

  const mark = useCallback((ok: boolean) => {
    setOnline(ok)
    if (ok && !was.current) back.current()
    was.current = ok
  }, [])

  const probe = useCallback(async () => {
    try { const s = await currentSession(tillId); saveShift(kv, s?.id ?? null); mark(true) }
    catch (e) { if (isNetworkFailure(e)) mark(false); else mark(true) }   // an answer of any kind means the server is there
  }, [tillId, mark])

  useEffect(() => {
    const t = setInterval(() => { void probe() }, 15000)
    window.addEventListener('online', probe)
    return () => { clearInterval(t); window.removeEventListener('online', probe) }
  }, [probe])

  return { online, mark, probe }
}
