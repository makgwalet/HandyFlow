// @vitest-environment jsdom
import { afterEach, beforeEach, describe, it, expect, vi } from "vitest"
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"

const get = vi.fn(), post = vi.fn(), del = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: {
  get: (...a: unknown[]) => get(...a), post: (...a: unknown[]) => post(...a), delete: (...a: unknown[]) => del(...a) } }))
import JournalAttachments from "./JournalAttachments"

const doc = { id: "a1", fileName: "invoice.pdf", contentType: "application/pdf", sizeBytes: 2048, uploadedAt: "2026-11-01T00:00:00Z" }
const show = (status = "DRAFT", canManage = true) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <JournalAttachments journalId="j1" status={status} canManage={canManage} /></QueryClientProvider>)

beforeEach(() => {
  get.mockReset(); post.mockReset(); del.mockReset()
  get.mockResolvedValue({ data: { data: [doc] } })
  post.mockResolvedValue({ data: {} }); del.mockResolvedValue({ data: {} })
})
afterEach(cleanup)

describe("JournalAttachments", () => {
  it("lists the documents with their size", async () => {
    show()
    expect(await screen.findByText("invoice.pdf")).toBeTruthy()
    expect(screen.getByText("2 KB")).toBeTruthy()
    expect(get).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/j1/attachments")
  })

  it("says so when there are none", async () => {
    get.mockResolvedValue({ data: { data: [] } })
    show()
    expect(await screen.findByText("No documents attached.")).toBeTruthy()
  })

  it("sends a chosen file as multipart", async () => {
    show("POSTED")
    await screen.findByText("invoice.pdf")
    const file = new File(["x"], "proof.pdf", { type: "application/pdf" })
    fireEvent.change(screen.getByLabelText("Attach a document"), { target: { files: [file] } })
    await waitFor(() => expect(post).toHaveBeenCalled())
    expect(post.mock.calls[0][0]).toBe("/api/v1/accounting/journal-entries/j1/attachments")
    expect(post.mock.calls[0][1] instanceof FormData).toBe(true)
  })

  it("refuses a bad file before sending and says why", async () => {
    show()
    await screen.findByText("invoice.pdf")
    const file = new File(["x"], "virus.exe", { type: "application/x-msdownload" })
    fireEvent.change(screen.getByLabelText("Attach a document"), { target: { files: [file] } })
    expect((await screen.findByRole("alert")).textContent).toContain("Attach a PDF")
    expect(post).not.toHaveBeenCalled()
  })

  it("shows the server's reason when attaching fails", async () => {
    post.mockRejectedValue({ response: { data: { message: "The file is larger than 5 MB." } } })
    show()
    await screen.findByText("invoice.pdf")
    fireEvent.change(screen.getByLabelText("Attach a document"), { target: { files: [new File(["x"], "a.pdf", { type: "application/pdf" })] } })
    expect((await screen.findByRole("alert")).textContent).toContain("larger than 5 MB")
  })

  it("removes a document from a draft", async () => {
    show("DRAFT")
    fireEvent.click(await screen.findByLabelText("Remove invoice.pdf"))
    await waitFor(() => expect(del).toHaveBeenCalledWith("/api/v1/accounting/journal-entries/j1/attachments/a1"))
  })

  it("offers no removal on a posted journal, and explains", async () => {
    show("POSTED")
    await screen.findByText("invoice.pdf")
    expect(screen.queryByLabelText("Remove invoice.pdf")).toBeNull()
    expect(screen.getByText(/kept as part of the record/)).toBeTruthy()
  })

  it("hides attach and remove without manage permission but still downloads", async () => {
    show("DRAFT", false)
    await screen.findByText("invoice.pdf")
    expect(screen.queryByLabelText("Attach a document")).toBeNull()
    expect(screen.queryByLabelText("Remove invoice.pdf")).toBeNull()
    expect(screen.getByLabelText("Download invoice.pdf")).toBeTruthy()
  })

  it("tells the person when the list cannot be loaded", async () => {
    get.mockRejectedValue(new Error("x"))
    show()
    expect((await screen.findByRole("alert")).textContent).toContain("could not be loaded")
  })
})
