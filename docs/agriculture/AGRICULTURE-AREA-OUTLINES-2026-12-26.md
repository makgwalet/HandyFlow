# Agriculture area outlines: fields, camps and the farm boundary on a map (patches 1038 and 1039)

Owner choices (26 Dec 2026): draw **production areas** (fields and camps), not a farm boundary; **click corners on the map**; the **mapped area is shown beside the typed size and changes nothing**; the map shows **outlines and names only**.

## What it does

- On a farm's **Areas** tab a **Map** button opens a map. Each area that has an outline is drawn on it with its name. Hover an outline to see its name, type, and the mapped area beside the typed size.
- A person who can edit the farm's setup (`AGRICULTURE_FARM_SETUP_MANAGE`) chooses an area, clicks its corners, drags a corner to move it, right-clicks to remove one, and saves. **Redraw** starts from the saved corners. **Remove outline** removes only the outline; the area stays.
- Seeing outlines needs `AGRICULTURE_READ`. No new permission is registered.

## Rules (checked by the server, `AgOutlineRules`)

- 3 to 200 corners, in order round the shape; a repeated last corner is dropped.
- Every corner is a real place (latitude -90 to 90, longitude -180 to 180); corners are rounded to 6 places (about 10 cm).
- Two corners in a row at the same place are refused. Sides that cross or touch each other are refused. A flat line (no area) is refused.
- The area is the flat area of the shape on a local projection, to 2 places. It is a guide to compare with the typed size, not a survey and not a legal boundary.
- The typed size of an area is **never changed** by an outline. The screen shows "Mapped X ha, typed Y ha: larger/smaller by Z ha (N%)". No gap is called too big, because no limit has been chosen.

## Storage and routes

- Migration `V1517`: one new table `ag_area_outlines` (one row per area, unique on tenant + area, points as text `lat,lng;lat,lng`, point count 3 to 200, area above 0). It adds no permission and starts empty, so nothing changes on the day it runs.
- 3 routes: `GET /farms/{farmId}/area-outlines`, `PUT /production-areas/{id}/outline`, `DELETE /production-areas/{id}/outline`. The farm access rules already place them (a farm route and two production-area record routes); pinned counts moved on purpose from 221 to 224 (A 44, B 8, C 153, D 19; FARM 52).
- A deleted area's outline is left out of the farm list.
- The map uses OpenStreetMap tiles like the dashboard and fleet maps. It loads only when the Map button is opened.

## Not done (on purpose)

- A farm boundary, colouring by crop or herd, importing outlines from a file, drawing on a phone, and offline use.
- Not run: Maven, JPA queries, the real security chain, a browser and a real map.

## Farm boundary (patch 1039)

Owner choices (26 Dec 2026): **no check** that a field lies inside the boundary (it is only shown); the **same right** as fields (`AGRICULTURE_FARM_SETUP_MANAGE`, no new permission); the mapped farm area is **shown beside the typed total hectares and changes nothing**.

- The same Map has "Whole farm boundary" in the "Draw the outline of" list. It is drawn as a green dashed line with no fill, so fields stay visible. Same corner rules (`AgOutlineRules`). One boundary per farm; drawing again replaces it; **Redraw boundary** starts from the saved corners; **Remove boundary** removes only the boundary.
- Migration `V1518`: one new table `ag_farm_boundaries` (unique per tenant + farm, linked to the farm, same checks), empty, no permission.
- 3 routes: `GET`, `PUT`, `DELETE /farms/{farmId}/boundary`. Pinned counts move on purpose from 224 to 227 (FARM 55; A 47, B 8, C 153, D 19). The GET returns nothing when no boundary is drawn.
- Saving needs a usable farm (not archived); reading works for any farm of the tenant.
- Not done: any check of fields against the boundary, and the sum of field areas next to the boundary area.

