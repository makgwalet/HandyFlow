import { useEffect, useState } from 'react'
import { searchCustomers, type Customer } from '../api/pos'

/** Link a sale to a CRM customer. Two or more letters search; choosing one links the sale; "Unlink" removes the link. A blocked customer is flagged. */
export function CustomerBox({ picked, onPick, disabled }: { picked: Customer | null; onPick: (c: Customer | null) => void; disabled?: boolean }) {
  const [text, setText] = useState('')
  const [found, setFound] = useState<Customer[]>([])
  useEffect(() => {
    const q = text.trim()
    if (picked || q.length < 2) { setFound([]); return }
    let live = true
    const t = setTimeout(() => { void searchCustomers(q).then((r) => { if (live) setFound(r) }) }, 250)
    return () => { live = false; clearTimeout(t) }
  }, [text, picked])

  if (picked) {
    return (
      <div className="msg ok" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span>Customer: <b>{picked.name}</b>{picked.blocked ? ' (blocked)' : ''}</span>
        <button onClick={() => { onPick(null); setText('') }} aria-label="Unlink customer">Unlink</button>
      </div>
    )
  }
  return (
    <div style={{ position: 'relative' }}>
      <input aria-label="Customer" placeholder={disabled ? 'Customers need the connection' : 'Customer (optional)'} value={text} disabled={disabled} onChange={(e) => setText(e.target.value)} />
      {found.length > 0 && (
        <ul role="listbox" style={{ position: 'absolute', zIndex: 5, left: 0, right: 0, margin: 0, padding: 0, listStyle: 'none', background: '#fff', border: '1px solid var(--line)', borderRadius: 8, maxHeight: 220, overflow: 'auto' }}>
          {found.map((c) => (
            <li key={c.id} role="option" aria-selected={false}>
              <button style={{ width: '100%', textAlign: 'left', border: 0 }} onClick={() => { onPick(c); setFound([]) }}>{c.name}{c.blocked ? ' (blocked)' : ''}</button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
