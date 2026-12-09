// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import ImportBatchModal from "./ImportBatchModal"

const api = vi.hoisted(() => ({ post: vi.fn() }))
vi.mock("../../api/client", () => ({ apiClient: api }))

const CSV = "Account Number,Debtor Name,Amount,Cell\nA1,Ann Smith,R1 500.00,0821234567\nA2,Bob Jones,200,0831112222"
const ok = { count: 2, total: 1700, statedCount: 2, statedTotal: 1700, countMatches: true, totalMatches: true, problems: [], canPlace: true }

function mount() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ImportBatchModal clientId="c1" onClose={() => {}} /></QueryClientProvider>)
}
const paste = (v: string) => fireEvent.change(screen.getByLabelText(/Or paste the rows/), { target: { value: v } })

describe("ImportBatchModal", () => {
  beforeEach(() => api.post.mockReset())
  afterEach(() => cleanup())

  it("reads the rows and will not check a file with no amount column", () => {
    mount()
    paste("Name,Phone\nAnn,082")
    expect(screen.getByText(/Missing column: amount/)).toBeTruthy()
    expect((screen.getByText("Check the file") as HTMLButtonElement).disabled).toBe(true)
  })

  it("sends the rows to be checked and only allows placing when nothing blocks it", async () => {
    api.post.mockResolvedValueOnce({ data: ok })
    mount()
    paste(CSV)
    expect(screen.getByText(/2 rows read/)).toBeTruthy()
    expect((screen.getByRole("button", { name: /^Place/ }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText(/Accounts, per client/), { target: { value: "2" } })
    fireEvent.change(screen.getByLabelText(/Total, per client/), { target: { value: "1700" } })
    fireEvent.click(screen.getByText("Check the file"))
    expect(await screen.findByText(/The total matches the client's note/)).toBeTruthy()
    const sent = api.post.mock.calls[0]
    expect(sent[0]).toMatch(/placement-batches\/preview$/)
    expect(sent[1]).toMatchObject({ statedCount: 2, statedTotal: 1700 })
    expect(sent[1].lines[0]).toMatchObject({ accountReference: "A1", debtorName: "Ann Smith", originalDebtAmount: 1500 })
    expect((screen.getByRole("button", { name: /^Place 2/ }) as HTMLButtonElement).disabled).toBe(false)
  })

  it("shows what is wrong and keeps placing switched off", async () => {
    api.post.mockResolvedValueOnce({ data: { count: 2, total: 1700, statedCount: 3, statedTotal: null, countMatches: false, totalMatches: null, canPlace: false,
      problems: [{ row: 2, severity: "ERROR", message: "Account reference A1 is already placed for this client." }, { row: 1, severity: "WARNING", message: "There is no email, phone or address, so the debtor cannot be contacted." }] } })
    mount()
    paste(CSV)
    fireEvent.click(screen.getByText("Check the file"))
    expect(await screen.findByText(/Row 2: Account reference A1 is already placed/)).toBeTruthy()
    expect(screen.getByText(/the client's note says 3/)).toBeTruthy()
    expect(screen.getByText(/1 thing worth a look/)).toBeTruthy()
    expect((screen.getByRole("button", { name: /^Place/ }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("places with verification switched on", async () => {
    api.post.mockResolvedValueOnce({ data: ok }).mockResolvedValueOnce({ data: {} })
    mount()
    paste(CSV)
    fireEvent.click(screen.getByText("Check the file"))
    await screen.findByText(/No problems stop this batch/)
    fireEvent.click(screen.getByRole("button", { name: /^Place 2/ }))
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(2))
    expect(api.post.mock.calls[1][0]).toMatch(/placement-batches$/)
    expect(api.post.mock.calls[1][1]).toMatchObject({ verify: true })
  })

  it("changing the file clears an earlier result", async () => {
    api.post.mockResolvedValueOnce({ data: ok })
    mount()
    paste(CSV)
    fireEvent.click(screen.getByText("Check the file"))
    await screen.findByText(/No problems stop this batch/)
    paste(CSV + "\nA3,Cy,5,0840000000")
    expect(screen.queryByText(/No problems stop this batch/)).toBeNull()
  })
})
