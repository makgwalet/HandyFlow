# Card payments

The shared payment capability decided on 23 December 2026: any module that is owed money can use it. HandyFlow's own invoices are the first user. Provider: Paystack (decision D-15, 26 December 2026). Code: `platform/.../payments`. Tables: `V1525__payments.sql`.

## Switches (all off)

| Setting | Off (now) | On |
|---|---|---|
| `PAYMENTS_PROVIDER` | `NONE`: no card button, the notification address answers 404 | `PAYSTACK`. Both keys below are needed, or the server does not start |
| `BILLING_AUTO_CHARGE` | Only staff charge a saved card (Invoices, Charge card) | Charged on the due date, then 1, 3 and 5 days after the first failure |

`PAYSTACK_SECRET_KEY`: `sk_test_...` is test mode, `sk_live_...` takes real money. `PAYSTACK_WEBHOOK_SECRETS`: the webhook signing secret (`whsec_...`); two, with a comma, while one is replaced.

## Trying it in test mode

1. In the Paystack dashboard, in test mode, copy the test secret key and the test webhook signing secret into `platform/.env`, with `PAYMENTS_PROVIDER=PAYSTACK`.
2. Set the webhook address to `https://<your server>/api/v1/public/provider-payments/paystack`. On your own computer there is none; that is fine, because open payments are looked up every 5 minutes and when the payer comes back.
3. Send a draft invoice of a test company, sign in as that company, open Billing and pay with a card from Paystack's test page.
4. Then in the staff portal: charge, a refund by one person, its approval by another.

**Check in test mode before going live:** that notifications carry the `Paystack-Signature` header. The older `X-Paystack-Signature` has no time in it and is refused.

## How a payment runs

1. A row in `payment_transactions` is written first, with our own reference.
2. Then the provider is called, outside any transaction.
3. **Only the provider's own record, asked for by our reference, marks a payment as paid.** Not the browser, not the notification, not the answer to the charge. Company, invoice, amount, currency and mode must all be what we sent.
4. The owning module is told in the same transaction and puts the money against what was owed.

| What happens | What it does |
|---|---|
| Declined | FAILED, with the bank's reason |
| Timeout or server error | UNKNOWN. **Never charged again until there is an answer**; looked up every 5 minutes. Not known to the provider after 15 minutes: FAILED |
| Success after a failure | Counts. A failure after a success does not |
| Same notification again | Counted and ignored |
| Bank wants a confirmation | PENDING; the company gets a message; FAILED after 24 hours |

### The review list
Staff portal, Invoices, "Payments to look at": unknown reference, wrong amount, wrong mode, money for an invoice that was settled in the meantime, a dispute, a refund that nobody asked for here, a refund without an answer, a notification the provider's record does not confirm in 20 tries. Closing one needs a note and moves no money.

### Refunds
One person asks, another approves. If only one person can approve money, that person may; `self_approved` is set on the refund and in the audit log. A refund without an answer is never sent again by itself. When it is done, a credit note is made for it, and the invoice is not owed again.

## What is kept

A saved card is Paystack's token (encrypted), the brand and the **last four digits**, so that people can recognise it. No card number, expiry date or security code reaches HandyFlow: they are typed on Paystack's page. Notifications are kept with a list of harmless fields; everything else is replaced by `[removed]`. Requests and answers are not logged.
A card is saved only with the tick that allows later charges; who and when is kept. Saving one without an invoice costs R1.00, and its refund waits for a person like any other.

## For another module

Implement `PaymentOwner` (what a payment and a refund mean for you) and call `Payments`. Allow `payments` in your `package-info.java`. Example: `SubscriptionInvoiceOwner`. For another provider, implement `PaymentProvider`; `FakePaymentProvider` in the test sources shows the behaviour.

`paymentevents` (patch 1013 on) stays: it receives notifications for a company's **own** merchant account. This is HandyFlow's account, where the company is only known after the payment is matched. Events still has its own `PaymentGateway`; moving it here is a separate step.

## From Paystack's documentation, read on 26 December 2026

- [Webhooks](https://paystack.com/docs/v2/developer-tools/integration/webhooks): signature, retries, event names. **It describes no event id**, so ours is the event name with the id of the payment, or without one the hash of the body. **It lists no event for a failed charge**, so failures come from the answer and the lookup.
- [Charge authorization](https://paystack.com/docs/v2/payments/recurring/charge-authorization): charging a saved card, confirmation by the bank, minimum of R1.00 for the first charge
- [Transaction API](https://paystack.com/docs/api/transaction/): start, look up, charge
- [Refunds](https://paystack.com/docs/payments/refunds/) and [Refund API](https://paystack.com/docs/api/refund/): states, part refunds, only within a year of the payment
- [Errors](https://paystack.com/docs/api/errors/) and [Transaction errors](https://paystack.com/docs/api/errors/transaction/)
- [API keys](https://paystack.com/docs/v2/developer-tools/integration/api-keys), [First checkout, South Africa](https://paystack.com/docs/v2/za/payments/online/quickstart), [Test payments](https://paystack.com/docs/v2/developer-tools/integration/test-payments)

Not in the pages read, so check it in test mode: what a lookup of an unknown reference and a used reference answer exactly (both are recognised by their message or by HTTP 404), and the fields of `refund.processed`.
