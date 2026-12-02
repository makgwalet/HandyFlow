# Creative: data model

Generated 2 December 2026 from the migration files (`platform/src/main/resources/db/migration`). 25 tables with the `cre_` prefix. Every table carries `tenant_id` (the company) and every repository query filters on it. Money columns exclude VAT. Timestamps are UTC `TIMESTAMP`. Rows are rarely hard-deleted: jobs, assets and others use `deleted_at`.

## 1. Relationships

```
customer (CRM, by id, no foreign key) ---< cre_enquiries --- converts to --> cre_jobs
cre_jobs ---< cre_job_briefs (1:1)
cre_jobs ---< cre_proofs ---< cre_proof_comments
                       `---< cre_proof_approvers (staging before send)   proof.approval_request_id --> approvals engine
cre_jobs ---< cre_deliverables
cre_jobs ---< cre_milestones ---< cre_tasks >--- cre_jobs
cre_jobs ---< cre_time_entries     (task_id optional)
cre_jobs ---< cre_job_costs
cre_jobs ---< cre_freelancers ---< cre_freelancer_entries
                            `---< cre_freelancer_documents
cre_jobs ---< cre_revisions, cre_scope_changes
cre_jobs ---< cre_delivery_packages ---< cre_delivery_items   (items point at deliverables or asset versions)
cre_jobs --- 0..1 --- cre_job_portals          (one working client link)
cre_assets ---< cre_asset_versions
cre_retainers ---< cre_retainer_periods ; cre_jobs.retainer_id --> cre_retainers
cre_job_templates ---< cre_template_items
```

Not Creative tables, but used: `role_templates`, `role_template_permissions`, `tenant_role_template_seeds` (V1042, identity), `permissions` and `role_permissions` (CREATIVE_* rows), and the approvals engine's tables.

## 2. Design rules visible in the schema

| Rule | How it is enforced |
|---|---|
| Proof version numbers unique per job | unique (job, version) |
| Asset versions immutable and unique | columns not updatable; unique (asset, version_number) |
| Revision round unique per job | unique (job, round) |
| One retainer invoice per month | unique (retainer, month) |
| One working client link per job | partial unique index on job where not withdrawn; token unique |
| Non-rand freelancer needs an exchange rate | CHECK constraint |
| Concurrency | `version` column (`@Version`) on mutable entities |
| Storage | rows hold `storage_key`, `checksum`, `file_size`, never file bytes (older proofs may still hold base64 in `file_url`) |

## 3. Migrations, in order

| Version | File | What it does |
|---|---|---|
| V35 | creative_module | jobs, proofs, comments, deliverables, base permissions |
| V139 | creative_notifications | reminder and overdue flags |
| V140 | creative_comment_timecode | video timecode on comments |
| V141 | creative_comment_annotation | pin position on comments |
| V142 | creative_multi_stakeholder_approval | approver staging |
| V247 | add_cre_proof_approval_request | link proof to approvals engine |
| V1029 | creative_file_storage | storage key, checksum, file size |
| V1030 | creative_job_quote | quote link and promised scope on job |
| V1031 | creative_enquiries_and_briefs | enquiries, structured briefs |
| V1032 | creative_work_plan | milestones, tasks |
| V1033 | creative_time_and_costs | time entries, other costs, default rate |
| V1034 | creative_revisions_and_scope_changes | revision rounds, scope changes |
| V1035 | creative_asset_library | assets, asset versions |
| V1036 | creative_delivery_packages | delivery packages and items |
| V1037 | creative_retainers | retainers, periods, job link |
| V1038 | creative_finance_permission | CREATIVE_FINANCE and grants |
| V1039 | creative_job_templates | templates and items |
| V1040 | creative_client_portal | client page links |
| V1041 | creative_freelancers | freelancers, entries, documents, billable flag |
| V1042 | role_templates | starting-role definitions and seeding (identity, not a `cre_` table) |
| V1043 | creative_produce_and_client_permissions | CREATIVE_PRODUCE, CREATIVE_CLIENT, template move |

Check for number clashes with any other branch before applying (V1024 to V1043 were allocated across several patches). None of these migrations has been run in the environment where this page was written; run them on a scratch copy of the database first.

## 4. Tables and columns

### `cre_asset_versions` (created in V1035)

