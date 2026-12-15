// src/pages/bookings/staff.logic.ts
//
// What the Staff form sends. The login link is optional: a person with a linked login (and the "own bookings" permission) sees their own diary.

export interface StaffForm { name: string; email: string; phone: string; userId: string }

/** Body for adding a person. A blank login means not linked. */
export function createBody(f: StaffForm) {
  return { name: f.name.trim(), email: f.email.trim() || null, phone: f.phone.trim() || null, userId: f.userId || null }
}

/** Body for saving a person. Picking a login links it; clearing a login that was linked unlinks it; leaving it blank when it was never linked changes nothing. */
export function updateBody(f: StaffForm, previousUserId: string | null | undefined) {
  const base = { name: f.name.trim(), email: f.email.trim() || null, phone: f.phone.trim() || null }
  if (f.userId) return { ...base, userId: f.userId, unlinkUser: false }
  return { ...base, userId: null, unlinkUser: !!previousUserId }
}
