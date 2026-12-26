import { describe, expect, it } from "vitest"
import {
  canOpenJobCards, hoursProblem, jobActions, newCardProblem, progressText, reasonProblem, rightsOf, sortCards, statusLabel, type JobCardStatus,
} from "./agJobCards.logic"

const worker = rightsOf(["AGRICULTURE_READ", "AGRICULTURE_TASK_EXECUTE"])
const boss = rightsOf(["AGRICULTURE_READ", "AGRICULTURE_TASK_MANAGE"])
const card = (status: JobCardStatus, assignedTo: string | null = "w1") => ({ status, assignedTo })

describe("rights", () => {
  it("reads the two job card rights", () => {
    expect(worker).toEqual({ manage: false, execute: true })
    expect(boss).toEqual({ manage: true, execute: false })
    expect(canOpenJobCards(worker)).toBe(true)
    expect(canOpenJobCards(rightsOf(["AGRICULTURE_READ"]))).toBe(false)
    expect(canOpenJobCards(rightsOf(null))).toBe(false)
  })
})

describe("jobActions", () => {
  it("a worker starts, ticks, adds hours and photos and hands in their own card, and nothing else", () => {
    expect(jobActions(card("ASSIGNED"), worker, "w1")).toEqual(["start", "tick", "addHours", "submit", "addPhoto"])
    expect(jobActions(card("IN_PROGRESS"), worker, "w1")).toEqual(["tick", "addHours", "submit", "addPhoto"])
  })
  it("a worker is offered nothing on someone else's card", () => {
    expect(jobActions(card("IN_PROGRESS", "w2"), worker, "w1")).toEqual([])
    expect(jobActions(card("SUBMITTED", "w2"), worker, "w1")).toEqual([])
  })
  it("a worker is offered nothing once a card is handed in, except a photo", () => {
    expect(jobActions(card("SUBMITTED"), worker, "w1")).toEqual(["addPhoto"])
  })
  it("a supervisor can approve or send back a handed-in card of someone else, never approve their own work", () => {
    expect(jobActions(card("SUBMITTED"), boss, "b1")).toEqual(["addPhoto", "approve", "sendBack", "cancel"])
    expect(jobActions(card("SUBMITTED", "b1"), boss, "b1")).toEqual(["addPhoto", "sendBack", "cancel"])
  })
  it("a supervisor sets up, gives out and cancels an open card but has no work buttons until it is given out", () => {
    expect(jobActions(card("OPEN", null), boss, "b1")).toEqual(["edit", "assign", "addStep", "addPhoto", "cancel"])
  })
  it("an approved or cancelled card offers nothing to anyone", () => {
    for (const s of ["APPROVED", "CANCELLED"] as const) {
      expect(jobActions(card(s), boss, "b1")).toEqual([])
      expect(jobActions(card(s), worker, "w1")).toEqual([])
    }
  })
  it("someone with no job card right is offered nothing", () => {
    expect(jobActions(card("IN_PROGRESS"), rightsOf(["AGRICULTURE_READ"]), "w1")).toEqual([])
  })
  it("a person with no known id is not treated as the worker", () => {
    expect(jobActions(card("ASSIGNED", null), worker, null)).toEqual([])
  })
})

describe("text and checks", () => {
  it("labels", () => {
    expect(statusLabel("SUBMITTED")).toBe("Handed in")
    expect(statusLabel("WEIRD")).toBe("WEIRD")
    expect(progressText({ itemsTotal: 0, itemsDone: 0 })).toBe("No steps")
    expect(progressText({ itemsTotal: 5, itemsDone: 3 })).toBe("3 of 5 steps")
  })
  it("a new card needs a title within the limits", () => {
    expect(newCardProblem({ title: " ", instructions: "" })).not.toBeNull()
    expect(newCardProblem({ title: "x".repeat(201), instructions: "" })).not.toBeNull()
    expect(newCardProblem({ title: "Fix fence", instructions: "x".repeat(2001) })).not.toBeNull()
    expect(newCardProblem({ title: "Fix fence", instructions: "" })).toBeNull()
  })
  it("hours", () => {
    const today = "2026-12-26"
    expect(hoursProblem("", today, today)).not.toBeNull()
    expect(hoursProblem("0", today, today)).not.toBeNull()
    expect(hoursProblem("0.004", today, today)).not.toBeNull()
    expect(hoursProblem("24.5", today, today)).not.toBeNull()
    expect(hoursProblem("7.5", "2026-12-27", today)).not.toBeNull()
    expect(hoursProblem("7.5", "", today)).not.toBeNull()
    expect(hoursProblem("7.5", today, today)).toBeNull()
    expect(hoursProblem("24", today, today)).toBeNull()
  })
  it("a reason is required", () => {
    expect(reasonProblem("  ")).not.toBeNull()
    expect(reasonProblem("x".repeat(501))).not.toBeNull()
    expect(reasonProblem("Gate open")).toBeNull()
  })
  it("sorts handed-in cards first, then overdue, then by due date, finished last", () => {
    const rows = [
      { title: "d", status: "APPROVED" as JobCardStatus, overdue: false, dueDate: "2026-12-01" },
      { title: "c", status: "IN_PROGRESS" as JobCardStatus, overdue: false, dueDate: null },
      { title: "b", status: "IN_PROGRESS" as JobCardStatus, overdue: true, dueDate: "2026-12-20" },
      { title: "a", status: "SUBMITTED" as JobCardStatus, overdue: false, dueDate: "2026-12-30" },
      { title: "e", status: "ASSIGNED" as JobCardStatus, overdue: false, dueDate: "2026-12-28" },
    ]
    expect(sortCards(rows).map(r => r.title)).toEqual(["a", "b", "e", "c", "d"])
  })
})
