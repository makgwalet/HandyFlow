// src/pages/bookings/rooms.logic.ts
//
// Rooms (chairs, bays, treatment rooms). A service with no room ticked needs no room; with rooms ticked, a booking needs one of them to be free.

export interface Room { id: string; name: string; active: boolean }

export const MAX_ROOM_NAME = 100

/** Why this name cannot be saved, or null. A name may not repeat (capitals ignored); {@code ignoreId} is the room being renamed. */
export function roomNameError(name: string, rooms: Room[], ignoreId?: string): string | null {
  const n = name.trim().replace(/\s+/g, " ")
  if (!n) return "Give the room a name."
  if (n.length > MAX_ROOM_NAME) return `The name must be ${MAX_ROOM_NAME} characters or fewer.`
  if (rooms.some(r => r.id !== ignoreId && r.name.trim().toLowerCase() === n.toLowerCase())) return `You already have a room called ${n}.`
  return null
}

/** Ticks or unticks one id, keeping the order the person ticked them in. */
export function toggleId(ids: string[], id: string): string[] {
  return ids.includes(id) ? ids.filter(x => x !== id) : [...ids, id]
}

export function sameSet(a: string[], b: string[]): boolean {
  return a.length === b.length && a.every(x => b.includes(x))
}

/** One line on what a service needs, for the screen. */
export function needLine(ids: string[], rooms: Room[]): string {
  if (ids.length === 0) return "No room needed. Bookings for this service only need a person."
  const names = ids.map(id => rooms.find(r => r.id === id)).filter((r): r is Room => !!r)
  const live = names.filter(r => r.active)
  if (live.length === 0) return "Every room ticked is switched off, so this service cannot be booked until you tick or switch on a room."
  const list = live.map(r => r.name).join(", ")
  return live.length === 1 ? `Needs ${list} to be free.` : `Needs one of these to be free: ${list}.`
}