```sql
id             UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
asset_id       UUID         NOT NULL REFERENCES cre_assets(id) ON DELETE CASCADE
version_number INT          NOT NULL CHECK (version_number > 0)
storage_key    VARCHAR(500) NOT NULL
checksum       VARCHAR(64)  NOT NULL
file_name      VARCHAR(255) NOT NULL
content_type   VARCHAR(100) NOT NULL
file_size      BIGINT       NOT NULL CHECK (file_size > 0)
note           VARCHAR(1000)
uploaded_by    UUID         REFERENCES users(id)
created_at     TIMESTAMP    NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_asset_versions PRIMARY KEY (id)
CONSTRAINT uq_cre_asset_version UNIQUE (asset_id, version_number)
```

### `cre_assets` (created in V1035)

```sql
id              UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
name            VARCHAR(255) NOT NULL
description     VARCHAR(2000)
kind            VARCHAR(20)  NOT NULL CHECK (kind IN ('IMAGE','VIDEO','DOCUMENT'))
tags            VARCHAR(500)
job_id          UUID         REFERENCES cre_jobs(id) ON DELETE SET NULL
customer_id     UUID
current_version INT          NOT NULL DEFAULT 1
created_by      UUID         REFERENCES users(id)
created_at      TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at      TIMESTAMP    NOT NULL DEFAULT NOW()
deleted_at      TIMESTAMP
version         BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_assets PRIMARY KEY (id)
```

### `cre_deliverables` (created in V35)

```sql
id          UUID        NOT NULL DEFAULT gen_random_uuid()
job_id      UUID        NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
tenant_id   UUID        NOT NULL
file_url    TEXT        NOT NULL
file_name   VARCHAR(255) NOT NULL
file_type   VARCHAR(50)
file_size   BIGINT
notes       TEXT
uploaded_by UUID REFERENCES users(id)
created_at  TIMESTAMP   NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_deliverables PRIMARY KEY (id)
```

Added later:
- `V1029: storage_key TEXT, ADD COLUMN IF NOT EXISTS checksum VARCHAR(64)`

### `cre_delivery_items` (created in V1036)

```sql
id             UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
package_id     UUID         NOT NULL REFERENCES cre_delivery_packages(id) ON DELETE CASCADE
deliverable_id UUID
asset_id       UUID
asset_version  INT
storage_key    VARCHAR(500) NOT NULL
file_name      VARCHAR(255) NOT NULL
file_size      BIGINT       NOT NULL
checksum       VARCHAR(64)
sort_order     INT          NOT NULL DEFAULT 0
CONSTRAINT pk_cre_delivery_items PRIMARY KEY (id)
CONSTRAINT ck_cre_delivery_item_source CHECK (
(deliverable_id IS NOT NULL AND asset_id IS NULL AND asset_version IS NULL)
OR (deliverable_id IS NULL AND asset_id IS NOT NULL AND asset_version IS NOT NULL))
```

### `cre_delivery_packages` (created in V1036)

```sql
id                 UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id          UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id             UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
title              VARCHAR(255) NOT NULL
message            VARCHAR(2000)
token              VARCHAR(64)  NOT NULL
expires_at         TIMESTAMP    NOT NULL
revoked_at         TIMESTAMP
recipient_name     VARCHAR(255)
recipient_email    VARCHAR(255)
sent_at            TIMESTAMP
download_count     INT          NOT NULL DEFAULT 0
last_downloaded_at TIMESTAMP
created_by         UUID         REFERENCES users(id)
created_at         TIMESTAMP    NOT NULL DEFAULT NOW()
version            BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_delivery_packages PRIMARY KEY (id)
CONSTRAINT uq_cre_delivery_token UNIQUE (token)
```

### `cre_enquiries` (created in V1031)

```sql
id            UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id     UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
customer_id   UUID         REFERENCES customers(id) ON DELETE SET NULL
contact_name  VARCHAR(255) NOT NULL
contact_email VARCHAR(255)
contact_phone VARCHAR(50)
subject       VARCHAR(255) NOT NULL
job_type      VARCHAR(50)  NOT NULL DEFAULT 'OTHER'
message       TEXT
source        VARCHAR(50)
status        VARCHAR(20)  NOT NULL DEFAULT 'NEW' CHECK (status IN ('NEW','CONVERTED','LOST'))
lost_reason   TEXT
job_id        UUID         REFERENCES cre_jobs(id) ON DELETE SET NULL
created_by    UUID         REFERENCES users(id)
created_at    TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at    TIMESTAMP    NOT NULL DEFAULT NOW()
deleted_at    TIMESTAMP
version       BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_enquiries PRIMARY KEY (id)
```

