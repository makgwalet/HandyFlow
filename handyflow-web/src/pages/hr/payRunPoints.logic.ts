// src/pages/hr/payRunPoints.logic.ts
//
// The points from a pay run's last calculation, grouped so each person's are read together. A point that starts "Name (number): " belongs to that
// person; everything else is about the run. Nothing is dropped or reworded, and the count stays the number of points.
export interface PersonPoints { who: string; points: string[] }
export interface GroupedPoints { run: string[]; people: PersonPoints[] }

const PERSON = /^([^:]{1,120}? \([^()]{1,40}\)): ([\s\S]+)$/

export function groupPoints(points: string[]): GroupedPoints {
  const run: string[] = []
  const byWho = new Map<string, string[]>()
  for (const p of points) {
    const m = PERSON.exec(p)
    if (!m) { run.push(p); continue }
    const list = byWho.get(m[1]) ?? []
    list.push(m[2]); byWho.set(m[1], list)
  }
  const people = [...byWho.entries()].map(([who, list]) => ({ who, points: list })).sort((a, b) => a.who.localeCompare(b.who))
  return { run, people }
}

export const pointsHeading = (n: number) => `Points from the last calculation (${n})`
export const personHeading = (p: PersonPoints) => `${p.who}: ${p.points.length === 1 ? "1 point" : `${p.points.length} points`}`
