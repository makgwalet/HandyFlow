-- Module name, icon, category and description come from module_catalogue only (audit tab 5, "Marketplace"). The web had four copies.
--
-- Prices, names and is_active are not changed. Four rows are new: Customers and Catalogue (free core), Projects and Payables (platform services).
-- They were known to the web only. A row does not make a module sellable or enforceable: kind says so, and only SOLD can be added or removed.
--
-- Rollback (nothing else refers to these; run it before starting an older version):
--   DROP TABLE module_links;
--   DELETE FROM module_catalogue WHERE key IN ('crm', 'catalogue', 'projects', 'ap');
--   UPDATE module_catalogue m SET icon = b.icon, category = b.category, description = b.description FROM module_catalogue_before_v1526 b WHERE b.key = m.key;
--   ALTER TABLE module_catalogue DROP COLUMN kind, DROP COLUMN short_name, DROP COLUMN summary, DROP COLUMN colour, DROP COLUMN audience, DROP COLUMN at_signup, DROP COLUMN min_platform_tier;
--   ALTER TABLE tenants DROP COLUMN purchase_order_number;
--   DROP TABLE module_catalogue_before_v1526;
--   DELETE FROM flyway_schema_history WHERE version = '1526';

CREATE TABLE module_catalogue_before_v1526 AS SELECT key, icon, category, description FROM module_catalogue;

ALTER TABLE module_catalogue
    ADD COLUMN kind              VARCHAR(10) NOT NULL DEFAULT 'SOLD' CHECK (kind IN ('SOLD', 'CORE', 'SERVICE')),
    ADD COLUMN short_name        VARCHAR(40),
    ADD COLUMN summary           VARCHAR(120),
    ADD COLUMN colour            VARCHAR(10) NOT NULL DEFAULT 'NEUTRAL',
    ADD COLUMN audience          VARCHAR(10) NOT NULL DEFAULT 'BUSINESS' CHECK (audience IN ('BUSINESS', 'CLIENTS')),
    ADD COLUMN at_signup         BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN min_platform_tier VARCHAR(20) CHECK (min_platform_tier IN ('STARTER', 'GROWTH', 'BUSINESS', 'ENTERPRISE'));

COMMENT ON COLUMN module_catalogue.kind IS 'SOLD: can be added and removed. CORE: free with any paid module. SERVICE: every company has it';
COMMENT ON COLUMN module_catalogue.short_name IS 'Name in menus and on tiles';
COMMENT ON COLUMN module_catalogue.summary IS 'One line of use';
COMMENT ON COLUMN module_catalogue.icon IS 'Name of a lucide icon, for example FileText';
COMMENT ON COLUMN module_catalogue.colour IS 'A colour family of the theme: INFO, VIOLET, SUCCESS, ACCENT, WARNING, DANGER, SKY, ORANGE, INDIGO, NEUTRAL';
COMMENT ON COLUMN module_catalogue.audience IS 'BUSINESS: for the company itself. CLIENTS: for a company that does this work for its clients';
COMMENT ON COLUMN module_catalogue.at_signup IS 'Offered on the sign-up page';
COMMENT ON COLUMN module_catalogue.min_platform_tier IS 'Lowest HandyFlow tier that may add it; empty: any. Nothing is set yet, so nothing is refused';

INSERT INTO module_catalogue (key, name, description, monthly_price, category, sort_order, kind) VALUES
    ('crm', 'Customers', 'Customers and contacts, with their history, follow-ups and consent.', 0, 'OPERATIONS', 1, 'CORE'),
    ('catalogue', 'Catalogue', 'Products and services with prices, units and barcodes, used on every quote, invoice and sale.', 0, 'OPERATIONS', 2, 'CORE'),
    ('projects', 'Projects', 'Project plans, budgets, claims and site records.', 0, 'OPERATIONS', 900, 'SERVICE'),
    ('ap', 'Payables', 'Supplier invoices and what you owe, from capture to payment.', 0, 'FINANCE', 901, 'SERVICE')
ON CONFLICT (key) DO NOTHING;

