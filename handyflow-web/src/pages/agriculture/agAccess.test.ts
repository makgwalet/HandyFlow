import { describe, it, expect } from "vitest"
import { readdirSync, readFileSync } from "node:fs"
import { join } from "node:path"
import { agCan, AG_AREA_PERMISSIONS } from "./agAccess"

describe("agCan (mirrors V1362)", () => {
  it("nobody with no permissions, or only read, can change anything", () => {
    for (const area of Object.keys(AG_AREA_PERMISSIONS) as (keyof typeof AG_AREA_PERMISSIONS)[]) {
      expect(agCan(area, null)).toBe(false)
      expect(agCan(area, ["AGRICULTURE_READ"])).toBe(false)
    }
  })
  it("the old MANAGE and FINANCE permissions no longer open any button by themselves (the server asks for the new ones)", () => {
    for (const area of Object.keys(AG_AREA_PERMISSIONS) as (keyof typeof AG_AREA_PERMISSIONS)[]) {
      expect(agCan(area, ["AGRICULTURE_MANAGE", "AGRICULTURE_FINANCE", "AGRICULTURE_ADMIN"])).toBe(false)
    }
  })
  it("a field worker with CAPTURE can record but not edit", () => {
    const p = ["AGRICULTURE_READ", "AGRICULTURE_CAPTURE"]
    expect(agCan("livestockCapture", p)).toBe(true)
    expect(agCan("cropCapture", p)).toBe(true)
    expect(agCan("livestock", p)).toBe(false)
    expect(agCan("crop", p)).toBe(false)
    expect(agCan("farmSetup", p)).toBe(false)
    expect(agCan("cost", p)).toBe(false)
  })
  it("livestock and crop managers can also record", () => {
    expect(agCan("livestockCapture", ["AGRICULTURE_LIVESTOCK_MANAGE"])).toBe(true)
    expect(agCan("cropCapture", ["AGRICULTURE_CROP_MANAGE"])).toBe(true)
    expect(agCan("cropCapture", ["AGRICULTURE_LIVESTOCK_MANAGE"])).toBe(false)
  })
  it("cost and sales are separate", () => {
    expect(agCan("cost", ["AGRICULTURE_COST_MANAGE"])).toBe(true)
    expect(agCan("sales", ["AGRICULTURE_COST_MANAGE"])).toBe(false)
    expect(agCan("sales", ["AGRICULTURE_SALES_MANAGE"])).toBe(true)
  })
})

describe("screens", () => {
  const files = readdirSync(__dirname).filter(f => /\.(tsx?|ts)$/.test(f) && !/\.test\./.test(f))
  const src = (f: string) => readFileSync(join(__dirname, f), "utf8")
  it("no screen asks for the old AGRICULTURE_MANAGE any more", () => {
    const bad = files.filter(f => /usePermission\("AGRICULTURE_MANAGE"\)/.test(src(f)))
    expect(bad).toEqual([])
  })
  it("every AgManage says which area it changes", () => {
    const bad = files.filter(f => /<AgManage>/.test(src(f)))
    expect(bad).toEqual([])
  })
  it("the cost, labour, equipment and sales buttons follow the split", () => {
    expect(src("AgCostLedgerTab.tsx")).toMatch(/useAgAccess\("cost"\)/)
    expect(src("AgLabourTab.tsx")).toMatch(/useAgAccess\("cost"\)/)
    expect(src("AgEquipmentFuelTab.tsx")).toMatch(/useAgAccess\("cost"\)/)
    expect(src("AgSalesTab.tsx")).toMatch(/useAgAccess\("sales"\)/)
  })
})
