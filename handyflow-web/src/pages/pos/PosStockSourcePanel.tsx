// Moving a business's POS stock into Supply Chain. Four administrator-only steps, none automatic:
// check, copy balances, switch, and a way back until the first sale. Uses the app's API client, which carries the sign-in.

import { useState } from "react";
import { apiClient } from "../../api/client";

export interface CutoverFinding { code: string; blocking: boolean; message: string; count: number }
export interface CutoverRow {
  catalogueItemId: string;
  itemName: string;
  posQty: string;
  supplyChainQty: string | null;
  difference: string;
}
export interface CutoverReport {
  stockSource: "POS" | "SUPPLYCHAIN";
  readyToSwitch: boolean;
  findings: CutoverFinding[];
  rows: CutoverRow[];
}

async function call<T>(path: string, method: "GET" | "POST"): Promise<{ message?: string; data: T }> {
  try {
    const res = await apiClient.request({ url: `/api/v1/pos/stock-cutover/${path}`, method })
    return res.data
  } catch (e) {
    const msg = (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message
    throw new Error(msg || "That did not work.")
  }
}

export default function PosStockSourcePanel({
  stockSource,
  onChanged,
}: {
  stockSource: "POS" | "SUPPLYCHAIN";
  onChanged: () => void;
}) {
  const [report, setReport] = useState<CutoverReport | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState<string | null>(null);

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    setNote(null);
    try {
      await action();
    } catch (e) {
      setError(e instanceof Error ? e.message : "That did not work.");
    } finally {
      setBusy(false);
    }
  }

  const check = () => run(async () => setReport((await call<CutoverReport>("report", "GET")).data));

  const copy = () =>
    run(async () => {
      const r = (await call<{ applied: number; alreadyDone: number; conflicts: number }>("copy-balances", "POST")).data;
      setNote(
        `${r.applied} item(s) copied, ${r.alreadyDone} already copied` +
          (r.conflicts ? `, ${r.conflicts} left alone because Supply Chain already holds stock for them.` : "."),
      );
      setReport((await call<CutoverReport>("report", "GET")).data);
    });

  const switchNow = () => {
    if (!window.confirm("Start selling from Supply Chain stock? Do this while the shop is closed.")) return;
    return run(async () => {
      await call<CutoverReport>("switch", "POST");
      setReport(null);
      onChanged();
    });
  };

  const revert = () => {
    if (!window.confirm("Go back to POS's own stock?")) return;
    return run(async () => {
      await call<CutoverReport>("revert", "POST");
      setReport(null);
      onChanged();
    });
  };

  return (
    <fieldset className="space-y-3">
      <legend className="text-sm font-medium text-gray-700">Where stock is kept</legend>

      {stockSource === "SUPPLYCHAIN" ? (
        <>
          <p className="text-sm text-gray-600">
            Sales take stock from Supply Chain. Stock is added and counted there; POS adjustments and purchase
            orders are switched off.
          </p>
          <button type="button" className="rounded border px-3 py-1 text-sm" disabled={busy} onClick={revert}>
            Go back to POS stock
          </button>
          <p className="text-xs text-gray-400">Only possible until the first sale, refund or void has used Supply Chain stock.</p>
        </>
      ) : (
        <>
          <p className="text-sm text-gray-600">
            Sales take stock from POS's own stock list. You can move it into Supply Chain so there is one stock
            balance for the business.
          </p>
          <div className="flex gap-2">
            <button type="button" className="rounded border px-3 py-1 text-sm" disabled={busy} onClick={check}>
              Check readiness
            </button>
            {report && (
              <button type="button" className="rounded border px-3 py-1 text-sm" disabled={busy} onClick={copy}>
                Copy balances to Supply Chain
              </button>
            )}
            {report && (
              <button
                type="button"
                className="rounded bg-gray-900 px-3 py-1 text-sm text-white disabled:opacity-40"
                disabled={busy || !report.readyToSwitch}
                onClick={switchNow}
              >
                Switch to Supply Chain stock
              </button>
            )}
          </div>

          {report && report.findings.length === 0 && (
            <p className="text-sm text-green-700">Nothing is in the way.</p>
          )}
          {report && report.findings.length > 0 && (
            <ul className="space-y-1 text-sm">
              {report.findings.map((f) => (
                <li key={f.code} className={f.blocking ? "text-red-700" : "text-gray-600"}>
                  {f.message}
                </li>
              ))}
            </ul>
          )}
          {report && report.rows.length > 0 && (
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="text-gray-500">
                  <th className="py-1">Item</th>
                  <th>POS</th>
                  <th>Supply Chain</th>
                  <th>Difference</th>
                </tr>
              </thead>
              <tbody>
                {report.rows.map((r) => (
                  <tr key={r.catalogueItemId} className="border-t">
                    <td className="py-1">{r.itemName}</td>
                    <td>{r.posQty}</td>
                    <td>{r.supplyChainQty ?? "none"}</td>
                    <td>{r.difference}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}

      {note && <p className="text-sm text-gray-700">{note}</p>}
      {error && <p className="text-sm text-red-600">{error}</p>}
    </fieldset>
  );
}