UPDATE module_catalogue m
   SET icon = v.icon, category = v.category, kind = v.kind, short_name = v.short_name, summary = v.summary, colour = v.colour, audience = v.audience, at_signup = v.at_signup
  FROM (VALUES
    ('crm', 'Users', 'OPERATIONS', 'CORE', 'Customers', 'Customers & contacts', 'INFO', 'BUSINESS', TRUE),
    ('invoicing', 'FileText', 'FINANCE', 'CORE', 'Invoices', 'Quotes & invoices', 'SUCCESS', 'BUSINESS', TRUE),
    ('catalogue', 'Package', 'OPERATIONS', 'CORE', 'Catalogue', 'Products & services', 'VIOLET', 'BUSINESS', TRUE),
    ('security', 'Shield', 'INDUSTRY', 'SOLD', 'Security', 'Guards, sites & QR patrols', 'SUCCESS', 'BUSINESS', TRUE),
    ('fuel', 'Fuel', 'INDUSTRY', 'SOLD', 'Fuel', 'Tanks, dispatch & deliveries', 'WARNING', 'BUSINESS', TRUE),
    ('facilities', 'Wrench', 'INDUSTRY', 'SOLD', 'Facilities', 'Sites, assets & work orders', 'INFO', 'BUSINESS', FALSE),
    ('facilitiesmanagement', 'Wrench', 'PROFESSIONAL', 'SOLD', 'Facilities Management', 'Client sites, work orders & shared documents', 'INFO', 'CLIENTS', FALSE),
    ('earthmoving', 'HardHat', 'INDUSTRY', 'SOLD', 'Earthmoving', 'Assets & operators', 'WARNING', 'BUSINESS', TRUE),
    ('property', 'Building2', 'INDUSTRY', 'SOLD', 'Property', 'Units, leases & rent', 'VIOLET', 'BUSINESS', TRUE),
    ('fleet', 'Car', 'INDUSTRY', 'SOLD', 'Fleet', 'Vehicles & trips', 'SKY', 'BUSINESS', TRUE),
    ('hr', 'Briefcase', 'PEOPLE', 'SOLD', 'HR & Payroll', 'Employees & pay runs', 'DANGER', 'BUSINESS', TRUE),
    ('accounting', 'Calculator', 'FINANCE', 'SOLD', 'Accounting', 'Accounts & reports', 'SUCCESS', 'BUSINESS', TRUE),
    ('bookings', 'CalendarCheck', 'INDUSTRY', 'SOLD', 'Bookings', 'Appointments & scheduling', 'ORANGE', 'BUSINESS', TRUE),
    ('clinic', 'HeartPulse', 'INDUSTRY', 'SOLD', 'Clinic', 'Patients & consultations', 'DANGER', 'BUSINESS', TRUE),
    ('events', 'PartyPopper', 'INDUSTRY', 'SOLD', 'Events', 'Ticketing & QR check-in', 'SKY', 'BUSINESS', TRUE),
    ('contracting', 'FilePen', 'OPERATIONS', 'SOLD', 'Contracts', 'Contracts & OTP signing', 'SKY', 'BUSINESS', TRUE),
    ('expenses', 'Wallet', 'FINANCE', 'SOLD', 'Expenses', 'Staff expense claims', 'VIOLET', 'BUSINESS', TRUE),
    ('creative', 'Palette', 'INDUSTRY', 'SOLD', 'Creative', 'Design jobs & proofs', 'VIOLET', 'BUSINESS', FALSE),
    ('desk', 'Headphones', 'OPERATIONS', 'SOLD', 'Desk', 'Helpdesk & SLA tracking', 'SKY', 'BUSINESS', FALSE),
    ('tasks', 'CheckSquare', 'OPERATIONS', 'SOLD', 'Tasks', 'Kanban boards & time logs', 'SUCCESS', 'BUSINESS', FALSE),
    ('marketing', 'Megaphone', 'OPERATIONS', 'SOLD', 'Marketing', 'Email campaigns & contacts', 'ORANGE', 'BUSINESS', FALSE),
    ('recruiter', 'UserCheck', 'PEOPLE', 'SOLD', 'Recruiter', 'Jobs, pipeline & hiring', 'SUCCESS', 'BUSINESS', FALSE),
    ('pos', 'ShoppingCart', 'OPERATIONS', 'SOLD', 'POS & Stock', 'Point of sale & inventory', 'INFO', 'BUSINESS', FALSE),
    ('supply_chain', 'Truck', 'OPERATIONS', 'SOLD', 'Supply Chain', 'Suppliers, POs & inventory', 'WARNING', 'BUSINESS', FALSE),
    ('ap', 'Receipt', 'FINANCE', 'SERVICE', 'Payables', 'Supplier invoices & payments', 'SUCCESS', 'BUSINESS', FALSE),
    ('accountant', 'UserCog', 'PROFESSIONAL', 'SOLD', 'Accountant', 'Clients, SARS & billing', 'INFO', 'CLIENTS', FALSE),
    ('bookkeeping', 'BookOpen', 'PROFESSIONAL', 'SOLD', 'Bookkeeping', 'Client books, bank lines & billing', 'INFO', 'CLIENTS', FALSE),
    ('legalpractice', 'Scale', 'PROFESSIONAL', 'SOLD', 'Legal Practice', 'Matters, time, trust & fee invoices', 'INDIGO', 'CLIENTS', FALSE),
    ('insurance', 'ShieldCheck', 'FINANCE', 'SOLD', 'Insurance', 'Your own policies & renewals', 'SUCCESS', 'BUSINESS', FALSE),
    ('insurancebrokerage', 'Handshake', 'PROFESSIONAL', 'SOLD', 'Insurance Brokerage', 'Clients, insurers, policies & commission', 'VIOLET', 'CLIENTS', FALSE),
    ('internal-audit', 'ShieldCheck', 'COMPLIANCE', 'SOLD', 'Internal Audit', 'Risk-based audit planning, annual plan and engagement management', 'NEUTRAL', 'BUSINESS', FALSE),
    ('agriculture', 'Wheat', 'INDUSTRY', 'SOLD', 'Agriculture', 'Farms, livestock, health, breeding & feed', 'SUCCESS', 'BUSINESS', FALSE),
    ('collectionsagency', 'Handshake', 'PROFESSIONAL', 'SOLD', 'Collections Agency', 'Client portfolios, placement & trust ledger', 'VIOLET', 'CLIENTS', FALSE),
    ('warehousing', 'Warehouse', 'INDUSTRY', 'SOLD', 'Warehousing', '3PL stock, shipments & billing', 'ACCENT', 'BUSINESS', FALSE),
    ('legalcompliance', 'Scale', 'COMPLIANCE', 'SOLD', 'Legal & Compliance', 'Obligations, litigation & POPIA', 'INDIGO', 'BUSINESS', FALSE),
    ('compliancetender', 'ClipboardCheck', 'COMPLIANCE', 'SOLD', 'Business Compliance & Tender', 'CIPC, SARS, PSIRA registrations & tender workspace', 'SKY', 'BUSINESS', FALSE),
    ('complianceservices', 'Building2', 'PROFESSIONAL', 'SOLD', 'Compliance Services', 'Manage compliance and tender work for your client companies', 'SUCCESS', 'CLIENTS', FALSE),
    ('debtcollection', 'Landmark', 'FINANCE', 'SOLD', 'Debt Collection', 'Cases, contact trail & payment plans', 'ORANGE', 'BUSINESS', FALSE),
    ('projects', 'HardHat', 'OPERATIONS', 'SERVICE', 'Projects', 'Gantt, budget & field ops', 'INFO', 'BUSINESS', FALSE),
    ('training', 'BookOpen', 'PEOPLE', 'SOLD', 'Training & L&D', 'Employee courses & certifications', 'SUCCESS', 'BUSINESS', FALSE),
    ('trainingprovider', 'GraduationCap', 'PROFESSIONAL', 'SOLD', 'Training Provider', 'Courses, sessions & certificates', 'WARNING', 'CLIENTS', FALSE),
    ('bookingagency', 'CalendarClock', 'PROFESSIONAL', 'SOLD', 'Booking Agency', 'Resources, offerings, bookings & client invoicing', 'SKY', 'CLIENTS', FALSE),
    ('payrollbureau', 'Banknote', 'PROFESSIONAL', 'SOLD', 'Payroll Bureau', 'Client employees, pay runs, deadlines & fee notes', 'SUCCESS', 'CLIENTS', FALSE),
    ('recruitmentagency', 'UserSearch', 'PROFESSIONAL', 'SOLD', 'Recruitment Agency', 'Candidate pool, requisitions & placements', 'ORANGE', 'CLIENTS', FALSE),
    ('externalaudit', 'FileSearch', 'COMPLIANCE', 'SOLD', 'External Audit', 'For a business being audited: invite auditors, link your audit firm, answer requests and queries', 'INFO', 'BUSINESS', FALSE),
    ('auditpractice', 'FileSearch', 'PROFESSIONAL', 'SOLD', 'Auditor Practice', 'For audit firms: clients, engagements, workpapers, methodology & quality', 'INFO', 'CLIENTS', FALSE)
  ) AS v (key, icon, category, kind, short_name, summary, colour, audience, at_signup)
 WHERE m.key = v.key;

