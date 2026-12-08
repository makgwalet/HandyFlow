-- Earthmoving P0-1 repair. Before this fix an incident (BREAKDOWN or ACCIDENT) put a deployed machine into BREAKDOWN but left
-- its hire open. The monthly run kept billing the customer and the machine could never be deployed again.
-- Close every open hire whose machine is no longer DEPLOYED, as of the moment the machine left DEPLOYED (or now if unknown).
-- Charges already raised are not touched: review them in Hire charges after this runs.
UPDATE earthmoving_deployments d
   SET returned_at = COALESCE(
           (SELECT MIN(e.happened_at) FROM earthmoving_status_events e
             WHERE e.asset_id = d.asset_id AND e.from_status = 'DEPLOYED' AND e.to_status <> 'DEPLOYED' AND e.happened_at >= d.deployed_at),
           now()),
       end_reason = CASE a.status WHEN 'BREAKDOWN' THEN 'BREAKDOWN' WHEN 'MAINTENANCE' THEN 'MAINTENANCE' ELSE 'AVAILABLE' END
  FROM earthmoving_assets a
 WHERE a.id = d.asset_id AND d.returned_at IS NULL AND a.status <> 'DEPLOYED';
