import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import LabelsModal from "./LabelsModal"
import { EMPTY_LABEL_FORM, labelBody, labelProblem } from "./catalogue.logic"

const post = vi.fn()
vi.mock("../../api/client", () => ({ apiClient: { get: vi.fn(), post: (...a: unknown[]) => post(...a), put: vi.fn(), delete: vi.fn() } }))
const wrap = (ui: React.ReactElement) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{ui}</QueryClientProvider>)
beforeEach(() => { post.mockReset() })
afterEach(cleanup)

describe("labels", () => {
  it("checks the form against the chosen sheet", () => {
    expect(labelProblem(EMPTY_LABEL_FORM, 3)).toBeNull()
    expect(labelProblem({ ...EMPTY_LABEL_FORM, copies: "0" }, 3)).toContain("Copies")
    expect(labelProblem({ ...EMPTY_LABEL_FORM, startAt: "22" }, 3)).toBe("The first label must be from 1 to 21.")
    expect(labelProblem({ ...EMPTY_LABEL_FORM, sheet: "L7651", startAt: "22" }, 3)).toBeNull()
    expect(labelProblem({ ...EMPTY_LABEL_FORM, copies: "100" }, 11)).toContain("1000")
  })

  it("builds the request, and only asks for VAT when the price is printed", () => {
    expect(labelBody(["a", "b"], { ...EMPTY_LABEL_FORM, copies: "2", vatInclusive: true })).toEqual({
      items: [{ itemId: "a", copies: 2 }, { itemId: "b", copies: 2 }], sheet: "L7160", showPrice: true, vatInclusive: true, startAt: 1,
    })
    expect(labelBody(["a"], { ...EMPTY_LABEL_FORM, showPrice: false, vatInclusive: true }).vatInclusive).toBe(false)
  })

  it("does not call the server when the form is wrong, and shows what is wrong", async () => {
    wrap(<LabelsModal ids={["a"]} onClose={() => {}} />)
    fireEvent.change(screen.getByLabelText("Copies of each"), { target: { value: "x" } })
    fireEvent.click(screen.getByText("Download labels"))
    expect(await screen.findByRole("alert")).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
  })

  it("asks for the PDF and closes", async () => {
    post.mockResolvedValue({ data: new Blob(["%PDF"]) })
    const close = vi.fn()
    wrap(<LabelsModal ids={["a"]} onClose={close} />)
    fireEvent.click(screen.getByText("Download labels"))
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/v1/catalogue/labels.pdf", expect.objectContaining({ sheet: "L7160" }), { responseType: "blob" }))
    await waitFor(() => expect(close).toHaveBeenCalled())
  })
})
