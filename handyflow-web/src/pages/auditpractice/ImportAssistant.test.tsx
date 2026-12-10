// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach } from "vitest"
import { render, screen, fireEvent, cleanup } from "@testing-library/react"
import { ImportAssistant } from "./ImportAssistant"

afterEach(cleanup)
const TB = 'Account Code,Account Name,Debit,Credit\n1000,"Bank, main","15,000.00",\n2000,Creditors,,"15,000.00"'

describe("ImportAssistant", () => {
  it("maps a pasted trial balance by its headings and hands back tab-separated lines", () => {
    const onUse = vi.fn()
    render(<ImportAssistant target="TB" onUse={onUse} />)
    fireEvent.change(screen.getByLabelText("Pasted export"), { target: { value: TB } })
    expect(screen.getByText(/2 lines ready/)).toBeTruthy()
    fireEvent.click(screen.getByText("Use these lines"))
    expect(onUse).toHaveBeenCalledWith("1000\tBank, main\t15000.00\t\n2000\tCreditors\t\t15000.00")
  })

  it("lets the person change a column and shows what is wrong", () => {
    const onUse = vi.fn()
    render(<ImportAssistant target="TB" onUse={onUse} />)
    fireEvent.change(screen.getByLabelText("Pasted export"), { target: { value: "A,B,C\n1000,Bank,abc" } })
    expect(screen.getAllByText(/Choose the column/).length).toBeGreaterThan(0)
    expect((screen.getByText("Use these lines") as HTMLButtonElement).disabled).toBe(true)
    fireEvent.change(screen.getByLabelText("Column for Account code"), { target: { value: "0" } })
    fireEvent.change(screen.getByLabelText("Column for Account name"), { target: { value: "1" } })
    fireEvent.change(screen.getByLabelText("Column for Balance (debit +, credit -)"), { target: { value: "2" } })
    expect(screen.getByText(/the balance is not a number/)).toBeTruthy()
    expect(onUse).not.toHaveBeenCalled()
  })

  it("asks for the date order on journals", () => {
    const onUse = vi.fn()
    render(<ImportAssistant target="JOURNAL" onUse={onUse} />)
    fireEvent.change(screen.getByLabelText("Pasted export"), { target: { value: "Journal No,Date,Account,Description,Debit,Credit\nJ1,03/04/2026,1000,Sale,100,\nJ1,03/04/2026,4000,Sale,,100" } })
    fireEvent.change(screen.getByLabelText("Date order"), { target: { value: "MDY" } })
    fireEvent.click(screen.getByText("Use these lines"))
    expect(onUse.mock.calls[0][0].split("\n")[0]).toBe("J1\t2026-03-04\t1000\tSale\t100.00\t\t")
  })

  it("explains that Excel files must be saved as CSV", async () => {
    render(<ImportAssistant target="TB" onUse={() => {}} />)
    const file = new File(["x"], "tb.xlsx")
    fireEvent.change(screen.getByLabelText("Export file"), { target: { files: [file] } })
    await screen.findByText(/Save the sheet as CSV/)
  })
})
