-- V1517: Agriculture area outlines (the shape of a field or camp on the map).
-- Design: docs/agriculture/AGRICULTURE-AREA-OUTLINES-2026-12-26.md.
--
-- Nothing changes for anyone on the day this runs: a new table, empty, and no new permission. Drawing an outline needs the right that
-- already edits a production area (AGRICULTURE_FARM_SETUP_MANAGE); seeing outlines needs AGRICULTURE_READ. The typed size of an area is
-- never changed by an outline; the mapped area is stored beside it for comparison only.
--
-- points is "lat,lng;lat,lng;..." in order round the shape, 6 decimal places, the closing point not repeated. The server checks it
-- (3 to 200 corners, real coordinates, no crossing sides) before it is stored.

CREATE TABLE IF NOT EXISTS ag_area_outlines (
    id               UUID PRIMARY KEY,
    tenant_id        UUID          NOT NULL,
    farm_id          UUID          NOT NULL,
    area_id          UUID          NOT NULL REFERENCES ag_production_areas (id),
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
    CONSTRAINT ck_ag_area_outlines_count CHECK (point_count BETWEEN 3 AND 200),
    CONSTRAINT ck_ag_area_outlines_area  CHECK (area_hectares > 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_ag_area_outlines_area ON ag_area_outlines (tenant_id, area_id);
CREATE INDEX IF NOT EXISTS idx_ag_area_outlines_farm ON ag_area_outlines (tenant_id, farm_id);