### `cre_freelancer_documents` (created in V1041)

```sql
id            UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
freelancer_id UUID          NOT NULL REFERENCES cre_freelancers(id) ON DELETE CASCADE
file_name     VARCHAR(255)  NOT NULL
storage_key   VARCHAR(500)  NOT NULL
file_size     BIGINT        NOT NULL
checksum      VARCHAR(64)
uploaded_by   UUID          REFERENCES users(id)
uploaded_at   TIMESTAMP     NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_freelancer_documents PRIMARY KEY (id)
```

### `cre_freelancer_entries` (created in V1041)

```sql
id            UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
freelancer_id UUID          NOT NULL REFERENCES cre_freelancers(id) ON DELETE CASCADE
job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
work_date     DATE          NOT NULL
units         NUMERIC(7,2)  NOT NULL CHECK (units > 0 AND units <= 1000)
description   VARCHAR(500)
billable      BOOLEAN       NOT NULL DEFAULT TRUE
approved      BOOLEAN       NOT NULL DEFAULT FALSE
approved_by   UUID          REFERENCES users(id)
approved_at   TIMESTAMP
approved_rate NUMERIC(12,2)
approved_fx   NUMERIC(14,6)
created_by    UUID          REFERENCES users(id)
created_at    TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at    TIMESTAMP     NOT NULL DEFAULT NOW()
version       BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_freelancer_entries PRIMARY KEY (id)
CONSTRAINT ck_cre_freelancer_entry_approved CHECK (approved = FALSE OR (approved_rate IS NOT NULL AND approved_fx IS NOT NULL))
```

### `cre_freelancers` (created in V1041)

```sql
id            UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
name          VARCHAR(255)  NOT NULL
skill         VARCHAR(100)
rate_type     VARCHAR(10)   NOT NULL CHECK (rate_type IN ('HOURLY', 'DAILY'))
rate          NUMERIC(12,2) NOT NULL CHECK (rate >= 0)
currency      CHAR(3)       NOT NULL DEFAULT 'ZAR'
exchange_rate NUMERIC(14,6)
notes         VARCHAR(1000)
created_by    UUID          REFERENCES users(id)
created_at    TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at    TIMESTAMP     NOT NULL DEFAULT NOW()
version       BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_freelancers PRIMARY KEY (id)
CONSTRAINT ck_cre_freelancer_fx CHECK (currency = 'ZAR' OR (exchange_rate IS NOT NULL AND exchange_rate > 0))
```

### `cre_job_briefs` (created in V1031)

```sql
job_id          UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
objectives      TEXT
target_audience TEXT
key_message     TEXT
tone            TEXT
deliverables    TEXT
reference_notes TEXT
constraints     TEXT
approver_name   VARCHAR(255)
approver_email  VARCHAR(255)
updated_by      UUID         REFERENCES users(id)
updated_at      TIMESTAMP    NOT NULL DEFAULT NOW()
version         BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_job_briefs PRIMARY KEY (job_id)
```

### `cre_job_costs` (created in V1033)

```sql
id          UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id   UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id      UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
description VARCHAR(255)  NOT NULL
supplier    VARCHAR(255)
amount      NUMERIC(12,2) NOT NULL CHECK (amount >= 0)
cost_date   DATE          NOT NULL
created_by  UUID          REFERENCES users(id)
created_at  TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at  TIMESTAMP     NOT NULL DEFAULT NOW()
version     BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_job_costs PRIMARY KEY (id)
```

### `cre_job_portals` (created in V1040)

