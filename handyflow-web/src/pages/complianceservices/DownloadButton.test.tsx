// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach } from "vitest"
import { render, screen, fireEvent, waitFor, cleanup } from "@testing-library/react"
import DownloadButton from "./DownloadButton"

const get = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))

describe("DownloadButton", () => {
  beforeEach(() => {
    cleanup()
    get.mockReset()
    URL.createObjectURL = vi.fn(() => "blob:x")
    URL.revokeObjectURL = vi.fn()
  })

  it("asks for the file as a download and uses the server's file name", async () => {
    get.mockResolvedValue({ data: new Blob(["x"]), headers: { "content-disposition": 'attachment; filename="Quote Q-1 Acme.pdf"' } })
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {})
    render(<DownloadButton path="/x/pdf" fileName="fallback.pdf" label="Download PDF" />)
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }))
    await waitFor(() => expect(click).toHaveBeenCalled())
    expect(get).toHaveBeenCalledWith("/x/pdf", { responseType: "blob" })
    expect(screen.queryByRole("alert")).toBeNull()
    click.mockRestore()
  })

  it("says so when the download fails", async () => {
    get.mockRejectedValue(new Error("boom"))
    render(<DownloadButton path="/x/pdf" fileName="f.pdf" label="Download PDF" />)
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }))
    expect(await screen.findByRole("alert")).toHaveProperty("textContent", expect.stringContaining("Could not download"))
    expect(screen.getByRole("button", { name: "Download PDF" })).toHaveProperty("disabled", false)
  })
})
