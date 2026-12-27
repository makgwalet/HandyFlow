// src/components/kit.tsx — the few pieces that the support, privacy and staff pages share.
import { useId, type ReactNode } from 'react'
import { box, muted, said } from './kit.shared'

const TONES = { main: '#2563EB', quiet: '#2D3748', danger: '#B91C1C' } as const
export function Btn({ tone = 'main', ...p }: { tone?: keyof typeof TONES } & React.ButtonHTMLAttributes<HTMLButtonElement>) {
  return <button type="button" {...p} style={{ padding: '8px 14px', border: 'none', borderRadius: 8, background: TONES[tone], color: '#fff', fontSize: 13, fontWeight: 600, cursor: p.disabled ? 'default' : 'pointer', opacity: p.disabled ? 0.5 : 1, ...p.style }} />
}
export function Labelled({ label, hint, children }: { label: string; hint?: string; children: (id: string) => ReactNode }) {
  const id = useId()
  return <div style={{ marginBottom: 12 }}><label htmlFor={id}>{label}</label>{children(id)}{hint && <div style={{ ...muted, fontSize: 12, marginTop: 4 }}>{hint}</div>}</div>
}
export const Text = ({ label, hint, value, onChange, ...p }: { label: string; hint?: string; value: string; onChange: (v: string) => void } & Omit<React.InputHTMLAttributes<HTMLInputElement>, 'onChange' | 'value'>) =>
  <Labelled label={label} hint={hint}>{id => <input id={id} style={box} value={value} onChange={e => onChange(e.target.value)} {...p} />}</Labelled>
export const Area = ({ label, hint, value, onChange, rows = 3 }: { label: string; hint?: string; value: string; onChange: (v: string) => void; rows?: number }) =>
  <Labelled label={label} hint={hint}>{id => <textarea id={id} rows={rows} style={box} value={value} onChange={e => onChange(e.target.value)} />}</Labelled>
export const Choice = ({ label, hint, value, onChange, options }: { label: string; hint?: string; value: string; onChange: (v: string) => void; options: [string, string][] }) =>
  <Labelled label={label} hint={hint}>{id => <select id={id} style={box} value={value} onChange={e => onChange(e.target.value)}>{options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}</select>}</Labelled>
export function Ticks({ label, chosen, onChange, options }: { label: string; chosen: string[]; onChange: (v: string[]) => void; options: [string, string][] }) {
  return (
    <fieldset style={{ border: 0, padding: 0, margin: '0 0 12px' }}>
      <legend style={{ padding: 0, marginBottom: 6 }}>{label}</legend>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px 16px', maxHeight: 190, overflowY: 'auto' }}>
        {options.map(([v, l]) => <label key={v} style={{ display: 'flex', gap: 6 }}><input type="checkbox" checked={chosen.includes(v)} onChange={e => onChange(e.target.checked ? [...chosen, v] : chosen.filter(x => x !== v))} />{l}</label>)}
      </div>
    </fieldset>
  )
}

export const Head = ({ title, children }: { title: string; children: ReactNode }) => <><h2 style={{ margin: '0 0 6px', color: '#F7FAFC' }}>{title}</h2><p style={{ margin: '0 0 14px', fontSize: 13, maxWidth: 820, lineHeight: 1.55, ...muted }}>{children}</p></>
export const Wrong = ({ error }: { error: unknown }) => error ? <p role="alert" style={{ margin: '10px 0 0', color: '#FC8181' }}>{said(error)}</p> : null
export const Tag = ({ color = '#A0AEC0', children }: { color?: string; children: ReactNode }) => <span style={{ border: `1px solid ${color}`, color, borderRadius: 20, padding: '1px 9px', fontSize: 11, fontWeight: 700, marginLeft: 6 }}>{children}</span>
export const Row = ({ children }: { children: ReactNode }) => <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8, marginTop: 10 }}>{children}</div>
export const Facts = ({ head, rows }: { head: string[]; rows: ReactNode[][] }) => (
  <div style={{ overflowX: 'auto' }}><table style={{ borderCollapse: 'collapse', width: '100%', marginTop: 8 }}>
    <thead><tr>{head.map(h => <th key={h} scope="col" style={{ textAlign: 'left', padding: '6px 10px 6px 0', ...muted }}>{h}</th>)}</tr></thead>
    <tbody>{rows.map((r, i) => <tr key={i} style={{ borderTop: '1px solid #2D3748' }}>{r.map((c, j) => <td key={j} style={{ padding: '6px 10px 6px 0', verticalAlign: 'top' }}>{c}</td>)}</tr>)}</tbody>
  </table></div>
)