```sql
id             UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id      UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id         UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
token          VARCHAR(64)  NOT NULL
expires_at     TIMESTAMP    NOT NULL
revoked_at     TIMESTAMP
allow_actions  BOOLEAN      NOT NULL DEFAULT FALSE
show_comments  BOOLEAN      NOT NULL DEFAULT FALSE
view_count     INT          NOT NULL DEFAULT 0
last_viewed_at TIMESTAMP
created_by     UUID         REFERENCES users(id)
created_at     TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at     TIMESTAMP    NOT NULL DEFAULT NOW()
version        BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_job_portals PRIMARY KEY (id)
CONSTRAINT uq_cre_job_portal_token UNIQUE (token)
```

### `cre_job_templates` (created in V1039)

```sql
id          UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id   UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
name        VARCHAR(255) NOT NULL
job_type    VARCHAR(50)
description VARCHAR(2000)
created_by  UUID         REFERENCES users(id)
created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
version     BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_job_templates PRIMARY KEY (id)
```

### `cre_jobs` (created in V35)

```sql
id              UUID        NOT NULL DEFAULT gen_random_uuid()
tenant_id       UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
customer_id     UUID        REFERENCES customers(id) ON DELETE SET NULL
client_name     VARCHAR(255) NOT NULL
client_email    VARCHAR(255)
title           VARCHAR(255) NOT NULL
job_type        VARCHAR(50)  NOT NULL DEFAULT 'OTHER'
CHECK (job_type IN (
'LOGO','SOCIAL_MEDIA','VIDEO','PHOTOGRAPHY','PRINT'
'WEB_DESIGN','ANIMATION','COPYWRITING','BRANDING'
'ILLUSTRATION','PACKAGING','PRESENTATION','OTHER'
))
description     TEXT
brief           TEXT
status          VARCHAR(30)  NOT NULL DEFAULT 'BRIEFING'
CHECK (status IN (
'BRIEFING','IN_PROGRESS','AWAITING_APPROVAL'
'IN_REVISION','APPROVED','DELIVERED','INVOICED','CANCELLED'
))
priority        VARCHAR(10)  NOT NULL DEFAULT 'NORMAL'
CHECK (priority IN ('LOW','NORMAL','HIGH','URGENT'))
due_date        DATE
budget          NUMERIC(12,2)
quoted_amount   NUMERIC(12,2)
invoice_id      UUID
notes           TEXT
assigned_to     UUID REFERENCES users(id)
created_by      UUID REFERENCES users(id)
created_at      TIMESTAMP NOT NULL DEFAULT NOW()
updated_at      TIMESTAMP NOT NULL DEFAULT NOW()
deleted_at      TIMESTAMP
version         BIGINT NOT NULL DEFAULT 0
CONSTRAINT pk_cre_jobs PRIMARY KEY (id)
```

Added later:
- `V139: overdue_alert_sent_at TIMESTAMP`
- `V1030: quote_id UUID, ADD COLUMN IF NOT EXISTS quote_number VARCHAR(50), ADD COLUMN IF NOT EXISTS inclusions TEXT, ADD COLUMN IF NOT EXISTS exclusions TEXT, ADD COLUMN IF NOT EXISTS included_revisions INT`
- `V1033: default_hourly_rate NUMERIC(10,2)`
- `V1037: retainer_id UUID REFERENCES cre_retainers(id) ON DELETE SET NULL`

### `cre_milestones` (created in V1032)

```sql
id           UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id    UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id       UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
title        VARCHAR(255) NOT NULL
due_date     DATE
status       VARCHAR(10)  NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','DONE'))
completed_at TIMESTAMP
sort_order   INT          NOT NULL DEFAULT 0
created_by   UUID         REFERENCES users(id)
created_at   TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at   TIMESTAMP    NOT NULL DEFAULT NOW()
version      BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_milestones PRIMARY KEY (id)
```

### `cre_proof_approvers` (created in V142)

```sql
id                UUID PRIMARY KEY
proof_id          UUID NOT NULL REFERENCES cre_proofs(id)
tenant_id         UUID NOT NULL
approver_name     VARCHAR(255) NOT NULL
approver_email    VARCHAR(255) NOT NULL
approval_order    INT NOT NULL
status            VARCHAR(20) NOT NULL DEFAULT 'PENDING'
approval_token    VARCHAR(128) NOT NULL UNIQUE
token_expires_at  TIMESTAMP NOT NULL
sent_at           TIMESTAMP
approved_at       TIMESTAMP
approved_by_ip    VARCHAR(64)
rejection_reason  TEXT
created_at        TIMESTAMP NOT NULL DEFAULT now()
```

