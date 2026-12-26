// src/components/ui/Skeleton.tsx — the shape of what is coming. It shows after 300 ms, so that something fast does not flicker.
import './ui.css'

export type SkeletonShape = 'page' | 'rows' | 'tiles' | 'form' | 'chart'

const bars = (n: number, className = '') => Array.from({ length: n }, (_, i) => <span key={i} className={className} />)

/** For data that is read again, keep what is on the screen; this is only for the first time. */
export function Skeleton({ shape = 'rows', count, label = 'Loading' }: { shape?: SkeletonShape; count?: number; label?: string }) {
  return (
    <div role="status" aria-label={label} className={`hf-skeleton ${shape}`}>
      <span className="hf-sr-only">{label}</span>
      <div aria-hidden="true">
        {shape === 'page' && <>{bars(1, 'title')}<div className="tiles">{bars(count ?? 3, 'tile')}</div>{bars(1, 'block')}</>}
        {shape === 'tiles' && <div className="tiles">{bars(count ?? 4, 'tile')}</div>}
        {shape === 'rows' && bars(count ?? 6, 'row')}
        {shape === 'form' && Array.from({ length: count ?? 4 }, (_, i) => <div key={i}>{bars(1, 'label')}{bars(1, 'box')}</div>)}
        {shape === 'chart' && bars(1, 'block')}
      </div>
    </div>
  )
}
