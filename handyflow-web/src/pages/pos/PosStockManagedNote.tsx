// Shown in place of the "Add Stock Item" and "New Purchase Order" buttons once a shop's stock lives in Supply Chain.
// The server refuses those actions then, so the buttons would only lead to an error.
export default function PosStockManagedNote({ what }: { what: "stock" | "orders" }) {
  const text = what === "stock"
    ? "Stock is kept in Supply Chain. Add items and change quantities there (goods receipts, stock counts)."
    : "Purchasing is done in Supply Chain."
  return (
    <div role="note" style={{ fontSize: 12, opacity: 0.8 }}>
      {text} <a href="/supply-chain">Open Supply Chain</a>
    </div>
  )
}