### `cre_proof_comments` (created in V35)

```sql
id          UUID        NOT NULL DEFAULT gen_random_uuid()
proof_id    UUID        NOT NULL REFERENCES cre_proofs(id) ON DELETE CASCADE
tenant_id   UUID        NOT NULL
author_name VARCHAR(255) NOT NULL
author_type VARCHAR(10)  NOT NULL CHECK (author_type IN ('TEAM','CLIENT'))
comment     TEXT        NOT NULL
created_at  TIMESTAMP   NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_proof_comments PRIMARY KEY (id)
```

Added later:
- `V140: timecode_seconds DOUBLE PRECISION`
- `V141: anchor_x DOUBLE PRECISION, ADD COLUMN IF NOT EXISTS anchor_y DOUBLE PRECISION`

### `cre_proofs` (created in V35)

```sql
id                  UUID        NOT NULL DEFAULT gen_random_uuid()
job_id              UUID        NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
tenant_id           UUID        NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
version_number      INT         NOT NULL DEFAULT 1
title               VARCHAR(255)
file_url            TEXT
file_name           VARCHAR(255)
file_type           VARCHAR(50)
thumbnail_url       TEXT
status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
CHECK (status IN ('PENDING','APPROVED','REJECTED','SUPERSEDED'))
approval_token      VARCHAR(100) NOT NULL UNIQUE
token_expires_at    TIMESTAMP    NOT NULL
sent_at             TIMESTAMP
sent_to_email       VARCHAR(255)
approved_at         TIMESTAMP
approved_by_name    VARCHAR(255)
approved_by_email   VARCHAR(255)
approved_by_ip      VARCHAR(45)
rejection_reason    TEXT
notes               TEXT
uploaded_by         UUID REFERENCES users(id)
created_at          TIMESTAMP NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_proofs PRIMARY KEY (id)
CONSTRAINT uq_cre_proof_version UNIQUE (job_id, version_number)
```

Added later:
- `V139: viewed_at TIMESTAMP, ADD COLUMN IF NOT EXISTS reminder_sent_at TIMESTAMP`
- `V142: approval_mode VARCHAR(20) NOT NULL DEFAULT 'SINGLE'`
- `V247: approval_request_id UUID`
- `V1029: storage_key TEXT, ADD COLUMN IF NOT EXISTS thumbnail_key TEXT, ADD COLUMN IF NOT EXISTS checksum VARCHAR(64), ADD COLUMN IF NOT EXISTS file_size BIGINT`

### `cre_retainer_periods` (created in V1037)

```sql
id              UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id       UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
retainer_id     UUID          NOT NULL REFERENCES cre_retainers(id) ON DELETE CASCADE
period          DATE          NOT NULL
fee             NUMERIC(12,2) NOT NULL
included_hours  NUMERIC(7,2)
hours_used      NUMERIC(9,2)  NOT NULL
overage_hours   NUMERIC(9,2)  NOT NULL
overage_amount  NUMERIC(12,2) NOT NULL
invoice_id      UUID          NOT NULL
invoice_number  VARCHAR(50)
billed_by       UUID          REFERENCES users(id)
billed_at       TIMESTAMP     NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_retainer_periods PRIMARY KEY (id)
CONSTRAINT uq_cre_retainer_period UNIQUE (retainer_id, period)
```

### `cre_retainers` (created in V1037)

```sql
id             UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id      UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
customer_id    UUID          NOT NULL
client_name    VARCHAR(255)  NOT NULL
title          VARCHAR(255)  NOT NULL
monthly_fee    NUMERIC(12,2) NOT NULL CHECK (monthly_fee >= 0)
included_hours NUMERIC(7,2)  CHECK (included_hours IS NULL OR included_hours >= 0)
overage_rate   NUMERIC(10,2) CHECK (overage_rate IS NULL OR overage_rate >= 0)
start_date     DATE          NOT NULL
end_date       DATE
notes          VARCHAR(2000)
created_by     UUID          REFERENCES users(id)
created_at     TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at     TIMESTAMP     NOT NULL DEFAULT NOW()
version        BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_retainers PRIMARY KEY (id)
CONSTRAINT ck_cre_retainer_dates CHECK (end_date IS NULL OR end_date >= start_date)
```

