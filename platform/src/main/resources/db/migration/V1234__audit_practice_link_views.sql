-- Audit Practice: each time the firm reads what a linked client has shared, a VIEWED event is recorded on the link, so the business can see how often and when. Only the allowed list of actions widens. Re-runnable.
ALTER TABLE ap_client_link_events DROP CONSTRAINT IF EXISTS ap_client_link_events_action_check;
ALTER TABLE ap_client_link_events ADD CONSTRAINT ap_client_link_events_action_check CHECK (action IN ('INVITED', 'ACCEPTED', 'ENDED', 'CANCELLED', 'VIEWED'));
CREATE INDEX IF NOT EXISTS ix_ap_link_events_viewed ON ap_client_link_events (link_id, at) WHERE action = 'VIEWED';