-- Two descriptions spoke to developers. An owner's own text is left alone.
UPDATE module_catalogue SET description = 'Risk-based internal audit: audit universe, risk scoring, annual plan, engagements, workpapers, findings and reports.'
 WHERE key = 'internal-audit' AND description LIKE '%Phase 1 of a larger audit engine%';
UPDATE module_catalogue SET description = 'For bookkeeping practices: each client''s bank lines, categories, reconciliation, journals and monthly close, with staff time, service agreements, invoicing and a client portal.'
 WHERE key = 'bookkeeping' AND description LIKE '%client-scoped chart of accounts%';

-- Which modules need or work with which. A module that needs another only ever needs a free one. reason: why someone who has other_key may want module_key; shown as a suggestion, never acted on.
CREATE TABLE module_links (
    module_key VARCHAR(50)  NOT NULL REFERENCES module_catalogue (key),
    other_key  VARCHAR(50)  NOT NULL REFERENCES module_catalogue (key),
    kind       VARCHAR(10)  NOT NULL CHECK (kind IN ('NEEDS', 'WORKS_WITH')),
    reason     VARCHAR(200),
    PRIMARY KEY (module_key, other_key),
    CHECK (module_key <> other_key)
);

INSERT INTO module_links (module_key, other_key, kind, reason)
SELECT v.* FROM (VALUES
    ('fleet', 'fuel', 'WORKS_WITH', 'Fleet adds trips, services and running costs for each vehicle.'),
    ('fuel', 'fleet', 'WORKS_WITH', 'Fuel adds tanks, deliveries and what each fill-up costs.'),
    ('fleet', 'hr', 'WORKS_WITH', NULL),
    ('accounting', 'invoicing', 'WORKS_WITH', 'Accounting posts your invoices and payments to the books.'),
    ('accounting', 'crm', 'WORKS_WITH', NULL),
    ('hr', 'accounting', 'WORKS_WITH', 'HR and Payroll posts each pay run to your books.'),
    ('expenses', 'hr', 'WORKS_WITH', 'Expenses lets your staff claim and get paid back.'),
    ('expenses', 'accounting', 'WORKS_WITH', 'Expenses posts approved claims to your books.'),
    ('pos', 'invoicing', 'WORKS_WITH', 'POS turns a sale into a tax invoice and keeps stock right.'),
    ('pos', 'supply_chain', 'WORKS_WITH', NULL),
    ('pos', 'crm', 'WORKS_WITH', NULL),
    ('pos', 'accounting', 'WORKS_WITH', NULL),
    ('supply_chain', 'ap', 'WORKS_WITH', NULL),
    ('supply_chain', 'projects', 'WORKS_WITH', NULL),
    ('earthmoving', 'contracting', 'WORKS_WITH', 'Earthmoving links machine hire to the signed contract.'),
    ('earthmoving', 'projects', 'WORKS_WITH', NULL),
    ('earthmoving', 'invoicing', 'WORKS_WITH', NULL),
    ('earthmoving', 'crm', 'WORKS_WITH', NULL),
    ('agriculture', 'hr', 'WORKS_WITH', NULL),
    ('agriculture', 'supply_chain', 'WORKS_WITH', NULL),
    ('agriculture', 'fleet', 'WORKS_WITH', NULL),
    ('agriculture', 'fuel', 'WORKS_WITH', NULL),
    ('agriculture', 'invoicing', 'WORKS_WITH', NULL),
    ('contracting', 'hr', 'WORKS_WITH', 'Contracts lets new staff sign their employment contract online.'),
    ('security', 'hr', 'WORKS_WITH', 'Security puts your guards on shifts, sites and patrols.'),
    ('security', 'invoicing', 'WORKS_WITH', NULL),
    ('clinic', 'accounting', 'WORKS_WITH', NULL),
    ('property', 'accounting', 'WORKS_WITH', 'Property posts rent and levies to your books.'),
    ('bookings', 'invoicing', 'WORKS_WITH', 'Bookings turns a visit into an invoice.'),
    ('creative', 'invoicing', 'WORKS_WITH', NULL),
    ('marketing', 'crm', 'NEEDS', 'Marketing sends campaigns to the customers you already have.'),
    ('training', 'hr', 'WORKS_WITH', 'Training keeps courses and certificates for your employees.'),
    ('recruiter', 'hr', 'WORKS_WITH', 'Recruiter turns a hired applicant into an employee record.'),
    ('debtcollection', 'invoicing', 'NEEDS', 'Debt Collection follows up your overdue invoices.'),
    ('legalcompliance', 'debtcollection', 'WORKS_WITH', NULL),
    ('legalcompliance', 'contracting', 'WORKS_WITH', NULL),
    ('fuel', 'hr', 'WORKS_WITH', NULL),
    ('fuel', 'bookings', 'WORKS_WITH', NULL),
    ('fuel', 'ap', 'WORKS_WITH', NULL),
    ('fuel', 'invoicing', 'WORKS_WITH', NULL),
    ('fleet', 'invoicing', 'WORKS_WITH', NULL),
    ('bookkeeping', 'accounting', 'WORKS_WITH', NULL),
    ('payrollbureau', 'accounting', 'WORKS_WITH', NULL),
    ('facilitiesmanagement', 'accounting', 'WORKS_WITH', NULL),
    ('trainingprovider', 'accounting', 'WORKS_WITH', NULL),
    ('recruitmentagency', 'accounting', 'WORKS_WITH', NULL),
    ('collectionsagency', 'accounting', 'WORKS_WITH', NULL),
    ('bookingagency', 'accounting', 'WORKS_WITH', NULL),
    ('warehousing', 'accounting', 'WORKS_WITH', NULL),
    ('accountant', 'accounting', 'WORKS_WITH', NULL),
    ('legalpractice', 'accounting', 'WORKS_WITH', NULL),
    ('insurancebrokerage', 'accounting', 'WORKS_WITH', NULL),
    ('bookings', 'crm', 'NEEDS', NULL),
    ('creative', 'crm', 'NEEDS', NULL),
    ('debtcollection', 'crm', 'NEEDS', NULL),
    ('invoicing', 'catalogue', 'NEEDS', NULL),
    ('invoicing', 'crm', 'NEEDS', NULL),
    ('pos', 'catalogue', 'NEEDS', NULL)
) AS v (module_key, other_key, kind, reason)
WHERE EXISTS (SELECT 1 FROM module_catalogue c WHERE c.key = v.module_key) AND EXISTS (SELECT 1 FROM module_catalogue c WHERE c.key = v.other_key);

-- The company's own order number, printed on the invoices HandyFlow sends it.
ALTER TABLE tenants ADD COLUMN purchase_order_number VARCHAR(50);
