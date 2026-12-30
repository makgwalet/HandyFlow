-- V1540: earthmoving and plant hire is a kind of business of its own at sign-up. It was hidden inside "Construction or earthmoving".
-- Companies that signed up before keep the answer they gave.
--
-- ROLLBACK (a company that chose EARTHMOVING keeps the word; it is only a description):
--   DELETE FROM business_types WHERE code = 'EARTHMOVING';
--   UPDATE business_types SET sort_order = sort_order - 1 WHERE sort_order BETWEEN 6 AND 18;
--   UPDATE business_types SET label = 'Construction or earthmoving' WHERE code = 'CONSTRUCTION';
--   UPDATE business_type_modules SET sort_order = CASE module_key WHEN 'earthmoving' THEN 1 WHEN 'contracting' THEN 2 ELSE 3 END WHERE business_type = 'CONSTRUCTION';
--   DELETE FROM flyway_schema_history WHERE version = '1540';
UPDATE business_types SET sort_order = sort_order + 1 WHERE sort_order BETWEEN 5 AND 17;
INSERT INTO business_types (code, label, sort_order) VALUES ('EARTHMOVING', 'Earthmoving, yellow machines or plant hire', 5);
UPDATE business_types SET label = 'Building or construction' WHERE code = 'CONSTRUCTION';

INSERT INTO business_type_modules (business_type, module_key, sort_order)
    SELECT 'EARTHMOVING', v.k, v.n FROM (VALUES ('earthmoving', 1), ('fleet', 2), ('contracting', 3)) v (k, n) WHERE EXISTS (SELECT 1 FROM module_catalogue c WHERE c.key = v.k);
UPDATE business_type_modules SET sort_order = CASE module_key WHEN 'contracting' THEN 1 WHEN 'earthmoving' THEN 2 ELSE 3 END WHERE business_type = 'CONSTRUCTION';
