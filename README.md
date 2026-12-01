# Village Works

A Fabric mod for Minecraft 26.2 that commissions villagers for public works.
See [implementation plan](IMPLEMENTATION_PLAN.md) for long-term design and progress.

## Phase 5G — road extensions and intersections

Install `build/libs/village-works-0.5.7.1.jar` on client and server. Road data v11 reads earlier saves.

- Click a waypoint rod on a completed road and choose **Extend from waypoint**.
  The new project starts at that rod and inherits the parent road's design.
  Register a new waypoint on the extension, then survey and commission it
  through the usual workflow.
- Surveys compare a direct route with joining an intact completed road,
  following it, and branching toward the next waypoint. Resurvey an existing
  design to try the new routing. Blue-green particles mark reused paving. Shared cells retain the
  existing road's blocks and ownership, with no new materials or work.
  Incompatible grades, occupied fixtures, and damaged paving must be avoided.
- The completed road that originally built the shared paving retains its
  maintenance responsibility.

## Phase 5F — road maintenance and resurfacing

Install `build/libs/village-works-0.5.6.jar` on client and server. Road data v10 reads earlier saves.

- On a completed road, open **Road maintenance**. Scan for repairs or choose
  a new paving material. Use **Whole road** or select an individual section.
- Repairs restore missing recorded paving, supports, slabs, walls and lights.
  The scan leaves intact blocks alone and reports conflicts and unloaded
  columns. Resurfacing replaces paving within the chosen area and retains
  existing road geometry and fixtures.
- Use **Show preview** and review the material estimate before choosing a
  worker. **Discard estimate** returns to the completed road. In Creative,
  `/vw testbuild` and `/vw testundo` can preview the block changes.
- Paid work uses normal camp supplies and can be paused and resumed.
  Cancelling leaves completed operations in place, including any resurfacing
  that has already finished.

## Phase 5E — road material palettes

Install `build/libs/village-works-0.5.5.jar` on client and server. Road data v9 reads earlier saves.

- Open **Construction planning → Design → Material palettes**. Edit the
  road surface and edges separately. Click a material to cycle its weight
  from 0 through 25, 50, 75 and 100. The first nonzero weight starts a custom
  mix for that part of the road. Weights are relative, so 25 and 75 give a
  1:3 mix across many cells. Actual quantities are shown in the estimate.
- Choose **Restore style default** to return that part of the road to its
  built-in mix. For an exact weight, use
  `/vw palette <false for surface | true for edge> <material> <0–100>`.
- A palette edit refreshes the estimate on a surveyed road. Use the preview
  and Creative `/vw testbuild` to see the result. Physical construction
  uses the shown materials from camp supplies. Paid plans lock the palette.
- Paving choices include dirt paths, coarse dirt, packed mud, mud bricks,
  stone, cobblestone, stone bricks and bricks.

## Phase 5D — tree routing, clearing, and replanting preview

Install `build/libs/village-works-0.5.4-preview.2.jar` on client and server.
Road data v8 reads earlier saves.

1. Resurvey the low-canopy route at its previous width and grading to test
   whether a short bend avoids cutting into the ground.
2. Refresh construction planning on a route where a low branch still
   forces a cut, or where a tree blocks the wider road footprint. Enable
   **Propose tree clearing** in **Features**. Pink particles mark planned
   clearing and green particles mark the replacement sapling. Toggle the
   feature off to compare the existing grade without tree work.
3. Use Creative `/vw testbuild` and `/vw testundo` to check the proposed
   changes, or commission construction and choose **Approve clearing &
   build**. For physical construction, put matching saplings in the camp
   supplies chest. Workers clear the planned logs and obstructing leaves,
   recover usable materials, and plant the replacement outside the road.
4. Preview supports eligible single-column oak, birch, spruce and cherry
   trunks. It skips ambiguous trunks, persistent leaves and trees without
   a suitable replanting site. The centerline must be walkable for surveying.

## Phase 5C — slab transitions and retaining walls preview (0.5.3.1)

