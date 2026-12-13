// Public page: check a contract copy (CON-07). No login. The code printed on the PDF's certificate of completion (or its QR code)
// shows the contract's current status and fingerprints, never its terms or anyone's contact details. The code goes in a POST
// body so it stays out of server logs; ?code= on the QR link only pre-fills the box.
import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { apiClient } from '../../api/client'
import {
  type ContractVerification, fileMatches, fmtDate, fmtDateTime, groups, headline, looksComplete, sha256Hex, standing, tidyCode,
} from './contractVerify'

export default function VerifyContractPage() {
  const [params] = useSearchParams()
  const [code, setCode] = useState(tidyCode(params.get('code') ?? ''))
  const [answer, setAnswer] = useState<ContractVerification | null>(null)
  const [notFound, setNotFound] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [fileCheck, setFileCheck] = useState<'match' | 'differ' | null>(null)
  const autoRan = useRef(false)

  const check = async (c: string) => {
    setBusy(true); setError(''); setAnswer(null); setNotFound(false); setFileCheck(null)
    try {
      const r: any = await apiClient.post('/api/v1/public/contracts/verify', { code: c })
      setAnswer(r?.data?.data ?? null)
    } catch (e: any) {
      const s = e?.response?.status
      if (s === 404) setNotFound(true)
      else setError(s === 429 ? 'Too many checks from this connection. Wait a few minutes and try again.' : 'The check could not be made. Try again in a moment.')
    } finally { setBusy(false) }
  }

  // Opened from the QR code: check straight away.
  useEffect(() => {
    if (!autoRan.current && looksComplete(code)) { autoRan.current = true; void check(code) }
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const onFile = async (f: File | undefined) => {
    if (!f || !answer) return
    const hash = await sha256Hex(await f.arrayBuffer())
    setFileCheck(fileMatches(hash, answer) ? 'match' : 'differ')
  }

  const good = answer && (standing(answer) === 'IN_FORCE')
  const row = (k: string, v?: string | null) => v ? (<><dt style={dt}>{k}</dt><dd style={dd}>{v}</dd></>) : null

  return (
    <main style={{ maxWidth: 560, margin: '48px auto', padding: '0 16px', fontFamily: 'inherit' }}>
      <h1 style={{ fontSize: 22, marginBottom: 6 }}>Check a contract</h1>
      <p style={{ fontSize: 14, color: 'var(--hf-text-muted)', marginTop: 0 }}>
        Type the verification code from the certificate of completion at the end of the contract, or scan its QR code.
      </p>
      <form onSubmit={e => { e.preventDefault(); if (looksComplete(code) && !busy) void check(code) }} style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
        <input aria-label="Verification code" value={code} onChange={e => { setCode(tidyCode(e.target.value)); setAnswer(null); setNotFound(false) }}
          placeholder="XXXX-XXXX-XXXX-XXXX" autoComplete="off" spellCheck={false}
          style={{ flex: 1, minWidth: 220, padding: '9px 12px', fontSize: 16, letterSpacing: 1, fontFamily: 'monospace' }} />
        <button type="submit" disabled={!looksComplete(code) || busy} style={{ padding: '9px 18px', fontSize: 15 }}>{busy ? 'Checking…' : 'Check'}</button>
      </form>

      {error && <div role="alert" style={{ marginTop: 14, fontSize: 14, color: 'var(--hf-danger-text)' }}>{error}</div>}
      {notFound && (
        <section aria-live="polite" style={box}>
          <div style={{ fontWeight: 700, color: 'var(--hf-danger-text)' }}>No contract matches this code.</div>
          <p style={{ fontSize: 13, margin: '6px 0 0' }}>Check the code against the certificate. If it is right, the copy you hold may not be genuine: ask the sender.</p>
        </section>
      )}

      {answer && (
        <section aria-live="polite" style={box}>
          <div style={{ fontWeight: 700, color: good ? 'var(--hf-success-text-strong)' : standing(answer) === 'WITHDRAWN' ? 'var(--hf-danger-text)' : 'inherit' }}>
            {headline(answer)}
          </div>
          <dl style={{ fontSize: 14, margin: '10px 0 0' }}>
            {row('Contract', `${answer.contractNumber} · ${answer.title}`)}
            {row('Parties', answer.parties.join(', '))}
            {row('Sent for signature', fmtDateTime(answer.sentAt))}
            {row('Signed by everyone', fmtDateTime(answer.signedAt))}
            {row('Terminated', fmtDateTime(answer.terminatedAt))}
            {row('Term ends', fmtDate(answer.endDate))}
            {row('Fingerprint of the agreed text', groups(answer.textFingerprint))}
          </dl>
          {answer.recordDisposed && (
            <p style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>The text of this contract has since been disposed of under the records policy; the record of it remains.</p>
          )}
          {answer.executedFileSha256 && (
            <div style={{ marginTop: 12, paddingTop: 12, borderTop: '1px solid var(--hf-border)' }}>
              <label style={{ fontSize: 14, fontWeight: 600 }}>
                Check your PDF file is the signed original
                <input type="file" accept="application/pdf" aria-label="Contract PDF file" onChange={e => void onFile(e.target.files?.[0])}
                  style={{ display: 'block', marginTop: 6, fontSize: 13 }} />
              </label>
              <p style={{ fontSize: 12, color: 'var(--hf-text-muted)', margin: '4px 0 0' }}>The file is checked in your browser and is not uploaded.</p>
              {fileCheck === 'match' && <div role="status" style={{ marginTop: 6, fontWeight: 600, color: 'var(--hf-success-text-strong)' }}>This file is the signed original, unchanged.</div>}
              {fileCheck === 'differ' && <div role="status" style={{ marginTop: 6, fontWeight: 600, color: 'var(--hf-danger-text)' }}>This file is not the signed original. It may be a different copy or it has been changed.</div>}
            </div>
          )}
        </section>
      )}
    </main>
  )
}

const box = { marginTop: 18, border: '1px solid var(--hf-border)', borderRadius: 10, padding: 14 } as const
const dt = { fontWeight: 600, fontSize: 13, color: 'var(--hf-text-muted)' } as const
const dd = { margin: '0 0 8px', wordBreak: 'break-word' } as const
