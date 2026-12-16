# POS — roles and permissions

## 1. Today

| Permission | Granted for | Used by |
|---|---|---|
| `POS_READ` | View sales, stock, reports, settings | 12 read endpoints |
| `POS_SELL` | Sell, open and close sessions, barcode, current session | 5 endpoints |
| `POS_MANAGE` | Stock, adjustments, purchase orders, **refunds**, settings | 8 endpoints |
| `POS_ADMIN` | **Void** (also open to `POS_VOID` from 0666) | 1 endpoint |
| `POS_CASHIER` | Defined in V55 | **Never checked** |
| `POS_REFUND` | Defined in V55 | **Never checked** |

Consequences: a cashier with `POS_SELL` can set any price or discount and close the day; a manager who needs to refund also gets stock and purchasing; only an admin can void.

## 2. Proposed approach

Keep the four existing permissions working. **Add** granular ones and make each check accept the old broad permission **as an alias** until roles are migrated, so no tenant loses access on release day. Enforce in service methods, not only controllers. Scope (tenant, location, till, amount) is a second check on top.

### 2.1 Permission families (from the brief, trimmed to what phases 1 and 2 need)

| Family | Permissions | Old alias |
|---|---|---|
| Sales | `POS_SALE_CREATE`, `POS_SALE_HOLD`, `POS_SALE_VOID`, `POS_SALE_DISCOUNT`, `POS_SALE_PRICE_OVERRIDE`, `POS_SALE_VIEW_ALL` | `POS_SELL` for create/hold; `POS_ADMIN` for void; `POS_MANAGE` for discount and override |
| Payments | `POS_PAYMENT_ACCEPT`, `POS_PAYMENT_REFUND`, `POS_PAYMENT_ADJUST` | `POS_SELL`, `POS_REFUND` |
| Till | `POS_TILL_OPEN`, `POS_TILL_CLOSE`, `POS_TILL_CASH_DROP`, `POS_TILL_PAID_OUT`, `POS_TILL_VARIANCE_APPROVE`, `POS_TILL_REOPEN` | `POS_CASHIER`, `POS_MANAGE` |
| Returns | `POS_RETURN_CREATE`, `POS_RETURN_APPROVE`, `POS_RETURN_WITHOUT_RECEIPT` | `POS_REFUND`, `POS_MANAGE` |
| Stock | `POS_STOCK_VIEW`, `POS_STOCK_ADJUST`, `POS_STOCK_WRITE_OFF` | `POS_READ`, `POS_MANAGE` |
| Pricing | `POS_PRICE_CREATE`, `POS_PRICE_APPROVE`, `POS_PROMOTION_PUBLISH` | `POS_MANAGE` |
| Reports | `POS_REPORT_READ`, `POS_REPORT_EXPORT`, `POS_SALES_MARGIN_READ`, `POS_AUDIT_READ` | `POS_READ` |
| Enterprise | `POS_MULTI_BRANCH_READ`, `POS_MULTI_BRANCH_MANAGE`, `POS_POLICY_MANAGE`, `POS_INTEGRATION_MANAGE` | `POS_ADMIN` |

The full 50-permission list in the brief is kept as the long-term catalogue; a permission is added only in the phase that uses it, so none is created and left unchecked like `POS_REFUND` and `POS_CASHIER` today.

### 2.2 Starting role matrix

C create/process · R read · A approve · M manage · L limited by policy · — none. "Own" means own till or shift.

| Role | Sales | Refunds | Till | Pricing | Reports | Stock | Admin |
|---|---|---|---|---|---|---|---|
| Cashier | C | L | Own | — | Own | — | — |
| Senior cashier | C | C, L | Own | L | Own | — | — |
| Shift supervisor | C | A within limit | M | L | Branch | R | — |
| Branch manager | M | A | M | A branch | Branch | M | L |
| Pricing manager | — | — | — | M | Pricing | — | — |
| Stock controller | — | — | — | — | Stock | M | — |
| Finance manager | R | R | R | R | M | R | — |
| Auditor | R | R | R | R | R | R | — |
| Owner / POS administrator | M | M | M | M | M | M | M |

Roles are bundles of permissions; the backend checks permissions and scope, never role names.

## 3. Policy limits (configurable, not in code)

| Policy | Example default | Above the limit |
|---|---|---|
| Line discount without approval | 5% | Supervisor approval |
| Transaction discount without approval | 5% | Supervisor approval |
| Refund without approval | R500 | Supervisor to a limit, then manager |
| Refund without receipt | Off | Manager only, reason required |
| Price override | Off for cashiers | Needs permission; recorded |
| Cash variance accepted | Existing tolerance settings | Existing alerts, plus approval to close |
| Till reopen | Manager only | Reason and audit |

Example numbers are from the brief and are **placeholders** for tenants to set.

## 4. Separation of duties

A user cannot approve a sensitive action they started (refund, void, discount, write-off, variance, reopen) unless an explicit, audited exception is configured. Use the platform approval engine for the request and decision, with a POS rule set per tenant.

## 5. Tests

For every permission: allowed, denied, wrong tenant, wrong location, over limit, own-transaction approval refused. Denied checks must be tested at the service layer.