Replace the previous JAR on client and server with
`build/libs/village-works-0.5.3.1-phase5c-preview.jar`. Back up your test world:
road data v7 reads v1–v6; existing plans and paid jobs remain unchanged.
New roads default to slab transitions on and retaining walls off. Older
roads migrate with both features off; enable them on editable roads as desired.

### Survey and grading fixes

Choose width and grading in Survey setup before commissioning. If routing
fails, the same menu opens with the selected settings and a retry hint.
Try the survey at bedtime and confirm the worker stays on task and returns
to its normal schedule afterward. Refresh the construction estimate for an
existing surveyed road to see the revised grade, then use Creative test
build and undo to compare the result against the original terrain.

### Test checklist

1. Survey a road that has a level approach to a one-block rise or drop.
   In **Construction planning → Features**, toggle **Slab transitions**.
   Footpaths/country trails use jungle slabs; country/town roads use mud
   brick slabs. Slabs are bottom half-blocks on top of the lower road
   surface, across eligible lanes, preserving the original grade and paving.
   Look for turquoise preview particles, actual slab quantities and labor.
2. Test both uphill and downhill, ideally a terraced route. A continuous
   one-block-per-cell staircase cannot become a walkable half-step route
   without regrading, so the planner deliberately skips those locations.
   Sites with insufficient clearance (three clear blocks before the slab)
   or other reservations are also skipped. No general terrain landscaping.
3. Survey a moderately/extensively graded road with an exposed 2–4 block
   cut/fill edge. Toggle **Retaining walls** on. Purple preview identifies
   stone-brick retaining work. Cut faces replace only exposed natural
   blocks immediately beside excavation. At a supported drop, stone bricks
   face exposed fill or natural foundation below the paving. Existing holes and large
   drop-offs are not automatically filled. Unsafe/overlapping wall sites
   are skipped. Stone bricks are consumed for actual wall blocks.
4. Use the existing Creative instant testbuild/undo to inspect transitions
   and wall faces, or commission physical construction. Provide jungle or
   mud brick slabs, stone bricks and normal road/light materials. Withhold
   optional materials to confirm independent road work still proceeds.
   Verify workers don't overwrite protected terrain, slab clearance is
   sufficient and no existing road is changed unintentionally.
5. Restart during construction; paid plan, task progress and cargo persist.
   Feature toggles are locked once construction is commissioned.

Four labor units per slab or retaining-wall block by default, configurable
through the existing per-kind labor settings. Low canopy can still cause
a short trench for clearance. Selective tree clearing and replanting are
planned for Phase 5D, followed by custom palettes in Phase 5E.

## Phase 5B — roadside lighting preview (0.5.2)

Replace the previous JAR on client and server with
`build/libs/village-works-0.5.2-phase5b-preview.jar`. Back up your test
world: road data v6 reads v1–v5, and employment remains v3. Existing paid
jobs, completed roads and saved plans are unchanged. New road projects
default to lighting on; old projects migrate with lights off to avoid
unexpected additional tasks. Enable lighting on an editable old road if
desired (no new survey fee). Paid construction stays locked.

### Test checklist

1. Survey a 35–65 block road. Open **Construction planning → Design** and
   use **Lights: ON/OFF**. Toggle off and on; road geometry and survey fee
   should remain unchanged. Estimate shows the number of planned light
   posts and skipped unsafe sites, and material quantities include one
   birch fence and one torch per light. Default labor is three units per
   light (two for fence, one for torch).
2. Show preview: gold elevated particles mark lights. Posts are outside
   the road edge, approximately every 16 blocks on alternating sides,
   using nearby safe sites. Roads shorter than eight blocks may get
   one light if long enough and a safe location fits. Protected,
   unsupported, unloaded or reserved positions are skipped, not fatal.
3. Optional: use the existing Creative instant test-build/undo command
   to inspect the finished road and lamps before commissioning.
4. Commission physical construction with one or more workers. Supply
   birch fences and torches, along with road materials. The fence is
   placed before its torch. Try withholding torches: workers should
   continue road construction and fence placement, then finish lights
   when supplied. Verify real illumination at night and no extra
   consumed material. Stop/restart while only some posts are complete;
   progress and cargo persist.