### `cre_revisions` (created in V1034)

```sql
id           UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id    UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id       UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
round_number INT          NOT NULL CHECK (round_number > 0)
reason       VARCHAR(1000)
requested_by UUID         REFERENCES users(id) ON DELETE SET NULL
created_at   TIMESTAMP    NOT NULL DEFAULT NOW()
CONSTRAINT pk_cre_revisions PRIMARY KEY (id)
CONSTRAINT uq_cre_revision_round UNIQUE (job_id, round_number)
```

### `cre_scope_changes` (created in V1034)

```sql
id            UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id     UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id        UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
title         VARCHAR(255)  NOT NULL
description   VARCHAR(2000)
extra_amount  NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (extra_amount >= 0)
extra_hours   NUMERIC(7,2)  CHECK (extra_hours IS NULL OR extra_hours >= 0)
status        VARCHAR(20)   NOT NULL DEFAULT 'PROPOSED' CHECK (status IN ('PROPOSED','APPROVED','REJECTED','WITHDRAWN'))
decision_note VARCHAR(1000)
decided_by    UUID          REFERENCES users(id) ON DELETE SET NULL
decided_at    TIMESTAMP
created_by    UUID          REFERENCES users(id)
created_at    TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at    TIMESTAMP     NOT NULL DEFAULT NOW()
version       BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_scope_changes PRIMARY KEY (id)
```

### `cre_tasks` (created in V1032)

```sql
id              UUID         NOT NULL DEFAULT gen_random_uuid()
tenant_id       UUID         NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id          UUID         NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
milestone_id    UUID         REFERENCES cre_milestones(id) ON DELETE SET NULL
title           VARCHAR(255) NOT NULL
description     TEXT
status          VARCHAR(15)  NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO','IN_PROGRESS','DONE'))
assigned_to     UUID         REFERENCES users(id) ON DELETE SET NULL
due_date        DATE
estimated_hours NUMERIC(7,2)
completed_at    TIMESTAMP
sort_order      INT          NOT NULL DEFAULT 0
created_by      UUID         REFERENCES users(id)
created_at      TIMESTAMP    NOT NULL DEFAULT NOW()
updated_at      TIMESTAMP    NOT NULL DEFAULT NOW()
version         BIGINT       NOT NULL DEFAULT 0
CONSTRAINT pk_cre_tasks PRIMARY KEY (id)
```

### `cre_template_items` (created in V1039)

```sql
id              UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id       UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
template_id     UUID          NOT NULL REFERENCES cre_job_templates(id) ON DELETE CASCADE
stage           VARCHAR(255)
title           VARCHAR(255)  NOT NULL
estimated_hours NUMERIC(7,2)  CHECK (estimated_hours IS NULL OR estimated_hours > 0)
day_offset      INT           CHECK (day_offset IS NULL OR day_offset BETWEEN 0 AND 730)
sort_order      INT           NOT NULL DEFAULT 0
CONSTRAINT pk_cre_template_items PRIMARY KEY (id)
```

### `cre_time_entries` (created in V1033)

```sql
id          UUID          NOT NULL DEFAULT gen_random_uuid()
tenant_id   UUID          NOT NULL REFERENCES tenants(id) ON DELETE CASCADE
job_id      UUID          NOT NULL REFERENCES cre_jobs(id) ON DELETE CASCADE
task_id     UUID          REFERENCES cre_tasks(id) ON DELETE SET NULL
user_id     UUID          REFERENCES users(id) ON DELETE SET NULL
work_date   DATE          NOT NULL
hours       NUMERIC(5,2)  NOT NULL CHECK (hours > 0 AND hours <= 24)
hourly_rate NUMERIC(10,2) CHECK (hourly_rate IS NULL OR hourly_rate >= 0)
description VARCHAR(500)
created_by  UUID          REFERENCES users(id)
created_at  TIMESTAMP     NOT NULL DEFAULT NOW()
updated_at  TIMESTAMP     NOT NULL DEFAULT NOW()
version     BIGINT        NOT NULL DEFAULT 0
CONSTRAINT pk_cre_time_entries PRIMARY KEY (id)
```

Added later:
- `V1041: billable BOOLEAN NOT NULL DEFAULT TRUE`
