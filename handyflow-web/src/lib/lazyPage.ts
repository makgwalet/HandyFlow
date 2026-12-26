// src/lib/lazyPage.ts — a page or a heavy section that the browser fetches when it is first opened.
import { lazy, type ComponentType, type LazyExoticComponent } from 'react'
import { fetchPart } from './fetchPart'

// eslint-disable-next-line @typescript-eslint/no-explicit-any -- a component of any props, as React.lazy itself declares it
type AnyComponent = ComponentType<any>
type NamesOfComponents<M> = { [K in keyof M]: M[K] extends AnyComponent ? K : never }[keyof M]

/** `lazyPage(() => import('./FuelPage'), 'FuelPage')`. The name is checked by the compiler. */
export function lazyPage<M, K extends NamesOfComponents<M>>(load: () => Promise<M>, name: K): LazyExoticComponent<M[K] extends AnyComponent ? M[K] : never> {
  return lazy(async () => ({ default: (await fetchPart(load))[name] as M[K] extends AnyComponent ? M[K] : never }))
}