5. Try nearby trees, other road plans/markers and camps. At planning,
   unsafe lamp locations should be skipped. If a planned light site
   changes after construction is paid, the normal protected-block
   validation blocks work rather than overwriting it; clear the
   obstruction and resume. No automatic grading of lamp foundations.

The user accepted 0.5.2 after in-game testing. Broader multiplayer and
load validation remain outstanding. Retrofitting completed
roads, custom lamp designs, walls/stairs and intersections are later
Phase 5 work.

## Phase 5A — multiworker construction preview (0.5.1)

Replace the previous mod with `build/libs/village-works-0.5.1-phase5a-preview.jar`
on client and server. Back up your world first: road saves migrate v1–v4 to v5,
including paid in-progress jobs and their carried supplies. Employment stays v3.
Do not downgrade after saving.

### Test checklist

1. Survey a 30–60 block road and hire at least two roadworkers with a campsite.
   Commission construction as before with the first worker (labor paid once).
   Open **Construction progress**, select **Add worker**, and confirm a second
   available worker. This does not charge more labor; normal villager
   recruitment fees still apply when hiring. Up to eight crew members per road.
2. Stock the shared camp supply chest with actual required blocks. Watch both
   workers simultaneously gather and build. They share the same road/task
   progress but have separate cargo; prefer different 16-point sections.
   Even on a short road they can work on different columns in the same section.
3. Select a crew member in Construction progress to see their claimed section,
   status, supply and recovered cargo. A claim exclusively reserves that
   column's next tasks until finished, blocked by missing supplies, or released.
4. Withhold one material and verify other workers and other eligible sections
   continue. Refill the chest; the crew should complete previously skipped work.
   Check that material use and recovery match the single paid plan, not the
   number of workers.
5. Pause/resume and restart while two workers are active. Claims and each
   worker's carried inventory should persist. Try a worker's death: other
   builders continue; the lost worker's saved job cargo is handed off to a
   surviving crew member. Select **Replace worker** on that member, or remove
   the unavailable member. If no living members remain, the road is blocked
   until a replacement is assigned. Healthy replacements require pausing first.
6. Select a crew member to remove them (at least one must remain). Their cargo
   passes to a remaining member and their claim releases; no labor refund.
   If construction is paused/blocked, explicitly resume after replacement.
7. Complete the road: the crew's remaining supplies/recovery are returned
   to camp before the road is marked complete. Test cancellation separately:
   all carried cargo returns to the owner, completed blocks stay, labor
   is not refunded. Different camps can support the same road if in its
   dimension, but a shared camp is recommended.
8. For long roads, automatic shared-camp relocation only begins when other
   active crew members at that camp also have distant claims; unrelated
   busy workers veto moves. Otherwise the camp remains in place.

The user accepted 0.5.1 after in-game testing. Broader multiplayer and
load testing remain outstanding. Existing
hard-crash cross-save atomicity and navigation limitations remain. Roadside
lighting, stairs/walls, palettes, repairs/upgrades, extensions, bridges and
tunnels are later Phase 5 subphases.

## Phase 4 — physical construction preview (0.4.1)

Replace the old jar with `build/libs/village-works-0.4.1-phase4-preview.jar`
on both client and server. Back up the test world; road saves migrate from
v1–v3 to v4, while employment saves remain v3. Do not downgrade after saving.
Phase 4 is accepted for progression at 0.4.1. The testing checklist remains
useful for regression and disposable-world testing. See the implementation
plan for Phase 5 subphases and known limitations.

### Test checklist

1. Survey a short road (around 20–35 blocks, preferably gentle terrain) and
   ensure its plan is buildable. Keep Phase 3's worker and camp, or hire one.
2. Open a road marker and select **Commission construction** (or **Construct**
   in construction planning). Choose an available worker with a campsite,
   review the labor quote, and select **Pay & start construction**. Survival
   consumes the quoted emeralds once; Creative labor is free. Materials are
   still required in Creative for this physical construction preview.
