import { describe, it, expect } from "vitest"
import { addCorner, FARM_KEY, farmCentreOf, areaCompareText, drawProblem, focusPoints, MAX_CORNERS, MIN_CORNERS, moveCorner, removeCorner, toBody, toLatLngs, type AreaOutline, type LatLng } from "./agOutlines.logic"

const o = (areaId: string, pts: [number, number][]): AreaOutline => ({
  areaId, name: areaId, areaType: "CAMP", status: "ACTIVE", typedHectares: null, mappedHectares: 1, updatedAt: "x",
  points: pts.map(([latitude, longitude]) => ({ latitude, longitude })),
})

describe("corners", () => {
  const a: LatLng = [1, 1], b: LatLng = [2, 2], c: LatLng = [3, 3]
  it("a click adds a corner at the end, a move replaces one, a removal drops one, and none changes the others", () => {
    expect(addCorner([a], b)).toEqual([a, b])
    expect(moveCorner([a, b, c], 1, [9, 9])).toEqual([a, [9, 9], c])
    expect(removeCorner([a, b, c], 0)).toEqual([b, c])
  })
  it("past the most corners the server accepts, a click changes nothing", () => {
    const full: LatLng[] = Array.from({ length: MAX_CORNERS }, (_, i) => [i, i] as LatLng)
    expect(addCorner(full, [0, 0])).toBe(full)
    expect(addCorner(full.slice(1), [0, 0])).toHaveLength(MAX_CORNERS)
  })
  it("the request body is latitude and longitude in order", () => {
    expect(toBody([[-26.1, 28.2], [-26.2, 28.3]])).toEqual({ points: [{ latitude: -26.1, longitude: 28.2 }, { latitude: -26.2, longitude: 28.3 }] })
    expect(toLatLngs(o("a", [[1, 2]]).points)).toEqual([[1, 2]])
  })
})

describe("limits and centre", () => {
  it("the most corners matches the server's 200 and the fewest its 3", () => { expect(MAX_CORNERS).toBe(200); expect(MIN_CORNERS).toBe(3) })
  it("the farm's GPS point centres the map only when both numbers are there", () => {
    expect(farmCentreOf(-26.1, 28.2)).toEqual([-26.1, 28.2])
    expect(farmCentreOf(null, 28.2)).toBeNull()
    expect(farmCentreOf(-26.1, null)).toBeNull()
    expect(farmCentreOf(0, 0)).toEqual([0, 0])
  })
})

describe("drawProblem", () => {
  it("asks for 3 corners and says how many there are", () => {
    expect(drawProblem([])).toBe("Click at least 3 corners (0 so far).")
    expect(drawProblem([[1, 1], [2, 2]])).toBe("Click at least 3 corners (2 so far).")
    expect(drawProblem([[1, 1], [2, 2], [3, 3]])).toBeNull()
  })
})

describe("areaCompareText", () => {
  it("shows the mapped area beside the typed size without calling any gap too big", () => {
    expect(areaCompareText(null, 12.345)).toBe("Mapped 12.35 ha. No size typed.")
    expect(areaCompareText(0, 5)).toBe("Mapped 5.00 ha. No size typed.")
    expect(areaCompareText(10, 10.001)).toBe("Mapped 10.00 ha, same as the typed 10.00 ha.")
    expect(areaCompareText(10, 10.2)).toBe("Mapped 10.20 ha, typed 10.00 ha: larger by 0.20 ha (2%).")
    expect(areaCompareText(10, 12)).toBe("Mapped 12.00 ha, typed 10.00 ha: larger by 2.00 ha (20%).")
    expect(areaCompareText(10, 7.5)).toBe("Mapped 7.50 ha, typed 10.00 ha: smaller by 2.50 ha (25%).")
  })
})

describe("focusPoints", () => {
  it("fits the saved outlines and the drawing, leaving out the saved outline that is being redrawn", () => {
    const saved = [o("a", [[1, 1], [2, 2], [3, 1]]), o("b", [[5, 5], [6, 6], [7, 5]])]
    expect(focusPoints(saved, null, [])).toHaveLength(6)
    expect(focusPoints(saved, "a", [])).toEqual([[5, 5], [6, 6], [7, 5]])
    expect(focusPoints(saved, "a", [[9, 9]])[0]).toEqual([9, 9])
    expect(focusPoints([], null, [])).toEqual([])
    const boundary = { farmId: "f", typedHectares: null, mappedHectares: 5, updatedAt: "x", points: [{ latitude: 8, longitude: 8 }, { latitude: 9, longitude: 9 }, { latitude: 8, longitude: 9 }] }
    expect(focusPoints(saved, null, [], boundary)).toHaveLength(9)
    expect(focusPoints(saved, FARM_KEY, [], boundary)).toHaveLength(6)
  })
})
