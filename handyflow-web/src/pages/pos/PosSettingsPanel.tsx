// UNVERIFIED SCAFFOLD — no existing frontend Settings page was found in
// project knowledge to match conventions against. This assumes nothing
// about your API client, auth wrapper, or component library beyond plain
// fetch() + Tailwind. Replace the fetch calls with your real API client
// and re-style to match your existing Settings tabs before shipping.

import { useEffect, useState } from "react";
import PosStockSourcePanel from "./PosStockSourcePanel";

interface PosSettings {
  cashVarianceToleranceAmount: string;
  cashVarianceTolerancePct: string;
  cashVarianceCriticalAmount: string;
  cashVarianceCriticalPct: string;
  enforcePriceControl: boolean;
  accurateCashUp: boolean;
  glCashAccountCode: string;
  glRevenueAccountCode: string;
  glVatAccountCode: string;
  netRefundsInLedger: boolean;
  enforceRefundLimit: boolean;
  maxRefundWithoutManager: string;
  maxDiscountPctWithoutOverride: string;
  storeReceipts: boolean;
  allowNegativeStock: boolean;
  stockSource: "POS" | "SUPPLYCHAIN";
  multiTill?: boolean;
}

export default function PosSettingsPanel() {
  const [settings, setSettings] = useState<PosSettings | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [savedAt, setSavedAt] = useState<number | null>(null);

  function load() {
    // ASSUMPTION: bearer token read from wherever the rest of the app
    // stores it — verify against your real auth wrapper.
    const token = localStorage.getItem("accessToken");
    fetch("/api/v1/pos/settings", {
      headers: { Authorization: `Bearer ${token}` },
    })
      .then((r) => r.json())
      .then((res) => setSettings(res.data))
      .catch(() => setError("Could not load POS settings."));
  }

  useEffect(load, []);

  function updateField<K extends keyof PosSettings>(field: K, value: PosSettings[K]) {
    if (!settings) return;
    setSettings({ ...settings, [field]: value });
  }

  async function save() {
    if (!settings) return;
    setSaving(true);
    setError(null);
    try {
      const token = localStorage.getItem("accessToken");
      const res = await fetch("/api/v1/pos/settings", {
        method: "PUT",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          cashVarianceToleranceAmount: settings.cashVarianceToleranceAmount,
          cashVarianceTolerancePct: settings.cashVarianceTolerancePct,
          cashVarianceCriticalAmount: settings.cashVarianceCriticalAmount,
          cashVarianceCriticalPct: settings.cashVarianceCriticalPct,
          enforcePriceControl: settings.enforcePriceControl,
          accurateCashUp: settings.accurateCashUp,
          glCashAccountCode: settings.glCashAccountCode,
          glRevenueAccountCode: settings.glRevenueAccountCode,
          glVatAccountCode: settings.glVatAccountCode,
          netRefundsInLedger: settings.netRefundsInLedger,
          enforceRefundLimit: settings.enforceRefundLimit,
          maxRefundWithoutManager: settings.maxRefundWithoutManager,
          maxDiscountPctWithoutOverride: settings.maxDiscountPctWithoutOverride,
          storeReceipts: settings.storeReceipts,
          allowNegativeStock: settings.allowNegativeStock,
        }),
      });
      if (!res.ok) throw new Error("Save failed");
      const body = await res.json();
      setSettings(body.data);
      setSavedAt(Date.now());
    } catch {
      setError("Could not save settings — please try again.");
    } finally {
      setSaving(false);
    }
  }

  if (error && !settings) {
    return <div className="text-sm text-red-600">{error}</div>;
  }
  if (!settings) {
    return <div className="text-sm text-gray-500">Loading settings…</div>;
  }

  return (
    <div className="max-w-lg space-y-6">
      <div>
        <h3 className="text-base font-semibold text-gray-900">
          Cash-up variance alerts
        </h3>
        <p className="mt-1 text-sm text-gray-500">
          A till closing over or under by more than the amounts below
          notifies your admins. Small variances are ignored — they're
          usually just counting rounding, not a real problem.
        </p>
      </div>

      <fieldset className="space-y-4">
        <legend className="text-sm font-medium text-gray-700">
          No alert if variance is within
        </legend>
        <div className="flex gap-4">
          <label className="flex-1 text-sm">
            Flat amount (R)
            <input
              type="number"
              step="0.01"
              min="0"
              className="mt-1 block w-full rounded-md border-gray-300 shadow-sm"
              value={settings.cashVarianceToleranceAmount}
              onChange={(e) =>
                updateField("cashVarianceToleranceAmount", e.target.value)
              }
            />
          </label>
          <label className="flex-1 text-sm">
            Or % of expected cash
            <input
              type="number"
              step="0.001"
              min="0"
              max="1"
              className="mt-1 block w-full rounded-md border-gray-300 shadow-sm"
              value={settings.cashVarianceTolerancePct}
              onChange={(e) =>
                updateField("cashVarianceTolerancePct", e.target.value)
              }
            />
          </label>
        </div>
        <p className="text-xs text-gray-400">
          Whichever is greater applies. E.g. 20.00 and 0.01 (1%) means a
          till under R2,000 uses the flat R20 floor; a bigger till uses 1%
          instead.
        </p>
      </fieldset>

      <fieldset className="space-y-4">
        <legend className="text-sm font-medium text-gray-700">
          Escalate to urgent (CRITICAL) beyond
        </legend>
        <div className="flex gap-4">
          <label className="flex-1 text-sm">
            Flat amount (R)
            <input
              type="number"
              step="0.01"
              min="0"
              className="mt-1 block w-full rounded-md border-gray-300 shadow-sm"
              value={settings.cashVarianceCriticalAmount}
              onChange={(e) =>
                updateField("cashVarianceCriticalAmount", e.target.value)
              }
            />
          </label>
          <label className="flex-1 text-sm">
            Or % of expected cash
            <input
              type="number"
              step="0.001"
              min="0"
              max="1"
              className="mt-1 block w-full rounded-md border-gray-300 shadow-sm"
              value={settings.cashVarianceCriticalPct}
              onChange={(e) =>
                updateField("cashVarianceCriticalPct", e.target.value)
              }
            />
          </label>
        </div>
      </fieldset>

      <fieldset className="space-y-4">
        <legend className="text-sm font-medium text-gray-700">Ledger posting</legend>
        <p className="text-xs text-gray-400">
          When a cash session closes, its sales are posted to the ledger as one
          journal. Enter the account codes from your chart of accounts. The
          defaults are the codes POS has always used.
        </p>
        {([
          ["glCashAccountCode", "Cash and card takings account"],
          ["glRevenueAccountCode", "Sales revenue account"],
          ["glVatAccountCode", "VAT output account"],
        ] as const).map(([field, label]) => (
          <label key={field} className="block text-sm">
            {label}
            <input
              type="text"
              maxLength={20}
              className="mt-1 block w-full rounded-md border-gray-300 shadow-sm"
              value={settings[field]}
              onChange={(e) => updateField(field, e.target.value)}
            />
          </label>
        ))}
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.netRefundsInLedger}
            onChange={(e) => updateField("netRefundsInLedger", e.target.checked)}
          />
          <span>
            Take refunds off the posted sales
            <span className="block text-xs text-gray-400">
              Refunds made while a session is open are taken off that session's
              journal. Off by default; ask your accountant before turning it on.
              A sale voided or refunded after its session closed is not
              reversed automatically.
            </span>
          </span>
        </label>
      </fieldset>

      <fieldset className="space-y-4">
        <legend className="text-sm font-medium text-gray-700">Refund limit</legend>
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.enforceRefundLimit}
            onChange={(e) => updateField("enforceRefundLimit", e.target.checked)}
          />
          <span>
            Refunds above a limit need a manager
            <span className="block text-xs text-gray-400">
              A user who has the refund permission but is not a POS manager can
              refund up to the limit below. Off by default.
            </span>
          </span>
        </label>
        <label className="block text-sm">
          Largest refund without a manager
          <input
            type="number"
            step="0.01"
            min="0"
            disabled={!settings.enforceRefundLimit}
            className="mt-1 block w-full rounded-md border-gray-300 shadow-sm disabled:opacity-50"
            value={settings.maxRefundWithoutManager}
            onChange={(e) => updateField("maxRefundWithoutManager", e.target.value)}
          />
        </label>
      </fieldset>

      <fieldset className="space-y-2">
        <legend className="text-sm font-medium text-gray-700">Cash-up</legend>
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.accurateCashUp}
            onChange={(e) => updateField("accurateCashUp", e.target.checked)}
          />
          <span>
            Accurate cash-up
            <span className="block text-xs text-gray-400">
              Card and EFT sales join the open cash session, and expected cash
              counts the cash part of split sales and deducts cash refunds. This
              changes cash-up variances and what is posted to the ledger when a
              session closes, so ask your accountant before turning it on. Off
              by default.
            </span>
          </span>
        </label>
      </fieldset>

      <PosStockSourcePanel stockSource={settings.stockSource ?? "POS"} onChanged={load} />

      <fieldset className="space-y-2">
        <legend className="text-sm font-medium text-gray-700">Stock</legend>
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.allowNegativeStock}
            onChange={(e) => updateField("allowNegativeStock", e.target.checked)}
          />
          <span>
            Allow selling below zero stock
            <span className="block text-xs text-gray-400">
              Only applies once your stock is kept in Supply Chain. When off, a
              sale that would take stock below zero is refused. Off by default.
            </span>
          </span>
        </label>
      </fieldset>

      <fieldset className="space-y-2">
        <legend className="text-sm font-medium text-gray-700">Receipts</legend>
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.storeReceipts}
            onChange={(e) => updateField("storeReceipts", e.target.checked)}
          />
          <span>
            Keep a copy of each receipt and log reprints
            <span className="block text-xs text-gray-400">
              The first receipt for a sale is stored. Later requests show that
              stored copy marked as a reprint, and each one is written to the
              audit trail. Off by default; when off, receipts are built fresh
              each time.
            </span>
          </span>
        </label>
      </fieldset>

      <fieldset className="space-y-4">
        <legend className="text-sm font-medium text-gray-700">
          Price and discount control
        </legend>
        <label className="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            className="mt-1"
            checked={settings.enforcePriceControl}
            onChange={(e) => updateField("enforcePriceControl", e.target.checked)}
          />
          <span>
            Only supervisors may change a price or give a large discount
            <span className="block text-xs text-gray-400">
              When on, a seller without manager rights must sell at the
              catalogue price, and custom items need a supervisor. Off by
              default, so nothing changes until you turn it on.
            </span>
          </span>
        </label>
        <label className="block text-sm">
          Largest discount a seller may give (%)
          <input
            type="number"
            step="0.01"
            min="0"
            max="100"
            disabled={!settings.enforcePriceControl}
            className="mt-1 block w-full rounded-md border-gray-300 shadow-sm disabled:opacity-50"
            value={settings.maxDiscountPctWithoutOverride}
            onChange={(e) => updateField("maxDiscountPctWithoutOverride", e.target.value)}
          />
        </label>
      </fieldset>

      {error && <p className="text-sm text-red-600">{error}</p>}

      <div className="flex items-center gap-3">
        <button
          onClick={save}
          disabled={saving}
          className="rounded-md bg-blue-600 px-4 py-2 text-sm font-medium text-white hover:bg-blue-700 disabled:opacity-50"
        >
          {saving ? "Saving…" : "Save settings"}
        </button>
        {savedAt && (
          <span className="text-xs text-gray-400">Saved</span>
        )}
      </div>
    </div>
  );
}
