import { describe, it, expect } from 'vitest'
import card from './TaskCard.tsx?raw'

// Rendering a sortable card needs the whole drag-and-drop context, so the two rules that matter are checked in the source:
// while tasks are being selected a card cannot be dragged, and its action menu is hidden.
describe('selecting tasks', () => {
  it('turns dragging off while selecting', () => {
    expect(card).toMatch(/disabled: !canManage \|\| !!props\.selectedIds/)
  })
  it('hides the card menu while selecting', () => {
    expect(card).toMatch(/menu && !selectedIds && <MenuButton/)
  })
})