3. Stock the supply chest with the actual planned blocks. Do not put emeralds
   in the chest. Try leaving a required material out: independent vegetation
   clearing, excavation, free path conversion and supplied tasks throughout
   the entire road can proceed. Earlier incomplete sections no longer prevent
   work farther along the route; the worker waits only after exhausting
   available work and checking camp inventory.
   Add it to the chest and watch the worker resume automatically.
4. Watch during daytime: the worker visits the camp depot, carries a limited
   inventory, approaches the planned cells, swings a shovel/pickaxe and
   changes one operation at a time. The recovered-material chest receives
   real block drops; reusable recovered blocks are withdrawn before fresh
   supplies. Operations are grouped by nearest route point in 16-point
   sections, and each column's dependencies remain ordered.
5. Reopen the marker or use `/vw construction` with the road selected to see
   progress, sections, status, paid labor, carried stock and remaining
   materials. Finished footprint cells are green in the particle preview.
   Pause and resume with no second labor charge; try restarting mid-work.
6. Test a new obstruction (e.g. a chest/tree in an upcoming road column).
   The builder must not destroy a protected or changed block. Remove the
   obstruction and use **Resume / retry**. Kill a test worker or pause the
   job and dismiss them; choose **Replace worker** to continue the saved
   job with another available worker without paying labor again.
7. Observe night: after the configured work window, the worker returns to
   camp and attempts to sleep in their assigned bed, then resumes next day.
   In an expendable Creative world, `/time set day` can make testing faster.
8. For a longer road, when a new section is at least 128 blocks from a camp
   with auto relocation enabled, the workers should attempt a safe move
   near the new work section; if no suitable site exists, retain the current
   camp. When construction finishes, the worker returns remaining stock
   and recovery to the corresponding chests.
9. Test **Cancel construction** separately: completed blocks remain, carried
   cargo returns to the owner, and paid labor is not refunded.

### 0.4.1 refinements

Chest labels now use a server-tick focus check (rather than one-second polling).
Boat routing checks hull width, avoids blocked corner targets, permits safe
adjacent-bank docking, and temporarily avoids a stalled waypoint. Re-test the
same shoreline; narrow or impassable water channels still may need a different
route. No save-format changes.

### Configuration

In `config/village-works.properties` the normal labor calculation still
uses the Phase 2 settings. Additional optional keys:

| Key | Default | Meaning |
|---|---:|---|
| construction.carryLimit | 128 | Target number of carried items (recovery may temporarily exceed it) |
| construction.relocationDistance | 128 | Distance threshold, blocks |
| construction.workStart | 0 | Daytime tick to begin work |
| construction.workEnd | 12000 | Daytime tick to return to camp |
| travel.maxCenters | 16 | Maximum temporary ticket centers per update |

Tickets expire after 80 ticks, follow active workers and hold the depot/next
work section rather than the entire road. One worker builds each paid road
in this phase; multiworker section claims are Phase 5. Construction saves
progress, cargo and payment separately from the world block/chest data;
normal reload is supported, but hard-crash cross-save atomicity is not
guaranteed. Difficult navigation, inaccessible banks, obstructions and full
chests may require intervention. No live server deployment yet.

## Phase 3 — employment and camps reference (0.3.4)

Replace the old jar with `build/libs/village-works-0.3.4-phase3-preview.jar`
on both client and server. Back up your test world first. The custom roadworker
profession and outfit require the mod on both sides.

1. Survey a road using an unemployed adult villager as before. The first
   commission costs 3 emeralds and establishes employment without an extra
   recruitment fee. Alternatively, choose **Hire for surveyed road** on an
   unemployed villager to hire for a buildable existing survey.
2. The worker should change outfit, walk to the campsite near the first
   waypoint, and set up their camp on arrival if safe terrain is available. Use `/vw camps` to find it.
   If no site fits, select the pending camp, choose **Place camp**, place a
   fresh unregistered campfire on suitable ground, right-click
   it and confirm. Leave space around the campfire for tents and chests.
