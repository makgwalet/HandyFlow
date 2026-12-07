// src/pages/fuel/deepLinks.ts
//
// Notifications link to /fuel/tanks/{id} and /fuel/deliveries/{id}. Fuel screens are sections (/fuel/:section), so those two-segment
// paths matched no route and landed on the dashboard. They now redirect to the section with the record in the query string.

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/** Where /fuel/{section}/{id} should go, or null when the id is not a record id. */
export function fuelDetailTarget(section: string, id: string | undefined): string | null {
  if (!id || !UUID.test(id)) return null
  if (section === "tanks") return `/fuel/tanks?tank=${id}`
  if (section === "deliveries") return `/fuel/deliveries?delivery=${id}`
  return null
}

/** The record id a section was opened for (from the query string), or null. */
export function deepLinkId(search: string, key: "tank" | "delivery"): string | null {
  const v = new URLSearchParams(search).get(key)
  return v && UUID.test(v) ? v : null
}
