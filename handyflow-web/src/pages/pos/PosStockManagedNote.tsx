// Shown in place of the "Add Stock Item" and "New Purchase Order" buttons once a shop's stock lives in Supply Chain.
// The server refuses those actions then, so the buttons would only lead to an error.
import { usePermissions } from "../../hooks/usePermission"

export default function PosStockManagedNote({ what }: { what: "stock" | "orders" }) {
  // The counts section is hidden from people who cannot see counts, so the link is too. POS has no count logic of its own.
  const seesCounts = usePermissions(["SCM_READ", "SCM_COUNT", "SCM_VARIANCE_APPROVE", "SCM_ADMIN"])
  const text = what === "stock"
    ? "Stock is kept in Supply Chain. Add items and change quantities there (goods receipts, stock counts)."
    : "Purchasing is done in Supply Chain."
  return (
    <div role="note" style={{ fontSize: 12, opacity: 0.8 }}>
      {text} <a href="/supply-chain">Open Supply Chain</a>
      {what === "stock" && seesCounts && <> · <a href="/supply-chain/stock-counts">Stock counts</a></>}
    </div>
  )
}
