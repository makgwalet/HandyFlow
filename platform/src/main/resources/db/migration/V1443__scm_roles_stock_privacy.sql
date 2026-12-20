-- V1443__scm_roles_stock_privacy.sql
-- SC-6 / SC-7: permissions for stock adjustments, purchase-order approval and supplier privacy actions, plus starting roles for Supply Chain.
-- Safe to run twice. Nobody loses access: the permissions that used to cover these jobs keep working, and their holders get the new ones.

-- 1. New permissions ---------------------------------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM permissions WHERE name = 'SCM_STOCK_ADJUST') THEN
        INSERT INTO permissions (id, name, description, is_read_only, module_key, resource, verb, sensitivity, requires_second_person, grantable_by) VALUES
            (gen_random_uuid(), 'SCM_STOCK_ADJUST',      'Supply Chain: move stock between locations and adjust or write off stock',        false, 'supply_chain', 'stock',    'ADJUST',  'FINANCIAL', false, 'ADMIN'),
            (gen_random_uuid(), 'SCM_PO_APPROVE',        'Supply Chain: approve or reject purchase orders',                                 false, 'supply_chain', 'po',       'APPROVE', 'FINANCIAL', false, 'ADMIN'),
            (gen_random_uuid(), 'SCM_SUPPLIER_PRIVACY',  'Supply Chain: review old supplier contact details and anonymise them',            false, 'supply_chain', 'supplier', 'PRIVACY', 'SENSITIVE', false, 'MODULE_ADMIN');
        -- Whoever could manage stock before can still move and adjust it.
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name IN ('SCM_INVENTORY', 'SCM_ADMIN')
          JOIN permissions np ON np.name = 'SCM_STOCK_ADJUST'
        ON CONFLICT DO NOTHING;
        -- Only the module admin could approve a PO before.
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT rp.role_id, np.id FROM role_permissions rp
          JOIN permissions op ON op.id = rp.permission_id AND op.name = 'SCM_ADMIN'
          JOIN permissions np ON np.name IN ('SCM_PO_APPROVE', 'SCM_SUPPLIER_PRIVACY')
        ON CONFLICT DO NOTHING;
    END IF;
END $$;

-- 2. Starting roles ----------------------------------------------------------------------------------------------
INSERT INTO role_templates (template_key, role_name, description, module_key, sort_order) VALUES
    ('scm.buyer',        'SCM-BUYER',        'Supply Chain starting role: raise requisitions and purchase orders, run quotes. Cannot approve, receive or pay.', 'supply_chain', 1),
    ('scm.approver',     'SCM-APPROVER',     'Supply Chain starting role: approve requisitions and purchase orders.',                                           'supply_chain', 2),
    ('scm.storekeeper',  'SCM-STOREKEEPER',  'Supply Chain starting role: receive goods, count stock, move and adjust stock. Cannot buy or pay.',               'supply_chain', 3),
    ('scm.supplier-admin','SCM-SUPPLIER-ADMIN','Supply Chain starting role: look after supplier records and documents. Cannot approve or block suppliers or verify bank changes.', 'supply_chain', 4),
    ('scm.finance',      'SCM-FINANCE',      'Supply Chain starting role: process supplier invoices and verify bank detail changes.',                            'supply_chain', 5),
    ('scm.auditor',      'SCM-AUDITOR',      'Supply Chain starting role: read-only view of everything, including the history of changes.',                     'supply_chain', 6)
ON CONFLICT (template_key) DO NOTHING;

INSERT INTO role_template_permissions (template_key, permission_name) VALUES
    ('scm.buyer',         'SCM_READ'), ('scm.buyer', 'SCM_REQUISITION_CREATE'), ('scm.buyer', 'SCM_PO_CREATE'), ('scm.buyer', 'SCM_ORDER'), ('scm.buyer', 'SCM_RFQ_MANAGE'),
    ('scm.approver',      'SCM_READ'), ('scm.approver', 'SCM_REQUISITION_APPROVE'), ('scm.approver', 'SCM_PO_APPROVE'),
    ('scm.storekeeper',   'SCM_READ'), ('scm.storekeeper', 'SCM_RECEIVE'), ('scm.storekeeper', 'SCM_INVENTORY'), ('scm.storekeeper', 'SCM_COUNT'), ('scm.storekeeper', 'SCM_STOCK_ADJUST'),
    ('scm.supplier-admin','SCM_READ'), ('scm.supplier-admin', 'SCM_SUPPLIER_MANAGE'),
    ('scm.finance',       'SCM_READ'), ('scm.finance', 'SCM_INVOICE'), ('scm.finance', 'SCM_SUPPLIER_BANK_VERIFY'),
    ('scm.auditor',       'SCM_READ'), ('scm.auditor', 'SCM_AUDIT_VIEW')
ON CONFLICT DO NOTHING;

DO $$
DECLARE t RECORD; rt RECORD; new_id UUID;
BEGIN
    FOR t IN SELECT id FROM tenants LOOP
        FOR rt IN SELECT * FROM role_templates WHERE template_key LIKE 'scm.%' ORDER BY sort_order LOOP
            IF EXISTS (SELECT 1 FROM tenant_role_template_seeds s WHERE s.tenant_id = t.id AND s.template_key = rt.template_key) THEN
                CONTINUE;
            END IF;
            IF EXISTS (SELECT 1 FROM roles r WHERE r.tenant_id = t.id AND r.name = rt.role_name) THEN
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome) VALUES (t.id, rt.template_key, NULL, 'NAME_TAKEN');
            ELSE
                new_id := gen_random_uuid();
                INSERT INTO roles (id, tenant_id, name, description) VALUES (new_id, t.id, rt.role_name, rt.description);
                INSERT INTO role_permissions (role_id, permission_id)
                SELECT new_id, p.id FROM role_template_permissions rtp JOIN permissions p ON p.name = rtp.permission_name
                 WHERE rtp.template_key = rt.template_key;
                INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome) VALUES (t.id, rt.template_key, new_id, 'CREATED');
            END IF;
        END LOOP;
    END LOOP;
END $$;