3. Right-click the campfire or worker to inspect assignments, supplies and
   management options. Aim at either camp chest to see its label. Put some items in both camp chests. Assign another
   surveyed road and inspect the queue; unassign it again. In the historical 0.3.4 build, no actual road
   construction or labor payment occurs.
4. Hire another unemployed adult for the same road: recruitment costs 5
   emeralds by default in Survival (Creative exempt), and a new tent should
   appear after that worker reaches camp if there is space in any of four orientations, including nearby
   flat ground at a different elevation. A survey commissioned by a new additional worker
   costs the survey fee plus recruitment. The server configuration setting
   `employment.additionalWorkerFee` controls recruitment.
5. Select **Relocate camp**, place a new unregistered campfire on suitable ground
   in the same dimension, right-click it, and confirm. The camp remains
   intact until its living workers reach the old fire. They then pack the
   tents and shared equipment, walk to the new fire and rebuild. Verify both
   chest inventories at the destination. Restart while traveling to test the
   persistent order. The player-placed new fire becomes camp equipment.
   To move just one worker, use **Transfer to another camp** in their menu.
   With other workers remaining, only the departing worker's tent moves;
   the shared chests remain. If they are the last worker, both chest
   inventories move, with destination capacity checked before packing.
   Stand back and watch workers travel without teleporting.
6. Restart the world and verify employment, camp location, queues and chest
   contents persist. Dismiss one worker, then the last worker, confirming each
   action. Only matching recorded camp equipment should be removed; final
   dismissal returns chest supplies to the player. Test on a disposable world.

**New in 0.3.3:** For an employed worker surveying a different road, choose
**Survey from current camp** or **Relocate & survey** on the final confirmation.
Relocate creates a safe new campsite near the target road or joins its
existing camp. Only the selected worker moves; coworkers and shared supplies
stay behind. If the departing worker is the last member, shared equipment
and supplies travel too. Survey starts after the camp journey completes.
The normal survey fee still applies, with no additional relocation cost.
Try a worker on one shore and a road/camp on the opposite shore of a water
gap: ordinary land paths are preferred; a bounded water-surface fallback
launches a reusable vanilla oak boat when needed. The worker rides and rows
it across, then dismounts and recovers it at a reachable bank. No bridges or
water-crossing road surfaces are added; deep/steep/blocked banks may still
require a usable route. The boat needs room to launch and float; a narrow or
obstructed channel may pause travel. Boats are reusable worker equipment,
not free player items. Test that no boat remains after landing.

The 0.3.1 employment preview passed the user's in-game checklist;
The user accepted the 0.3.4 Phase 3 gameplay build. Camp members attempt to idle near and claim their own bed
in loaded chunks. Automatic relocation preference is saved, but automatic
worksite relocation, working schedules, construction chunk tickets, shovel animations,
construction materials consumption and labor payment are Phase 4 work.
Multiworker construction is Phase 5. Camp placement requires flat clear terrain;
a damaged or changed depot must be repaired before moving/dismantling it.
Existing 0.3.0 camps retain their chests and tents; generated camp rods are
removed when loaded, and the campfire becomes the interaction point.
Employment save format v3 reads v1/v2; do not downgrade after saving.
The 64-block survey-worker restriction is removed. Workers navigate in bounded
legs; short-lived travel tickets follow active workers (up to 16 ticket centers
per update, expire after 80 ticks). Survey planning still requires loaded
same-dimension markers and route terrain for preflight; existing surveyed
roads can be assigned/hired at any distance within the same dimension.
Road construction is introduced in Phase 4 above. Travel is not guaranteed across impassable
terrain, and an obstructed arrival waits until the destination is clear.
A packed camp's chest contents are persisted in the transit order. All living
workers must reach the pickup/drop-off point before a group move proceeds.
Previously unloaded workers with no recorded position may need to be loaded once.
A journey interrupted by loss of all its living participants currently needs
recovery; do not use this preview on a production world.
Employment records are stored in `villageworks/employment.dat` separately
from road records. Cross-save crash consistency of world edits, inventories,
payments and registry updates is not yet guaranteed.

## Phase 2 — construction planning test build (0.2.5)

