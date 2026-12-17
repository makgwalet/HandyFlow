# HandyFarm app: which writes should work offline (proposal, for the owner's decision)

Status: PROPOSAL. Nothing built. No code changes with this document.
Date: 2026-12-17. Written from the app and server code as they are today.

## What works offline today (facts)

- **Two writes queue:** recording a weight for an animal, and for a group. Everything else (treatment, mortality, planting, input applied, scouting, harvest, stage changes) needs a connection and shows an error without one.
- **How the queue behaves (0786):** each write gets a key before the first try and sends it every time, so a write that reached the server but lost its reply is not recorded twice. The queue replays in the order written, on its own, every 30 seconds, at start and when the app comes to the front. A "no reply", server-busy or sign-in-expired answer keeps the write waiting. Any other refusal (validation, permission, a farm the person lost access to) marks the write FAILED, never retried by itself.
- **The gap:** a FAILED write is only counted on the Home screen. There is no screen that shows which write was refused, why, or lets the person fix or drop it. With two simple flows this was tolerable. With more it would not be.

## What each other write does on the server (why they are not equal)

| Write | Server effect | What can go wrong on a late replay |
|---|---|---|
| Treatment (health event) | Adds a record, with withdrawal days | Little. A date, an animal or group no longer there. |
| Scouting record | Adds a record | Crop cycle no longer accepts records (closed). |
| Mortality | Marks an animal DECEASED, or reduces a group's head count, and logs the count change | The animal is already deceased or sold; the group has fewer head than the loss. Refused, and the person must work out the true count. |
| Input applied | Records it and takes the quantity out of stock | Not enough stock any more (someone else used it). Refused. |
| Harvest record | Records it, after a check on the pre-harvest waiting period | The check fails on replay (a later spray). Refused. |
| Planting, stage changes | Change the crop cycle's state | Out-of-order replays can be refused; a stage change is not a record of a fact in the field in the same way. |

## Options

### Option 1: leave it at two (cheapest)
Weights only. No risk. Field workers lose a treatment or a death entered with no signal.

### Option 2: queue the low-consequence records, after a refused-writes screen (recommended)
1. **First: a "Not sent" screen.** Lists each refused write with its label, the date and the server's reason; lets the person discard it, or (for a simple record) open the form again filled in to correct and resend. Without this, more queued flows would turn failures into silent loss.
2. **Then queue treatment and scouting records.** Little can go wrong on replay, and these are what a worker most often enters in a field with no signal.
3. **Then, only if you want them, mortality, input applied and harvest.** Each changes stock, head counts or the waiting-period check, so a late replay can be refused for a real reason. They would queue only with the "Not sent" screen in place, and the screen would say plainly "this changes stock/head count; check it".
4. **Never queue** stage changes or creating farms, animals and groups: they change what other records can attach to, and the order of replay would matter in ways the app cannot see.

### Option 3: queue everything
Not recommended: a refused mortality or harvest after the person has left the field is a count or a stock figure the farm can no longer trust.

## What I recommend

Option 2 up to step 2 now (the screen, then treatment and scouting), and decide steps 3 and 4 after a field pilot. The pilot needs real devices, which I cannot run.

## Decisions I need from you

1. Do you want the "Not sent" screen first, as above? (It is needed before more flows queue.)
2. Treatment and scouting offline: yes or no?
3. Mortality, input applied and harvest offline: now, after a pilot, or not at all?
4. Should a refused write be kept until the person discards it, or removed after some days? (I will not pick a number; the default is kept until discarded.)

## What this proposal does not claim

- It does not say any of this has run on a device; the queue, as built in 0786, has only been tested with a stand-in for storage and the network.
- It does not change who may record what: the server still asks for the same permissions (CAPTURE or the area manager permission) when a queued write is replayed, so a person who loses a permission has their queued writes refused.

## Decision (2026-12-17, owner)

**Treatment and scouting go offline** (built in 0811). Mortality, input applied and harvest stay online-only until a field pilot. Stage changes and creates are never queued. A refused record is kept on the "Not sent" screen until someone sends it again or discards it (0805). The other questions in this proposal are still open.
