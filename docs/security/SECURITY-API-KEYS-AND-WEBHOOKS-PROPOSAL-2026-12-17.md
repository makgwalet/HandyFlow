# Security API keys and webhooks: what to do (proposal, for the owner's decision)

Status: PROPOSAL. Nothing built. No code changes with this document.
Date: 2026-12-17. Written from the code as it is today.

## What exists today (facts from the code)

- **API keys live in the Security module only.** Table `security_api_keys` (hash of the key plus a 12-character prefix, scope prefixes, read-only flag, optional branch, expiry, last used, revocation with reason). Created, listed and revoked at `/api/v1/security/public-api/keys`, which needs `SECURITY_INTEGRATIONS_MANAGE`.
- **What a key may do is already narrow** (`ApiKeyAccess`): it reaches only `/api/v1/security/**`, plus read-only invoicing lists when its scope names them on purpose. Never key and webhook management, payroll, or guard credential actions. A read-only key holds `SECURITY_READ` only. A write key holds `SECURITY_READ`, `SECURITY_MANAGE` and the eight split permissions, so what an integration could do before the 0782 split it still can.
- **Branch-limited keys are refused** (the Security endpoints do not filter by branch).
- **Webhooks are Security's too:** `security_webhook_subscriptions` and `security_webhook_deliveries`, with secrets, URL rules, a send guard and a retry scheduler. Created at `/api/v1/security/public-api/webhooks`. Events are Security events and invoicing events.
- **Other modules have their own separate keys:** fleet telematics (`X-Telematics-Key`), CRM lead capture (`X-Crm-Key`), the camera motion webhook (a webhook secret). CRM also sends outbound webhooks of its own.
- **The platform audit (Stage 1) already lists the gap:** "API keys with scope prefixes (Security module only)... no OAuth client credentials, no API entitlement or quota, no versioning policy", and plans "move API keys out of the Security module" as step 7 of the shared-platform audit.

## What is wrong or risky with this

1. A customer of the Agriculture, Fuel or POS modules has no way to get an API key, and the first one who asks would be handed a key stored in the Security module's tables and governed by Security's permission.
2. Four separate key systems means four places to get hashing, expiry, revocation and logging right, and four things to explain to a customer.
3. There is no limit on how many calls a key may make, and no plan or entitlement says a tenant may use the API at all.
4. Key creation is guarded by `SECURITY_INTEGRATIONS_MANAGE`, so an owner of Agriculture alone cannot manage a key for their own module.

## Options

### Option A: leave it in Security, do nothing more now (cheapest)
Keep what is there. Tell customers the public API covers Security only. No risk to what works; no help for other modules.

### Option B: a shared platform key and webhook service, Security moves onto it (the platform plan)
A new platform component owns keys and webhook subscriptions for every module. Each module declares which routes a key may reach and which events it can send. Security becomes its first user, and keeps exactly the access it has today.

How it would be built, in order, each step behaviour-preserving and sent as its own patch:
1. **Write down the rules** in a pure class both modules use: key format, hashing, expiry, revocation, and the "a key can never reach key management" rule, with the existing Security tests moved across unchanged.
2. **Add the shared tables and service**, empty, with a migration that copies each existing Security key and webhook across with the same ids and hashes, so every key issued today keeps working with no change for its holder.
3. **Point the key filter and the Security screens at the shared service.** Old tables kept, untouched, for one release so the change can be undone.
4. **Add the first other module** (the one you choose), with its own permission and its own route list.
5. **Only then** consider rate limits and an entitlement ("this plan may use the API"), because those need prices and limits that only you can set.

Cost: several patches and a migration that moves live credentials. Risk: a mistake would cut off an integration that works today. The existing hashed keys can be copied without ever seeing the raw key, so no key has to be re-issued.

### Option C: per-module keys, each module copies the Security design
Fastest for one module, but it makes the four-systems problem worse. Not recommended.

## What I recommend

Option B, but not yet unless a customer is asking for API access in another module. If nobody is, Option A costs nothing and loses nothing. If someone is, do steps 1 and 2 first (they change no behaviour) and decide then.

## Decisions I need from you

1. **Is anyone asking for API access outside Security?** If no, I will leave this alone and move to other work. If yes, which module first?
2. **Re-issue or copy?** Copy the existing hashed keys across so no customer has to change a key (my recommendation), or re-issue every key.
3. **Limits and entitlement:** do you want the API to be a plan feature with a call limit? I will not invent the numbers; I need them from you, or I will leave it unlimited and say so on the screen.
4. **Tenant secrets:** key hashes use the platform's existing hashing. Confirm you do not want a separate secret store for webhook signing secrets (they are kept as they are now).

## What this proposal does not claim

- It does not say the current API is production-ready or conformant to any standard.
- It does not add OAuth client credentials; that is a separate, larger decision.
- It does not touch the telematics, CRM or camera keys; they stay as they are until you decide.