Replace your previous Village Works jar with `build/libs/village-works-0.2.5-phase2.jar` on client and
server as applicable. Back up the test world before upgrading; Phase 1 road
data migrates automatically on save, but Phase 1 cannot read the new data format.

1. Open a registered rod, choose **Construction planning**. In the Design tab, choose from
   Footpath (1–2), Country trail (2–3, default), Country road (3–4), Town road (4–5).
2. If already surveyed, select **Refresh estimate** on legacy projects; new
   surveys generate estimates automatically. Changing styles or grading on a
   surveyed road rebuilds the footprint without another payment.
3. Select **Show preview** and compare widths. The seeded footprint and materials
   are stable for the same project, settings, survey and terrain. Try a narrow
   survey near trees, then switch to a wider road; it should try a local shift
   without resurveying. If the local shift cannot fit, right-click an unemployed
   villager, choose the road and choose the wider style to commission a 3-emerald
   width-aware resurvey. It searches for a different route and checks the
   entire footprint before payment. Existing estimates need **Refresh** for
   the new construction planner.
4. Compare grading near a slope: Minimal follows natural surface (no cut/fill),
   Moderate permits one block of grading; Extensive has no fixed depth limit.
5. Open the Estimate tab to inspect estimated labor, material quantities, blocked/unloaded cells and
   reserved rods. Green particles from Phase 1 are replaced by colors:
   tan dirt path, brown coarse dirt, clay packed mud, rose mud bricks, gray stone;
   orange cut, blue fill, red blocked/changed, yellow reserved waypoint.
6. Put a protected obstruction within the wider footprint and refresh. Red
   cells and an incomplete estimate should appear, with no destructive actions.
7. Restart and inspect the selected style, grading, plan and cost. A waypoint
   edit invalidates both survey and plan; a new 3-emerald survey rebuilds them.

Planning does not place or remove blocks, consume materials or charge labor.
Every newly commissioned survey costs 3 emeralds in Survival; local style/grade
adjustments and estimate refreshes remain free. A failed route search costs
nothing; an interrupted survey can be retried free with unchanged settings.
Save format v3 migrates v1/v2; older versions cannot read the v3 save.
The 0.2.1 sampler finds ground beneath canopies and branches (within 32 blocks
of the heightmap), requires only two blocks of final headroom, and treats
flowers, grass, ferns, leaf litter, petals and similar ground plants as clearable
vegetation. Leaves/logs in the actual headroom remain protected.
Refresh older estimates to apply this fix. Commission a new survey if the old route
avoided a forest unnecessarily. The dedicated planning UI requires the mod
on the client and server; server-only installations retain native dialogs.
Materials are gross required inputs (excavation recovery not credited yet).
Registered marker columns are reserved and do not generate tasks.
Planning uses the surveyed route as a local corridor: it considers sideways
shifts of up to two cells at each station and smooths the longitudinal grade,
preserving every waypoint and keeping connected cross-sections. Extensive
grading has no fixed cut/fill depth cap, but still respects world bounds,
protected blocks, water, loaded chunks and the 250,000-operation planning budget.
The local optimizer is not a global reroute. A width-aware survey first tests
the exact planned footprint and then searches a larger bounded area with
turning and diagonal clearance checks if needed. It rejects a nonbuildable
candidate without charging. If the search still fails, adjust waypoints,
load terrain or select a narrower style or more permissive grading. Bridges and tunnels remain future
features. Diagonal widths are nominal and may widen at
turns. Natural-looking block types cannot distinguish all player-placed
terrain; future execution must revalidate protected blocks and state.
The particle preview is not a literal block-rendered ghost.

Labor config: `config/village-works.properties` on the server. Default base 3
emeralds, 40 units per emerald; individual CLEAR, CONVERT, REPLACE, CUT and FILL
weights can be changed, then restart.

Core, planning and dialog codec tests pass. This package was compiled directly
against cached 26.2 dependencies; actual game launch and Gradle build are
unverified for this revision.

## Instant test construction (Creative operator only)

This is a developer/test-world shortcut, not the future villager construction
system. Back up the test world before use.

