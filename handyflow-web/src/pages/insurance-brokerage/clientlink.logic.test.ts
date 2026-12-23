import { readFileSync } from "node:fs"
import { describe, expect, it } from "vitest"
import { LINK_DAYS, LINK_NOTE, linkAddress, linkProblem, linkRequest, owedNote, totalOwed, type PortalInvoice } from "./clientlink.logic"

const src = (p: string) => readFileSync(`${process.cwd()}/src/${p}`, "utf8")
const inv = (balance: number): PortalInvoice => ({ id: "i", invoiceNumber: "X", policyNumber: null, invoiceDate: "2026-01-01", dueDate: "2026-01-31", total: 100, amountPaid: 0, creditedAmount: 0, balance, status: "SENT" })

describe("client link form", () => {
  it("lasts 7, 30 or 90 days", () => {
    expect([...LINK_DAYS]).toEqual([7, 30, 90])
    expect(linkProblem("", 30)).toBe("")
    expect(linkProblem("", 10)).not.toBe("")
  })
  it("keeps the name short and free of identity numbers", () => {
    expect(linkProblem("x".repeat(101), 7)).not.toBe("")
    expect(linkProblem("x".repeat(100), 7)).toBe("")
    expect(linkProblem("8001015009087", 7)).not.toBe("")
    expect(linkProblem("800101 5009 087", 7)).not.toBe("")
  })
  it("sends a blank name as null", () => {
    expect(linkRequest("  ", 7)).toEqual({ label: null, days: 7, showFees: false })
    expect(linkRequest(" Ann ", 90)).toEqual({ label: "Ann", days: 90, showFees: false })
  })
  it("joins the site address and the path once", () => {
    expect(linkAddress("https://app.example.com/", "/brokerage-client/abc")).toBe("https://app.example.com/brokerage-client/abc")
  })
  it("says the address is shown once and the client can only look", () => {
    expect(LINK_NOTE).toMatch(/shown once/)
    expect(LINK_NOTE).toMatch(/only look/)
  })
})

describe("what is owing", () => {
  it("adds only open balances", () => {
    expect(totalOwed([inv(50), inv(0), inv(25)])).toBe(75)
    expect(totalOwed([inv(50), inv(-20)])).toBe(50)
    expect(owedNote([inv(0)])).toBe("Nothing is owing")
    expect(owedNote([inv(1)])).toBe("Open balance")
  })
})

describe("screens", () => {
  it("shows the address once and never keeps it in browser storage", () => {
    const s = src("pages/insurance-brokerage/ClientLinkPanel.tsx")
    expect(s).not.toMatch(/localStorage|sessionStorage/)
    expect(s).toMatch(/setAddress\(linkAddress\(window\.location\.origin, r\.path\)\)/)
    expect(s).toMatch(/usePermissions\(\["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"\]\)/)
  })
  it("the client page only reads, and has no sign-in or storage", () => {
    const s = src("pages/insurance/BrokerageClientPortalPage.tsx")
    expect(s).toMatch(/apiClient\.get\(`\/api\/public\/brokerage-client\/\$\{token\}`\)/)
    expect(s).not.toMatch(/apiClient\.(post|put|delete|patch)|localStorage|sessionStorage|FormData/)
  })
  it("is routed outside the signed-in app and is on the client screen", () => {
    expect(src("App.tsx")).toMatch(/path="\/brokerage-client\/:token" element=\{<BrokerageClientPortalPage \/>\}/)
    expect(src("pages/insurance-brokerage/ClientsTab.tsx")).toMatch(/<ClientLinkPanel clientId=\{c\.id\} \/>/)
  })
})

import { DOC_TYPES, fileProblem, fileSize, shareLabel, MAX_FILE_MB, SHARE_NOTE } from "./clientlink.logic"

describe("policy files", () => {
  it("offers the six types and 15 MB", () => {
    expect([...DOC_TYPES]).toEqual(["SCHEDULE", "CERTIFICATE", "INVOICE", "ENDORSEMENT", "VALUATION", "OTHER"])
    expect(MAX_FILE_MB).toBe(15)
  })
  it("checks size and the name", () => {
    expect(fileProblem("a.pdf", 10)).toBe("")
    expect(fileProblem("a.pdf", 0)).not.toBe("")
    expect(fileProblem("a.pdf", 15 * 1024 * 1024)).toBe("")
    expect(fileProblem("a.pdf", 15 * 1024 * 1024 + 1)).not.toBe("")
    expect(fileProblem("8001015009087.pdf", 10)).not.toBe("")
  })
  it("words sizes and sharing", () => {
    expect(fileSize(10)).toBe("1 KB")
    expect(fileSize(2 * 1024 * 1024)).toBe("2.0 MB")
    expect(shareLabel({ id: "1", docType: "OTHER", fileName: "a", sizeBytes: 1, sharedWithClient: true, uploadedName: null })).toBe("Shared with client")
    expect(shareLabel({ id: "1", docType: "OTHER", fileName: "a", sizeBytes: 1, sharedWithClient: false, uploadedName: null })).toBe("Private")
    expect(SHARE_NOTE).toMatch(/private until you share/)
  })
  it("screens: share is a separate step, client page only downloads", () => {
    const p = src("pages/insurance-brokerage/PolicyDocsPanel.tsx")
    expect(p).toMatch(/\/shared`, \{ shared: v\.shared \}/)
    expect(p).not.toMatch(/localStorage|sessionStorage/)
    expect(src("pages/insurance-brokerage/PoliciesTab.tsx")).toMatch(/<PolicyDocsPanel policyId=\{p\.id\} \/>/)
    const c = src("pages/insurance/BrokerageClientPortalPage.tsx")
    expect(c).toMatch(/brokerage-client\/\$\{token\}\/documents\/\$\{d\.id\}/)
    expect(c).not.toMatch(/apiClient\.(post|put|delete|patch)|FormData/)
  })
})

import { feeStatus, feesOutstanding, SHOW_FEES_NOTE, type PortalFee } from "./clientlink.logic"
const fee = (status: string, amount: number): PortalFee => ({ id: "f", feeType: "Admin", amount, chargedOn: "2026-01-01", reference: null, status, paidOn: null })

describe("fees on the client link", () => {
  it("asks for fees only when chosen", () => {
    expect(linkRequest("a", 7)).toEqual({ label: "a", days: 7, showFees: false })
    expect(linkRequest("a", 7, true).showFees).toBe(true)
  })
  it("adds up only charged fees", () => {
    expect(feesOutstanding([fee("CHARGED", 10), fee("PAID", 5), fee("WAIVED", 7), fee("CHARGED", 2.5)])).toBe(12.5)
    expect(feeStatus("WAIVED")).toBe("Waived")
  })
  it("says notes and waive reasons are never shown", () => { expect(SHOW_FEES_NOTE).toMatch(/waive reasons are never shown/) })
  it("screens: a checkbox on the dialog, a pill in the list, a section only when the server sent fees", () => {
    const d = src("pages/insurance-brokerage/ClientLinkPanel.tsx")
    expect(d).toMatch(/linkRequest\(label, days, fees\)/)
    expect(d).toMatch(/l\.showFees && <Pill/)
    expect(src("pages/insurance/BrokerageClientPortalPage.tsx")).toMatch(/\{data\.fees && \(<>/)
  })
})
