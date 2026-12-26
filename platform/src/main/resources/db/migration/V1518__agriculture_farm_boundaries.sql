-- V1518: Agriculture farm boundary (the outline of a whole farm on the map).
-- Design: docs/agriculture/AGRICULTURE-AREA-OUTLINES-2026-12-26.md (section "Farm boundary").
--
-- Nothing changes for anyone on the day this runs: a new table, empty, and no new permission. Drawing a boundary needs the right that
-- already edits the farm's setup (AGRICULTURE_FARM_SETUP_MANAGE); seeing it needs AGRICULTURE_READ. The farm's typed total hectares is
-- never changed; the mapped area is stored beside it for comparison only. Field outlines are not checked against the boundary.
-- points is "lat,lng;lat,lng;..." exactly as for ag_area_outlines and is checked by the server before it is stored.

CREATE TABLE IF NOT EXISTS ag_farm_boundaries (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    farm_id          UUID          NOT NULL REFERENCES ag_farms (id),
    points           TEXT          NOT NULL,
    point_count      INT           NOT NULL,
    area_hectares    NUMERIC(14,2) NOT NULL,
    created_by       UUID,
    created_by_name  VARCHAR(255),
    updated_by       UUID,
    updated_by_name  VARCHAR(255),
    created_at       TIMESTAMPTZ   NOT NULL,
    updated_at       TIMESTAMPTZ   NOT NULL,
    version          BIGINT,
    CONSTRAINT ck_ag_farm_boundaries_count CHECK (point_count BETWEEN 3 AND 200),
    CONSTRAINT ck_ag_farm_boundaries_area  CHECK (area_hectares > 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_farm_boundaries_farm ON ag_farm_boundaries (tenant_id, farm_id);