1. Select a road, finish its survey, choose style/grade and **Refresh** the plan.
2. Resolve red blocked/unloaded cells so the entire plan is buildable.
3. In Creative mode with commands enabled, run `/vw testbuild`, then select
   **Apply test road** in the confirmation dialog.
4. The actual planned blocks are cleared, graded and placed without drops,
   material consumption, labor fee, worker travel or project completion.
   Registered rods remain untouched. No changes are made if preflight fails.
5. Run `/vw testundo` to restore the latest test edit in this server session.
   Undo requires unchanged test blocks and loaded chunks; it is not a backup
   and is lost on restart. Refresh estimates after undo if needed.

The command is restricted to the owner's surveyed road in its dimension,
Creative operators, loaded chunks and at most 10,000 footprint cells/operations.
It rechecks the saved plan against live terrain and refuses stale or protected
inputs. Normal block side effects are suppressed for the test edit; it is
intended to visualize the layout, not validate construction physics.

## Phase 1 — surveying reference

Minecraft 26.2, Java 25, Fabric Loader 0.19.3+, Fabric API 0.158.0+26.2.
Use the current Phase 2 jar above for these surveying steps; do not install multiple versions.
For dedicated multiplayer install on the server; single-player install locally.
Native dialogs, labels and particles work with a server-only install.
Install Village Works on both client and server for the drag-and-drop list;
server-only clients get up/down buttons.

### Test checklist (disposable world)

1. Place two upright lightning rods on mostly open grass 10–30 blocks apart,
   at a diagonal angle. Right-click the first with a name tag.
2. In the registration dialog type a road name and select **Create road**.
   Right-click the second with a name tag and select **Append to selected road**.
3. In survival, put three emeralds in inventory. Right-click a nearby adult
   unemployed, non-nitwit villager with an empty hand, select a road and its
   proposed width/style, then confirm the survey.
   Creative intentionally skips name-tag and emerald consumption.
4. Wait until the villager checks the route and the completion message appears.
   Right-click a registered marker or click **View road** in the completion message.
5. Select **Show preview**. The proposed route should use diagonal steps,
   avoid obstacles and prefer gentle grades; colored particles mark the road footprint.
   Red particles indicate a changed or obstructed surveyed cell.
6. Register a third rod and select **Insert marker** with position 2.
   Verify the preview is invalidated and the next commissioned survey costs 3 emeralds.
7. Check the floating "Road name - number" labels above rods. Open a rod and
   verify the clicked waypoint is highlighted. Choose **Reorder waypoints**,
   drag rows, and save; numbers should update and the survey become invalid.
   Cancel should leave the order untouched. Remove a waypoint and resurvey.
8. Restart the world and open a registered marker; the project, markers, retry credit,
   and route should persist. Existing 0.1.0 routes keep their old geometry until
   resurveyed (3 emeralds). Test payment for both initial and repeat surveys.
9. Confirm that a blocked route fails before charging, and that a lost worker
   allows a free retry. In multiplayer, verify another player cannot edit your road.

Fallback commands: `/vw list`, `/vw create <name>`, `/vw append`,
`/vw insert <position>`, `/vw move <from> <to>`, `/vw remove <position>`,
`/vw details`, `/vw preview`. To commission through a command, first interact
with an unemployed villager to obtain the offer. Marker indexes start at 1.
Project selection is session-local; the road is persistent.

### Scope and caveats

Phase 1 is the surveying milestone. The original 0.1.0 test was successful in
the user's game; 0.1.3 compiles and passes core and native-dialog codec tests but
has not itself been launched in Minecraft. The normal Gradle/Loom build remains
unverified due to local socket restrictions. The jar was packaged directly from
the compiled Java 25 classes using the cached named Minecraft 26.2 runtime.
Surveying is limited to loaded terrain (512 Manhattan blocks per segment,
bounded A* search). Full controlled chunk loading, custom worker AI/roles and
cross-save payment resilience remain follow-up work. Width, surface styles,
grading and construction estimates are Phase 2. No construction or camps yet.

Normal build: `./gradlew build` with Java 25.
