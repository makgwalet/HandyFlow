# Warehousing tables (generated)

Snapshot as of patch 0938: 48 tables created by the warehousing migrations. Columns include later `ADD COLUMN`s found in those migrations.

| Table | Created in | Columns |
| --- | --- | --- |
| `whse_adjustment_requests` | V602 | id, tenant_id, inventory_id, delta, reason, status, requested_by, requested_at, decided_by, decided_at, decision_note, sole_exception, version |
| `whse_allocation_events` | V600 | id, tenant_id, client_id, item_id, location_id, event_type, qty, allocated_before, allocated_after, reference_type, reference_id, reference_number, recorded_by_user_id, (event_type, OR, lot_id |
| `whse_billing_day_rules` | V630 | id, tenant_id, client_id, day_rule, effective_from, note, minimum_basis, minimum_basis_source |
| `whse_billing_holidays` | V630 | tenant_id, holiday_date, name |
| `whse_billing_invoices` | V258 | id, tenant_id, client_id, invoice_number, period_start, period_end, invoice_date, due_date, storage_fee, handling_fee, vat_amount, subtotal, total, amount_paid, status, sent_at, paid_at, prepared_by, storage_minimum_topup, storage_location_fees |
| `whse_billing_terms` | V603 | id, tenant_id, client_id, minimum_storage_charge, effective_from, note, free_days, location_fee_per_month |
| `whse_clients` | V258 | id, tenant_id, trading_name, registration_number, storage_rate_per_unit_per_month, receiving_fee_per_unit, pick_fee_per_unit, pack_fee_per_order, contact_name, contact_email, contact_phone, address, onboarded_at, status, notes, updated_at, deleted_at, version |
| `whse_count_lines` | V604 | id, session_id, tenant_id, inventory_id, client_id, item_id, location_id, stock_status, expected_qty, expected_at, initial_counted_qty, counted_qty, counted_by, counted_at, state, decided_by, decided_at, decision_note, sole_exception, version |
| `whse_count_sessions` | V604 | id, tenant_id, count_number, client_id, location_id, blind, status, note, submitted_at, closed_at, closed_by, version |
| `whse_dispatch_manifests` | V618 | id, tenant_id, manifest_number, carrier, vehicle_registration, driver_name, notes, status, loading_started_at, loading_started_by, dispatched_at, dispatched_by, cancelled_at, cancelled_by, cancel_reason, version |
| `whse_dock_appointments` | V624 | id, tenant_id, direction, dock_location_id, starts_at, ends_at, carrier, vehicle_registration, driver_name, inbound_shipment_id, manifest_id, notes, status, arrived_at, at_dock_at, completed_at, cancel_reason, updated_at |
| `whse_inbound_shipment_lines` | V258 | id, tenant_id, shipment_id, item_id, expected_qty, received_qty, location_id, notes, unexpected |
| `whse_inbound_shipments` | V258 | id, tenant_id, client_id, reference_number, expected_date, received_date, status, notes, updated_at, closed_by, warehouse_id |
| `whse_inventory` | V258 | id, tenant_id, client_id, item_id, location_id, qty_on_hand, qty_allocated, updated_at, version, status, lot_id |
| `whse_items` | V258 | id, tenant_id, client_id, sku, description, uom, storage_rate_per_unit_per_month, active, updated_at, deleted_at, barcode, lot_tracked, unit_cost_currency, serial_tracked |
| `whse_location_accruals` | V617 | id, tenant_id, client_id, location_id, accrual_date, monthly_fee, days_per_month, amount, free_days_waived, billing_invoice_id |
| `whse_locations` | V258 | id, tenant_id, code, zone, description, capacity_units, active, updated_at, deleted_at, aisle, barcode, warehouse_id |
| `whse_lots` | V608 | id, tenant_id, client_id, item_id, lot_number, expiry_date, manufactured_date, blocked |
| `whse_order_lot_allocations` | V609 | id, tenant_id, order_id, order_line_id, inventory_id, lot_id, location_id, qty, status, closed_at |
| `whse_outbound_order_lines` | V258 | id, tenant_id, order_id, item_id, location_id, qty_ordered, qty_picked, notes, qty_short, qty_backordered |
| `whse_outbound_orders` | V258 | id, tenant_id, client_id, order_reference, ship_to_name, ship_to_address, requested_ship_date, shipped_date, status, carrier, tracking_number, notes, updated_at, manifest_id, delivered_at, delivered_by, pod_received_by, pod_note, warehouse_id |
| `whse_outbox_events` | V626 | id, tenant_id, event_type, aggregate_type, aggregate_id, payload |
| `whse_package_items` | V622 | id, tenant_id, package_id, order_line_id, qty |
| `whse_packages` | V622 | id, tenant_id, order_id, package_no, package_type, length_mm, width_mm, height_mm, tare_kg, gross_kg, status, closed_at, label_printed_at |
| `whse_portal_access_grants` | V258 | id, tenant_id, client_id, portal_user_id, invite_email, status, invite_token, invite_token_expires_at, invited_by, invited_at, accepted_at, revoked_by, revoked_at |
| `whse_profile` | V258 | id, tenant_id, warehouse_name, registration_number, default_storage_rate_per_unit_per_month, default_receiving_fee_per_unit, default_pick_fee_per_unit, default_pack_fee_per_order, contact_email, contact_phone, physical_address, updated_at, adjustment_approval_threshold_qty, tariff_approval_required, operating_model, industry_profile |
| `whse_receipt_events` | V606 | id, tenant_id, shipment_id, line_id, client_id, item_id, location_id, qty_good, qty_damaged, qty_held, reason, received_by, received_at, idempotency_key, lot_id |
| `whse_receipt_inspections` | V606 | id, tenant_id, receipt_id, outcome, qty, reason, inspected_by, inspected_at, sole_exception |
| `whse_replen_rules` | V623 | id, tenant_id, client_id, item_id, location_id, min_qty, max_qty, active, updated_at |
| `whse_return_lines` | V607 | id, tenant_id, return_id, item_id, expected_qty |
| `whse_return_receipts` | V607 | id, tenant_id, return_id, line_id, item_id, location_id, qty_restock, qty_quarantine, qty_damaged, reason, received_by, received_at, idempotency_key, lot_id |
| `whse_returns` | V607 | id, tenant_id, rma_number, client_id, outbound_order_id, status, reason, notes, closed_by, closed_at, close_note, version |
| `whse_serial_events` | V620 | id, tenant_id, serial_id, event, reference, actor_id, at |
| `whse_serials` | V620 | id, tenant_id, client_id, item_id, serial_number, status, receipt_event_id, outbound_order_id, outbound_line_id, shipped_at, return_count |
| `whse_stock_alerts` | V637 | id, tenant_id, warehouse_id, item_id, client_id, kind, status, first_seen, last_seen, available, min_qty, max_qty, recommended_order, acknowledged_by, acknowledged_at, resolved_by, resolved_at, resolution, resolution_note, suppressed |
| `whse_stock_movements` | V258 | id, tenant_id, client_id, item_id, location_id, movement_type, qty_change, qty_before, qty_after, reference_type, reference_id, reference_number, notes, recorded_by_user_id, idempotency_key, status, lot_id |
| `whse_stock_thresholds` | V637 | id, tenant_id, warehouse_id, item_id, min_qty, max_qty, updated_at, updated_by |
| `whse_storage_accruals` | V601 | id, tenant_id, client_id, item_id, location_id, inventory_id, status, accrual_date, qty_on_hand, monthly_rate, rate_source, days_per_month, amount, billing_invoice_id, tariff_id, free_qty |
| `whse_storage_tariffs` | V603 | id, tenant_id, client_id, item_id, monthly_rate, effective_from, note |
| `whse_subscription_tiers` | V629 | code, name, monthly_price, max_warehouses, max_client_accounts, max_monthly_transactions, max_webhooks, sort_order, proposed |
| `whse_tariff_requests` | V616 | id, tenant_id, kind, client_id, item_id, monthly_rate, minimum_storage_charge, effective_from, note, status, requested_by, requested_at, decided_by, decided_at, decision_note, sole_exception, resulting_id, version, (kind, OR, free_days, location_fee_per_month |
| `whse_tasks` | V611 | id, tenant_id, task_type, status, priority, client_id, item_id, lot_id, from_location_id, to_location_id, qty, qty_done, pick_sequence, reference_type, reference_id, reference_number, order_line_id, assigned_to, assigned_at, completed_by, completed_at, note, updated_at, resolution, resolution_note, resolved_by, resolved_at |
| `whse_tenant_subscription` | V629 | tenant_id, package_code, enforcement, updated_by, updated_at, effective_from, expires_on, renewal_note |
| `whse_tier_overrides` | V634 | id, tenant_id, limit_key, extra, valid_until, reason, revoked_at, revoked_by |
| `whse_usage_events` | V633 | id, tenant_id, meter, source_type, source_id, occurred_at |
| `whse_warehouses` | V628 | id, tenant_id, code, name, address, active, is_default, updated_at, deleted_at |
| `whse_webhook_deliveries` | V626 | id, tenant_id, webhook_id, event_id, status, attempts, next_attempt_at, last_status_code, last_detail, last_attempt_at, delivered_at |
| `whse_webhooks` | V626 | id, tenant_id, name, url, secret, events, active, suspended, consecutive_failures, updated_at, deleted_at |
