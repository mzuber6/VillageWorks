# Village Works — living implementation plan

The original discussion is preserved locally in `docs/ChatLog.txt` (not tracked in Git). This plan is the repository-facing record of all design decisions.
Later decisions supersede earlier proposals. Target: Fabric Minecraft 26.2, Java 25,
loader 0.19.3, Subair multiplayer server. Standalone mod; no edits to existing mods.

## Product requirements
- Survival public works, beginning with roads, extensible to additional occupations.
- Name-tag right-click lightning rods to register ordered markers; name irrelevant,
  consume tag on registration only. Subsequent interactions open management UI.
  Create/select named projects, insert/reorder/remove waypoints, preserve ownership.
- No route preview until paid survey (3 emeralds per commissioned survey, >=2 markers).
  Worker physically surveys; automatic local planning changes and refreshes are free.
  Interrupted surveys may be retried free with unchanged settings.
  Preview client-rendered, showing width, route, grading, obstacles, supplies and cost.
- Terrain-aware weighted A* between waypoints; prefer gentle grades/existing roads,
  avoid buildings, trees, cliffs and water; minimal/moderate/extensive grading.
  No bridges or tunnels initially; flag impassable crossings. Avoid tree destruction
  unless explicitly enabled. Deterministic seeded organic styles: footpath 1–2,
  country trail 2–3, country road 3–4, town road 4–5; dirt paths, coarse dirt,
  packed mud, mud bricks, stone as appropriate. Custom palette later.
- Labor formula 3 + ceil(units/40), configurable; conversion, surface replacement,
  vegetation removal = 1 each; excavation/fill = 2; light = 3; stairs/walls = 4.
  Difficulty label informational. Survey cost separate from labor.
- Adult unemployed non-nitwit villagers; first survey/job establishes employment,
  no extra employment fee. Distinctive outfit, shovel visual, no durability/food
  management, no vanilla profession while employed. One active job, queued jobs.
  Idle workers remain employed at camp; dismiss to normal unemployed villager.
- Camps independent of workers, shared inventories, vanilla A-frame wool/fence
  tent with bed per worker, campfire, supply and recovered-material chests,
  lightning rod management marker. Approx 5x5/5x7 starting footprint.
  Camp equipment free; additional workers add tents. Dismiss removes only
  their tent, last worker dismantles camp and returns supplies safely.
  Never overwrite structures; only remove recorded camp blocks that still match.
  Relocation via marker or automatic, free, configurable default enabled,
  threshold 128 blocks, preferred new camp 16–32 blocks from worksite.
  Finish section, validate destination, transfer supplies without loss, relocate.
  If no safe site, retain old camp and notify. Permanent camp lock option.
- Pay labor with emeralds, supply actual placement blocks; no free materials.
  Path conversion/excavation/permitted vegetation removal can proceed without
  supplies. Reuse excavated materials, store recovered items, work in bounded
  16–32 block sections to avoid massive unfinished trenches. Physical navigation,
  collecting supplies, walking to task, placing blocks nearby; full-width sections.
- Daytime work, return to camp at night, rest/sleep, react normally to threats.
  Controlled chunk tickets around worker/camp, release behind worker and on
  dismissal; configurable server limits, never force-load entire planned route.
- Persistent project registry, ownership/permissions, survey and construction
  data, ordered markers, constructed footprint, progress, history, settings.
  Route locked during construction, pause before replanning; completed roads
  retain data after markers removed, accessible from camp registry/relinked marker.
  Worker death pauses/replacement; broken marker preserves data; broken camp
  depot pauses; obstruction pauses; cancel preserves finished work and returns
  supplies; restart restores state; intersections integrate where safe.
- Multiple workers share survey and camp, separate claimed sections; extra worker
  recruitment fee configurable (proposed 5 emeralds), no second survey fee.
  Multiworker execution phase 5, design core cardinality now.
- Optional roadside illumination default enabled, birch fences and torches,
  every ~16 blocks alternating sides, intersections as needed, player supplies.
  Implement phase 5. Bridges, tunnels explicitly future features.

## Architecture
Generic lifecycle AbstractProject, AbstractJob, AbstractWorkerRole; WorkTask,
ProjectPlanner, SurveyProvider, MaterialProvider, CostCalculator; WorkerCamp,
ChunkLoadingManager. IDs rather than embedded live entities. RoadProject,
RoadConstructionJob, RoadworkerRole, RoadSurveyor, RoadPlanner, RoadStyle,
RoadMarker, RoadConstructionTask specialize the generic systems. Authoritative
server edits and payment validation; client preview/GUI only. Use composition
for capabilities and avoid road-specific fields in generic job/project classes.

## Roadmap and verification
1. Core systems and surveying: scaffold, lifecycle, registry persistence, markers,
   paid surveys/free interrupted retry, terrain-aware route, preview.
2. Construction planning: styles, grading, costs, materials, tasks, obstructions.
3. Employment and camps: interaction, roles/outfit, vanilla structures, inventories,
   assignment, relocation, dismissal.
4. Physical construction: navigation, placement/recovery, schedules, chunk loading,
   progress, idle behavior.
5. Advanced infrastructure: bridges/tunnels, lighting, multiworker section claims,
   repair/maintenance, full-road and segment upgrades, walls/stairs, custom palettes,
   extensions/intersections.
6. Additional roles: forester, excavator, bridgewright, miner, farmer, builder.

Test lifecycle/marker ordering and lock, persistence/restart, deterministic route,
impossible terrain, permission and payment validation, no duplication on recovery,
camp obstruction/relocation/dismissal, missing supplies with independent tasks,
worker death, chunk limits and release, multiplayer interactions. Integration
tests in a disposable world before Subair deployment.

## Progress / checkpoint
- Original transcript recovered and preserved.
- Scaffold and first core domain primitives in progress.
- No live server changes. No published release.
- Next: integrate world persistence, marker interaction, survey workflow; verify
  mapping/API signatures against the local 26.2 dependency before integration.

### Checkpoint 2026-11-28
- Created Gradle/Fabric scaffold using existing 26.2 mod conventions.
- Added AbstractProject, ProjectStatus, in-memory ProjectRegistry, RoadProject,
  RoadMarker, and standalone CoreTest. Marker positions are one-based;
  duplicate and cross-dimension markers rejected; editing invalidates survey
  without resetting payment; active/terminal roads locked.
- CoreTest passed using Java 25 javac/java. Full Gradle build not verified:
  home cache writes denied, and project-local cache retry fails because the
  environment prohibits Gradle daemon's local listening socket.
- Remaining Phase 1: durable registry, generic job/role/task abstractions,
  validated server-side payments, real marker interactions, survey travel,
  routing and previews. Current status model is a foundation, not gameplay;
  paused-road replanning and persisted survey result data are still pending.

### Checkpoint 2026-11-29 — playable Phase 1 preview (not phase-complete)
- Added Fabric API dependency and server lifecycle/tick, block use, entity use,
  command registration hooks.
- RoadStore versioned atomic world snapshot at villageworks/roads.dat; ordered
  markers, owner, status, paid flag and route persist; interrupted survey recovers
  to planning and may be retried without payment.
- RoadPlanner bounded deterministic weighted A* with surface sampler, grade
  limit, existing dirt-path preference, conservative obstacle avoidance.
- SurveyService: name-tag rod interaction, owner-filtered project creation and
  selection, append/insert/reorder/remove, nearby tag validation, adult
  unemployed villager survey offer and explicit commission, emerald inventory
  check, checkpoint navigation, completion and per-player particle preview.
- Regression tests for lifecycle, detours, deterministic search, impossible
  terrain, persistence and interrupted survey recovery passed. Direct Java 25
  compile against cached Minecraft 26.2 and Fabric API passed. Experimental
  jar: build/libs/village-works-0.1.0-phase1-preview.jar. See README for testing.
- Still pending before Phase 1 completion: dedicated GUI rather than clickable
  chat, robust survey worker AI and job/role abstraction, bounded controlled
  chunk loading for distant surveys, route width/obstruction preview details,
  resilient payment/world-save transaction and actual client/server test.
  Phase 2 still owns full styles/grading/material and construction labor estimates.
- Full Gradle build and actual game launch remain unverified due to environment
  restrictions; direct packaging is a preview, not a production release.

### Phase 1 wrap-up — 2026-11-29 (0.1.1)
- User confirmed the initial 0.1.0 surveying workflow completed in Minecraft.
  Creative skipping payment is intentional; the L-shaped route was an artifact
  of cardinal-only routing.
- Eight-direction weighted A*, octile distances, direct-line tie-break,
  smaller slope penalty and diagonal corner clearance. Verified diagonal,
  sloped, blocked and deterministic routes. Persisted old routes are not silently
  rewritten; free resurvey uses the updated algorithm.
- Native server-driven Minecraft dialog screens for marker registration,
  naming, project selection, insertion/reordering/removal, survey confirmation,
  and preview toggle. Existing commands retained as fallback. Dialog codec
  round-trip tested against bootstrapped Minecraft 26.2.
- Added generic AbstractJob identity, survey offer bound to selected project,
  villager brain walk-target assistance, interruption notice, session cleanup,
  and refund on synchronous storage failure. Creative fee explicitly labeled.
- Preview now displays geometric horizontal route length and distinguishes
  changed/obstructed terrain from the surveyed centerline.
- Core regression suite and dialog codec test passed. Packaged
  build/libs/village-works-0.1.1-phase1.jar; README contains acceptance checklist.
  New build awaits in-game acceptance; full Gradle build still unverified.
- Treat surveying milestone as ready for acceptance. Remaining original
  Phase 1 technical debt: distant unloaded surveys and controlled chunk tickets
  (coordinate with Phase 4 worker chunk manager), robust dedicated job AI and
  role capabilities (coordinate with Phase 3/4), and crash-atomic cross-save
  payment consistency. Current worker navigation remains experimental.
  Full footprint/width/terrain overlays, construction material and labor
  estimates belong to Phase 2. No live-world deployment.

### Phase 1 UX feedback — 0.1.2
- User confirmed Survival payment works.
- Registered rods display floating "Road Name - number" labels within 32 blocks.
  Labels are per-viewer packets, not persisted world entities, and sync with
  registry order, rod existence and dimension. Nearby labels update each second.
- The dialog identifies and highlights the clicked waypoint and removes that
  specific waypoint with a labeled button. The generic from/to inputs were
  replaced by a drag-and-drop waypoint list with Save order / Cancel.
- The client receives a bounded snapshot. Server validates owner, selected
  road, session token, original marker order and permutation before applying;
  real reorder invalidates survey, unchanged order does not. Server-only
  installations get explicit up/down buttons instead of drag-and-drop.
- Core tests for valid and stale/duplicate reorder plus dialog codec tests pass.
  Full source compiles against Minecraft 26.2 and Fabric API; packaged
  build/libs/village-works-0.1.2-phase1.jar. Label packets and drag interaction
  still need in-game acceptance testing. Install same version client and server
  for drag UI; labels use standard Minecraft packets.

### 0.1.3 — reorder text rendering fix
- User confirmed floating rod labels render; reorder rows and buttons rendered
  but custom text was invisible. Corrected title, help, and row text colors
  from RGB to fully opaque ARGB. Java compilation and core checks passed;
  visual verification remains pending. JAR: build/libs/village-works-0.1.3-phase1.jar.

### Git setup — 2026-11-29
- User accepted 0.1.3 in-game (reorder text fixed). Phase 1 surveying milestone accepted.
- Track source, build configuration, regression tests, README and implementation plan; exclude caches, generated JARs, runtime logs and raw conversation transcript.

### Phase 2 preview — 0.2.0 (2026-11-29)
- Phase 1 baseline 909fff9 pushed by user; repository main tracks origin.
- Added RoadStyle/RoadMaterial/GradingMode, deterministic seeded cross-sections
  with diagonal connectors and deduplication, pure ConstructionPlanner and
  ConstructionPlan tasks (CLEAR/CONVERT/REPLACE/CUT/FILL; expected/output block
  IDs and supplied material). No world changes during planning.
- Footpath 1–2, Country trail 2–3 (default), Country road 3–4, Town road 4–5.
  Minimal follows local surface with max one-block lateral mismatch; moderate
  grades one and extensive three blocks to the surveyed centerline. Surface
  classification is conservative; protected/fluid/unloaded cells flagged,
  marker columns reserved. Widths nominal on diagonals and turns.
- Native construction planning menu, style and grading settings selectable
  before survey, refresh/rebuild after survey without paying another survey fee.
  Displays footprint, labor, difficulty, gross material needs, cut/fill, clear,
  blocked/unloaded/marker counts, and example obstruction reasons.
- Full-width color-coded particle preview; red for blocked/changed, orange cut,
  blue fill, yellow reserved rod, distinct material colors. Live validation of
  first expected task inputs and surface height. No ghost block rendering.
- Server labor config in config/village-works.properties: base, units/emerald,
  editable operation weights. Default 3 + ceil(labor/40).
- RoadStore v2 persists settings and task snapshot, reads v1 projects with default
  style/grade and preserved survey paid flag. Downgrading after v2 save requires
  restoring a backup. Markers edits and new surveys invalidate old plan.
- Core, PlanningTest (flat widths, deterministic palette, diagonal connectivity,
  material counts, grading, blockers, marker reservations, persistence/v1 migration)
  and native dialog codec tests passed. Compiled against cached Minecraft 26.2 and
  Fabric API. Test JAR build/libs/village-works-0.2.0-phase2.jar; in-game acceptance
  pending. Gradle build still unverified.
- Remaining refinement: footprint-aware rerouting and steep centerline grading,
  exact diagonal width/curved layout tuning, recovered materials credit, actual
  block-state and protection revalidation when implementing physical construction,
  including multi-block vegetation and falling blocks. No automatic bridges/
  tunnels, no labor payment or road construction in this phase.

### Phase 2 UX / forest feedback — 0.2.1
- User likes the existing particle preview; keep it. User disliked the dense
  native construction planning dialog.
- Shared surveying/planning terrain sampler uses no-leaves heightmap, bounded
  scan down to natural ground/fluid, ignores overhead canopy above two-block
  final headroom. Flowers (excluding leaf blocks), grass, ferns, leaf litter,
  petals, wildflowers and similar small plants are clearable, not obstructions.
  Logs and solid leaves within actual headroom remain protected. Cutting checks
  only the final desired clearance, and preview rechecks low obstructions.
- Dedicated client PlanningScreen with Design and Estimate tabs, selected
  style/grade controls, scrollable estimate/material/site notes, and footer
  actions. Server-authoritative state via bounded PlanningPayload; older
  server-only dialog fallback retained. Existing particle visuals unchanged.
- All core, planning (canopy/vegetation/cut-clearance regression), and native
  dialog codec tests passed; compiled/packaged 0.2.1. New UI still requires
  in-game visual acceptance. Refresh saved estimates and resurvey old routes
  as needed; save format unchanged from 0.2.0.

### Phase 2 UX / instant test build — 0.2.2
- User accepted the construction-planning UI. Applied the same dark/green
  style to rod registration, project list, road details and survey picker.
  Scrollable waypoint rows can be focused before insertion/removal; existing
  reorder screen and native server-only fallback remain.
- Interacting with an adult unemployed villager opens eligible roads owned
  by the player in that dimension (no prior selected project required).
  Player chooses a road, then explicitly confirms fee. Worker proximity,
  eligibility, ownership and offer are revalidated server-side.
- Development-only /vw testbuild (Creative operator, selected READY owner
  road) opens confirmation tied to exact plan and token. Preflight regenerates
  plan; refuses stale, blocked, unloaded, out-of-bounds or protected inputs,
  missing rods, and >10k cells or tasks. Applies final block states derived
  from the same planned task chain, no drops, cost, inventory changes or
  completion state. Registered rods excluded. Block side effects suppressed.
  /vw testundo restores latest session snapshot only if changed blocks still
  match; this is not persistent undo or production construction. Use test
  worlds and backups. No actual world mutation performed in development.
- Core and planning tests passed; native dialog and new menu payload codec
  round-trip passed. Compiled against 26.2, packaged
  build/libs/village-works-0.2.2-phase2.jar. UI and actual test-build/undo
  still require in-game verification.

### Phase 2 corridor and grading refinement — 0.2.3
- User confirmed instant testbuild works. Feedback: width changes should
  shift around nearby trees without resurveying; extensive should not have an
  artificial grading depth limit; longitudinal bumps, dips and low canopies
  should be addressed with cut/fill before declaring obstruction.
- ConstructionPlanner now searches a layered local corridor, considering
  full-width slices and connected lanes at each surveyed station, sideways
  offsets up to two cells, and candidate grades (local terrain, median profile,
  original survey and extensive endpoint interpolation). Fixed endpoints and
  all registered waypoint stations retained. Cost prioritizes avoiding
  obstructions, then minimizes earthwork, side/heading changes and vertical
  steps. Direct clear flat-profile fast path; cached bounded terrain sampling.
- Moderate keeps one-block cut/fill allowance; Extensive removes fixed depth
  cap (world bounds and total 250k task budget still apply). Final clearance
  two blocks; no excavation below protected trunk/structure supports; leaves
  above final clearance remain untouched. Genuine water/structure obstacles
  and insufficient corridor space still produce incomplete estimate and
  resurvey/waypoint guidance. This is a local optimizer, not a global route
  search or bridge/tunnel generator.
- Existing route remains the survey record; style/grade change or Refresh
  regenerates construction snapshot without fee. Persisted footprint and
  tasks retain v2 format; task-count reader increased for deep cuts/fills.
- Tests pass: wider road avoids side tree, anchors maintained, deterministic
  result, smooth fill/cut under canopy, grade beyond 3 blocks, trunks/water
  remain protected; core and dialog/menu codec checks also pass. Compiled
  and packaged 0.2.3; in-game confirmation still pending.

### Phase 2 final width-aware survey — 0.2.4
- User accepted 0.2.3 and requested selecting survey width so wider roads can
  find a different alignment when the local corridor cannot fit them.
- Villager interaction now flows road -> style/width -> confirmation, with
  current style highlighted and current grading shown. Existing survey payment
  rules remain. Choosing a style does not mutate the project until a buildable
  route is found and the survey commissioned.
- SurveyRoutePlanner preflights exact seeded footprint of ordinary route; if
  not buildable, directional A* expands with width-aware cross-section, turning
  and connector checks using the selected grading. Strict maximum-width
  search first, then penalized clearance fallback for variable widths/local
  adjustments. Full construction plan must be buildable before any fee or
  configuration change. Registered waypoints remain anchors, physically
  walkable centerline remains required. Bounded loaded-terrain search, not
  guaranteed exhaustive; no bridge/tunnel generation.
- Regression: narrow path through bottleneck vs wider road detour, deterministic
  result, anchored ends, impossible width rejected. Core, planning and
  dialog/road-menu codec checks passed. Compiled and packaged 0.2.4; awaiting
  final in-game acceptance. Phase 2 scope complete for acceptance; outstanding
  Phase 1/4 debt (chunk tickets, employment/AI, crash-safe payments) unchanged.

### Phase 2 survey pricing refinement — 0.2.5
- User revised pricing: each newly commissioned survey/resurvey costs 3 emeralds
  (survival); local style/grade adjustment and estimate refresh remain free.
  No charge when no buildable route is found; Creative exempt as before.
- Free retry credit only for interrupted survey with unchanged waypoints and
  style/grade, cleared on successful completion or edits. Fee quote uses
  selected width, not just existing style. RoadStore v3 interprets the saved
  flag as retry credit; v1/v2 legacy completed projects no longer have lifetime
  free surveys, and active interrupted legacy surveys retain a retry.
- Core, planning and codec tests passed; packaged 0.2.5. This replaces earlier
  historical free-resurvey decisions. In-game acceptance pending.

### Reverted 0.2.6 terrain blending
- User determined the apparent embankment was pre-existing terrain, with holes
  beside the road. Reverted the shoulder-based grading experiment and restored
  0.2.5 planner/transition penalties. Leave surrounding holes for optional
  manual player landscaping. Use the existing 0.2.5 Phase 2 JAR.

### Phase 2 acceptance
- User accepted restored 0.2.5 after in-game testing and requested commit/push.
- Phase 2 complete; next milestone Phase 3 employment and camps.

### Phase 3 checkpoint — 0.3.0 employment and camps preview
- Preserve accepted 0.2.5 planning/terrain behavior. Phase 3 extends the existing
  survey flow rather than replacing the route or grading algorithm.
- Generic worker role, worker/camp records, employment registry and versioned
  atomic employment snapshot separate from roads. Persistent ownership, worker
  UUID, original villager XP, camp/tent slot, queued assignments, death flag,
  optional location and automatic relocation preference. Custom roadworker
  profession and original villager/zombie-villager outfit overlays; both sides
  now require the mod. First commission establishes employment; direct hire for
  an already surveyed buildable road also supported. Shared camp recruitment
  configurable (default 5), survey charge remains separate, Creative exempt.
- Camp layout uses vanilla A-frame wool/fence tents with one bed per worker,
  shared campfire, separate supply/recovery chests and management rod. Search
  flat, clear loaded ground 6–24 blocks around first waypoint; pending camp
  when no safe site exists. Manual placement/relocation via new upright rod
  with confirmation. Maximum eight tent slots in preview. Road columns
  protected from camp placement; adjacent chests rejected to prevent merges.
- Dedicated camp and worker management dialogs, labels, camp registry command,
  assignment and unassignment, supply counts, relocation preference, dismissal
  confirmation. Relocation validates destination and copies both inventories;
  dismantling removes only matching recorded equipment, retains manually
  placed rods, and returns supplies on final dismissal. Loaded living workers
  attempt idle navigation and claim their own bed; death persists in registry.
- Remaining after first preview: actual in-game testing of custom profession,
  camp block entities, bed behavior, relocation/dismissal/restart and multiplayer
  ownership. No runtime acceptance yet. Automatic relocation execution,
  day/night work AI, controlled chunk tickets, shovel animation, construction
  and labor/material consumption remain Phase 4; multiworker execution Phase 5.
  World/inventory/entity/registry crash-atomic consistency is still outstanding.
- Build/test instructions in README. Do not commit/push until user accepts
  Phase 3; keep testing iterations incremental.

### Phase 3 refinement — 0.3.1
- User requested the campfire replace the lightning rod as the camp management
  point; road markers remain lightning rods. Camp labels and relocation now
  use campfires. Automatically generated legacy rods are removed on load
  when the camp is intact, without moving equipment or inventories. Old
  manually placed rods are left alone.
- Added persistent per-worker tent offsets/elevation/orientation (employment
  format v2 reads v1 legacy slots). The terrain search prefers nearby tents
  facing the campfire, then searches all four rotations and offsets in a
  bounded 4–10 block ring (up to 3 blocks of elevation difference). Requires
  solid ground, clear tent and entrance columns, no overlap with camp
  equipment or other tent footprints and no reserved road columns.
  Existing tents are not moved when recruiting. Relocation finds fresh
  positions for all assigned tents before transferring chests.
- Bed facing and home coordinates, fence orientation, and dismantling use
  the recorded tent placement. Eight-worker limit unchanged. No grading
  or destruction of terrain for camps. In-game layout acceptance pending.

### Phase 3 refinement — 0.3.2
- User accepted 0.3.1 test checklist. Requested focused chest labels,
  physical worker-driven camp setup/relocation and no arbitrary 64-block survey
  proximity requirement.
- Packet-only Supply chest / Recovered materials chest labels appear for the
  chest looked at within 8 blocks; campfire and road names unchanged.
- New hire walks to campsite before placing their tent/equipment. Whole camp
  relocation waits for living workers to gather at old campfire, clears home
  memories, packs recorded tents and shared inventory, walks to new campfire,
  validates placement and rebuilds. No villager teleport. Worker menu adds
  Transfer to another camp, preserving job assignments; if source remains
  occupied only that worker's tent moves. Last worker transfers shared cargo,
  with destination chest capacity checked before packing and on arrival.
- Saved employment format v3 reads v1/v2, adds persistent CampJourney order,
  per-worker last known travel location, and registry-aware NBT cargo snapshot.
  Journals movement approximately every 10 seconds, packed inventory separately
  from chest world blocks; normal restart resumes. Crash-atomic world/registry
  writes remain a known limitation. Destination obstruction or capacity
  shortfall pauses rather than overwrites or discards items; all-dead transit
  recovery remains open.
- Removed 64-block first-marker restriction. Worker navigation uses bounded
  distance legs with short-lived custom travel tickets (80 tick expiry,
  radius 2, max 16 centers per update); no whole-route force loading. On
  remote hire for a previously surveyed road, defer campsite selection or
  tent placement until arrival. Initial surveys still require loaded markers
  and traversable loaded route for preflight; no arbitrary worker-to-road
  distance limit. Actual construction scheduling/chunk tickets remain Phase 4.
- In-game test cases: focus each chest; hire at distance; watch pack/walk/
  deploy for whole camp; move one worker out of two to another camp;
  restart mid-transit and compare inventories; test obstructed destination
  and full destination chest; survey from >64 blocks away on loaded terrain.
  Do not commit/push until latest changes accepted.

### Phase 3 refinement — 0.3.3
- User observed that commissioning a new road survey with an already employed
  worker retained the old camp (job assignment and campsite were separate).
  Explicit confirmation now offers Survey from current camp / Relocate &
  survey for a different road. Relocation preflights a new campsite near its
  first waypoint, excluding planned road footprint, or joins the target
  road's existing intact camp. No extra relocation fee. Existing road survey
  preflight loaded-terrain restriction still applies.
- New destination camp is created in the registry with no placed site until
  arrival. Existing persistent CampJourney transfers just the selected
  worker; shared old equipment/inventory moves only when last worker leaves.
  New destination constructs its own shared depot even for partial transfer,
  with empty supply chests; if moving last worker it receives carried cargo.
  Survey job waits on travelling(worker) before beginning its route. A
  normal restart retains journey, but survey itself uses existing interrupted
  survey recovery/free retry behavior. Save format remains v3.
- User also reported villagers stuck trying to cross water. Ordinary vanilla
  dry paths are preferred; bounded water-surface search uses loaded terrain,
  avoids lava/collisions/steep banks, and prefers dry cells. Physical velocity
  steering at each tick advances through water and climbs accessible banks;
  never teleports or constructs bridges. Long trips still use temporary travel
  tickets and bounded legs. Regression checks cover water crossing, steep
  bank exclusion, and dry-route fallback. Actual swimming and shore exit
  require in-game tuning/verification.
- Test with two workers at same camp: choose relocate & survey on a distant
  road, ensure exactly one tent leaves and new camp setup precedes survey.
  Also test retaining camp, existing target camp, last-worker cargo, swimming
  across a channel with walkable bank. Do not commit/push until acceptance.

### Phase 3 refinement — 0.3.4
- User observed 0.3.3 worker visually walking on water and requested placing,
  rowing and recovering a boat instead. Reuse the bounded water-surface
  route for travel, but replace the open-water velocity steering of the
  villager with a real vanilla oak boat and villager passenger. Launch only
  in loaded water with hull clearance close to the worker; drive the boat
  with normal physics and visible paddles; keep the same boat across
  successive bounded travel legs and dismount/recover near a usable bank.
  Land navigation remains preferred. Only the immediate shore exit may use
  short foot movement/jump assistance. No teleportation or bridge generation.
- Tag the boat with its worker UUID, prevent normal player use and survival
  destruction/duplicate loot, clean up only tagged abandoned boats after a
  grace period and recover on dismissal/death. Vanilla vehicle/passenger
  persistence handles ordinary restart; resume travel from existing boat.
  Survey/camp arrival now requires worker off boat and out of water.
- Added water-route landing regression checks (accessible bank vs blocked
  landing). In-game hull clearance, rowing visuals, dismount and restart
  behavior still require validation. Tight channels may be impassable.
  Test with an open channel and walkable banks, camp moves and survey travel;
  verify no leftover boat or repeated boat spawn. Save format unchanged.

### Phase 3 acceptance
- User accepted 0.3.4 after testing and agreed to move on. Phase 3 is complete
  for the planned gameplay scope: permanent employment, shared camps,
  recruitment/dismissal, assignments, relocation and worker transfers,
  labels, long-distance travel and boat crossings.
- All five automated test suites passed. Carry forward documented limitations:
  crash-atomic world/inventory/registry transactions, all-dead transit recovery,
  difficult navigation/blocked destinations, and multiplayer/load testing.
- Next milestone Phase 4: physical construction, labor and supply consumption,
  material recovery, work sections and schedules, progress/pause/resume,
  automatic camp relocation and bounded construction chunk tickets.
- Phase 3 changes remain uncommitted pending the user's commit/push instruction.

### Phase 4 first playable construction preview — 0.4.0
- Phase 3 published baseline commit c0b6956; confirmed clean tracking origin
  before Phase 4. Preserve accepted survey planning and employment/boat travel.
- Paid construction now commissioned from road/estimate UI: choose owner
  worker with same-dimension campsite and available assignment, quote existing
  configurable labor, confirm, debit emeralds once (Creative labor exempt).
  Materials are real in both game modes. One builder per road and one active
  job per worker; survey/transfer/dismissal conflicts prevented by busy guard.
- RoadStore format v4 reads v1–v3; frozen full construction plan plus worker ID,
  paid labor, per-column completed task prefix, carried supply and recovery
  counts, depot flag, relocation section, note and lifecycle state persisted.
  Pure WorkSections partitions full footprint by nearest centerline point
  (16-point sections) and preserves task dependencies. Independent tasks in
  the current section may proceed without materials, but no later section is
  started prematurely. Work performed only within 3.5 blocks of worker,
  one planned operation per second, visible loaned shovel/pickaxe and swing.
- Worker goes to actual camp depot to unload/withdraw bounded plain vanilla
  item stacks; prioritizes recovered inventory and reuses carried recovery.
  Server validates expected block ID, block entity/marker protection, headroom,
  support and living-entity occupancy before mutation. Uses actual vanilla
  block drops with matching loaned tool; conversion does not yield drops.
  No unplanned block edits. If task already produces its recorded result
  (e.g. player manually placed it), advance without consuming/duplicating items.
  Changed/protected block or broken depot blocks job; explicit retry.
- UI shows operation/section progress, status, labor, carried cargo and
  remaining gross materials. Camp counts include both chests and carried
  cargo for active job. Green progress preview for finished cells. Pause,
  resume/retry, replace unavailable worker (paid labor retained), cancel
  with returned cargo and preserved completed blocks; no labor refund.
- Daytime work window (default 0–12000), return to bed/sleep at night, stop
  on danger, resume when appropriate. Expiring bounded travel tickets hold
  active worker, camp and immediate work position. Configurable carry limit,
  relocation threshold, clock window, ticket center budget. At section
  boundary, automatic relocation if camp >128 blocks from next section and
  preference enabled, no other camp worker busy; search safe 16–32 block
  site and reuse existing group travel/packing procedure. Notify and retain
  old camp if unavailable. Finish returns cargo to camp before COMPLETED.
- Java 25 direct compile and all six standalone checks passed (core, planning,
  employment, water travel, construction execution, dialog/codec). Added
  ConstructionTest covers section widths, independent tasks, material
  debits, persistence/restart state, pause/retry, replacement and cancellation.
  Jar build/libs/village-works-0.4.0-phase4-preview.jar.
- In-game acceptance checklist in README. Physical block/chest actions,
  schedules, long-distance relocation, navigation and multiplayer/load must
  be verified in a disposable world; no claim of Phase 4 completion yet.
  Existing cross-save crash-atomicity debt remains (synchronous task and
  depot save failures restore prior data where practical), custom item
  component drops are unsupported and pause instead of discarding them,
  all-dead transit recovery outstanding. Paused-job replanning/upgrades,
  multiworker execution, bridges, tunnels, lighting deferred; never silently
  replan a paid partially-built road. No commit/push pending user testing.

### Phase 4 refinement — 0.4.1
- User reported 0.4.0 worked well but chest hover labels sometimes lag,
  builders stopped at the first material-starved section (coarse dirt only
  test), and a relocating survey worker's boat got stuck at a diagonal
  shoreline corner.
- Split focused chest labels into an independent every-server-tick check
  using one exact block raycast per player and packet updates only when focus
  changes; persistent camp/road names retain once-per-second scanning.
- User supersedes strict first-unfinished-section scheduling: first actionable
  section across the entire plan, with per-column task dependency prefixes
  preserved. Depot gathers across remaining sections, retaining usable
  carried stock; when all executable operations are exhausted, check both
  chests before waiting. Refill enables earlier skipped operations. Section
  checkpoints still govern automatic relocation; this can mean revisiting
  earlier sections after supplies arrive. Regression covers only coarse
  dirt supplied for later sections while earlier ones require dirt.
- Boat routing samples hull-width clearance at waterline, follows closer
  cardinal waypoints, slides along an unobstructed axis, can dock at suitable
  adjacent diagonal bank with open corner, and detects no progress for 30
  ticks, temporarily avoiding the stuck target and replanning. Boats never
  teleport; no guarantee for physically impassable/narrow channels.
  Tests cover detour around blocked final water cell and open/sealed corners.
- Save format unchanged. Await in-game confirmation of these changes.

### Phase 4 acceptance
- User requested committing Phase 4 at version 0.4.1 and splitting Phase 5
  into smaller milestones. Phase 4 is accepted for progression; all six
  automated suites passed. User reported 0.4.0 worked well; the three
  0.4.1 refinements have automated coverage, but a separate in-game
  confirmation of those fixes was not explicitly reported.
- Known limitations remain tracked: crash consistency, all-dead transit
  recovery, difficult navigation, and multiplayer/load validation.
- Commit Phase 4 locally; user handles push (no automatic push).

## Phase 5 — incremental advanced infrastructure roadmap

Each subphase gets its own implementation checkpoint, test JAR, automated
regressions and in-game acceptance before the next begins. Preserve existing
roads and saves; new construction types require explicit player consent,
validated plans, accurate material/labor quotes and physical worker execution.
Version numbers below identify milestone families, not fixed patch releases.

| Subphase | Scope | Acceptance focus |
|---|---|---|
| 5A (0.5.1) | Multiple builders on one road | Exclusive section/cell claims, individual cargo and progress, shared camp inventories, no duplicate labor or block edits; wait/skip missing materials, pause, restart, replacement, return cargo. |
| 5B (0.5.2) | Roadside lighting | Configurable default-on birch fence/torch placement, approximately 16-block alternating spacing, avoid obstructions/markers/intersections; preview, cost and real material consumption. |
| 5C (0.5.3) | Slab transitions and retaining walls | Terrain-aware half-step slab transitions instead of stair blocks, optional walls on steep cuts/fills; walkable grades, supported blocks, protected terrain, preview and correct block states. |
| 5D (0.5.4) | Selective tree clearing and replanting | Favor short detours and natural grades, preview trees proposed for removal, and replant approved trees outside the road footprint. |
| 5E (0.5.5) | Custom material palettes | Player-selectable permitted road and edge materials with predictable weighted mixes; validation, estimate and preview, existing style defaults unchanged. |
| 5F (0.5.6) | Road maintenance, repair and upgrades | Keep durable completed footprint; detect damage, commission targeted repairs or full/segment upgrades, preserve intact blocks and prior progress; no silent replan of paid work. |
| 5G (0.5.7) | Extensions and intersections | Extend completed roads from waypoints; blend crossings and shared surfaces safely without overwriting another owner's work; incremental cost and construction. |
| 5H (0.5.8) | Bridges | Explicit surveyed water crossings with suitable supports, decking, approach clearance and materials; preserve water and navigation where possible, safely execute from reachable work positions. |
| 5I (0.5.9) | Tunnels | Explicit surveyed underground routes, clearance/profile, excavation/support, entry/exit and protection checks; bounded execution and recovery of excavated materials. |

Implementation order starts with 5A because the single-worker construction
foundation is already tested and shared-camp inventory/claim correctness
is foundational for larger projects. Lighting precedes geometry additions;
palettes and maintenance follow, then network extensions and major
structures. Bridges and tunnels are intentionally separate milestones
because each requires distinct planning, preview and physical task execution.
Revisit unresolved navigation and recovery issues when relevant to a
subphase; do not silently expand its scope to Phase 6 professions.

### Phase 5A first playable multiworker preview — 0.5.1
- Start from accepted 0.4.1 commit e2289ab. Add one paid road construction
  record with up to eight crew members, shared per-column task prefixes
  and independent member supply/recovery cargo, depot state, work section,
  note and exclusive column claim. RoadStore v5 reads v1–v4, migrates
  v4 single-worker jobs including fee/progress/cargo; employment stays v3.
- WorkSections scheduler retains a ready claim, favors unoccupied 16-point
  sections, then selects disjoint columns in occupied sections so short
  roads can use multiple workers. Each claim checked before block mutation;
  same server thread processes members sequentially, one operation per
  worker per second. No shared cargo borrowing or duplicated task debits.
  Release claims when completed, unavailable, resting, returning to depot
  or changing work. Preserve phase 4 all-possible-work policy.
- Crew UI: commission with first worker (pay labor once); Add worker to
  paid road, select individual member for cargo/claim/status and replace
  or remove. No extra labor fee for an existing worker; recruitment still
  separate. Rebalance stock at depot when adding workers; each member
  targets a fair share of remaining materials and actual chest withdrawals
  are serialized. Death/missing member releases claim; saved cargo handed
  off to surviving worker, no lost or duplicated cargo under normal runtime.
  Healthy replacement needs pause/blocked; existing unavailable member
  replaceable while survivors work. Remove gives carried cargo to remaining
  crew; last member must be replaced or job canceled. Pause/resume/cancel
  applies to whole road, one active road/survey per worker; resume validates
  conflicts. Completion only after all operations and all cargo returned.
- Shared camp auto relocation conservatively requires other viable crew
  at same camp to have distant claims, with unrelated busy workers veto;
  otherwise retain camp. Per-worker travel ticket limits, work schedule
  and individual camp beds persist; multiple same-dimension camps supported.
- New CrewConstructionTest checks distinct claims, short-road fallback,
  independent cargo, simulated two-worker exactly-once completion, saved
  claims/fee/cargo, replacement/removal, and actual v4 fixture migration.
  Existing six suites retained. In-game acceptance checklist in README.
  Remaining: actual simultaneous worker/chest/boat navigation and
  multiplayer load validation; cross-save crash atomicity debt unchanged.
  Do not commit/push until user accepts 5A; 5B lighting next.

### Phase 5A acceptance
- User confirmed 0.5.1 works in-game. Accepted the multiworker milestone;
  all seven automated suites passed. Remaining hard-crash consistency,
  unusual navigation and multiplayer/load validation stay tracked.
- Commit locally at 0.5.1; user retains control of push.
- Next: 5B roadside lighting (new optional build tasks, alternating birch
  fence/torch posts, preview and material consumption).

### Phase 5B first playable roadside lighting preview — 0.5.2
- Baseline 5A e027a23 accepted and pushed by user. New roads default to
  lighting enabled; per-road toggle in planning Design / vanilla dialog,
  persisted RoadStore v6 (reads v1–v5; legacy plans migrate lights off;
  preserve paid plan/progress/crew cargo; employment remains v3). Toggling
  on editable roads refreshes estimate without another survey fee; no
  changes to paid or completed roads. Retrofits deferred to maintenance.
- Pure LightingPlanner appends distinct roadside-light cells outside the
  existing footprint; 8-block first station then every ~16 horizontal
  blocks, alternating sides. On a short road >=4 blocks, try one midpoint
  station. Search nearby safe edge ground with support, two clear/clearable
  blocks and compatible height; avoid own markers, other registered
  roads/markers, camp footprints and pending camp destinations, adjacent
  protected objects, clustered lights and unloaded or fluid terrain.
  Skip unsafe stations without marking road blocked; no lamp-specific
  grading or path reroute. Existing road geometry remains unchanged.
- Each fixture is a birch fence then standing torch, explicit task kinds
  LIGHT_POST (2 labor units) and LIGHT_TORCH (1) with actual supplied item
  consumption; optional clear vegetation task. Same multiworker exclusive
  column claim maintains task order; missing torch materials don't stop
  unrelated road tasks. Validate support, expected block IDs, obstruction,
  protected columns and other road/camp reservations during execution.
  Normal updates for actual lighting; torches require placed fence support.
  Changed planned site blocks job safely until fixed/retried.
- Planning payload and screen show on/off toggle, estimates for planned
  and skipped stations, actual costs/required items; gold elevated
  preview particles, green completed fixture. Creative testbuild uses
  same lighting plan preflight and records actual resulting block states
  for undo. Existing per-kind labor config works for new tasks.
- LightingTest covers alternating 4 posts on 64-block flat road, spacing,
  untouched footprint, material/labor totals, reserved/blocked/fluid
  skip, vegetation clearing, toggle/paid locking, v6 persistence.
  Existing v4 migration test verifies lights off; planning network codec
  roundtrip includes toggle. All eight automated suite checks passed.
  First 5B preview build, actual torch lighting, physical execution,
  unanticipated placement interactions and multiplayer remain in-game
  acceptance items. No commit/push until acceptance; next 5C stairs/walls.

### Phase 5B acceptance
- User accepted version 0.5.2 after testing. All eight automated checks
  passed. Keep existing broader multiplayer/load and crash-consistency
  limitations tracked. Commit locally; user retains control of push.
- Next: 5C terrain-aware stairs and retaining walls.

### Phase 5C design refinement — prefer slabs over stairs
- User prefers slab transitions over stair blocks for paths, especially jungle
  slabs and mud brick slabs. Replace the proposed automatic stairs with
  supported bottom-slab half-steps at suitable one-block road elevation
  transitions, preserving the graded road surface below and clear headroom.
  Use vanilla jungle slabs and mud brick slabs; Minecraft 26.2 has no
  vanilla packed mud slab. Proposed style defaults: jungle for footpaths
  and country trails, mud brick for country/town roads. Keep slab transitions
  optional; retaining walls remain a separate default-off option.
- No surrounding terrain landscaping; skip unsafe or incompatible slab
  sites rather than force placement. Include all new blocks in plan preview,
  materials, labor, worker execution and persistent plan. General custom
  palettes are scheduled for Phase 5E. Implementation pending user go-ahead.

### Phase 5C first playable slab and retaining wall preview — 0.5.3
- User approved implementation of slab transitions (not stairs) and optional
  retaining walls. New roads default slabs on, walls off; v7 roads reads
  v1–v6, migrates both features off to preserve legacy plans; employment
  v3 unchanged. Features tab in planning, toggle without survey fee, paid
  plans locked. Style defaults jungle slabs for footpath/country trail,
  mud brick slabs for country/town road; no vanilla packed mud slab.
- GradeFeatures augments existing base plan before lighting. Slab task
  appended to the lower road cell after paving, on suitable one-block rise
  or drop with longitudinal level approach. Correct dry bottom slab,
  preserve original surface, three-block clearance prior to slab, avoid
  marker/other road/camp columns. Skip continuous steep stair-step slopes
  where half-block placement would worsen access; no regrading here.
- Optional stone-brick retaining faces only on actual graded 2–4 block
  differences: exposed natural face beside a cut is replaced with full
  stone bricks; exposed foundation fill below the road surface uses stone
  bricks instead of dirt. Never replace final surface or hidden fill;
  unsupported/protected/unloaded/reserved or very large drop sites skipped.
  No additional terrain grading outside road footprint; intentional
  opt-in veneer is the only adjacent soil replacement.
- SLAB, RETAIN_CUT, RETAIN_FILL task kinds (4 units each) use real materials,
  worker claim/column dependencies and existing recovery rules. Runtime
  checks road surface support, exact slab type, headroom, wall foundation,
  protected objects and other road/camp overlap; changed sites stop safely.
  Estimate lists quantities, turquoise slab and purple wall preview;
  existing light features avoid wall cells. Creative testbuild recomputes
  same feature plan and supports undo.
- GradeFeaturesTest checks ascent/descent across lanes, style material,
  continuous slope skip, third-block clearance, reservations, cut veneer,
  fill support, existing terrain/no-cut skip, toggles, paid lock and v7
  persistence. Existing suites retained incl planning payload codec and
  v4 migration. First test build awaiting actual gameplay verification;
  the 0.5.3.1 follow-up supersedes this preview.

### Phase 5C follow-up — 0.5.3.1
- Survey setup shows width, grading, fee and camp choice. Preflight uses both
  selected settings. A route failure reopens setup without charging or changing
  the road. Free interrupted-survey retries require the same width and grading.
- Active surveying temporarily owns the villager's schedule and navigation.
  Vanilla core danger behaviors remain active. Release returns control to the
  regular schedule. Road details now show the next action for planning,
  surveying and construction review.
- Road grade scoring favors following natural terraces and weighs excavation
  above fill. Isolated dip and bump smoothing and required clearance cuts
  remain available. Existing editable estimates can be refreshed.
- Optional retaining faces can cover an existing exposed natural foundation
  below the road cap at a supported 2–4 block drop. Work stays within the
  existing face and preserves surrounding depressions.
- In-game follow-up: retry a route with higher grading, survey through bedtime,
  and compare the three photographed terrain sections with a refreshed plan.

5C accepted for commit. Low canopy can still cause the planner to cut a
short trench for clearance. Phase 5D covers this case.

### Phase 5D — selective tree clearing and replanting

- Favor a short detour around trees and follow the natural grade where the
  road fits under the canopy. Compare longer detours and canopy-driven
  trenches against selectively clearing a tree.
- Show trees proposed for removal in the construction preview and require
  approval before the crew starts clearing. Skip trees whose logs cannot be
  safely distinguished from player-built structures.
- When a worker removes a tree, plant a matching sapling at a suitable spot
  outside the full road footprint. Account for lights, walls, camps, markers,
  and the growing tree's clearance. Flag sites with no suitable planting spot
  in the plan.
- Test a short detour, a tree that would otherwise force a trench, and a
  protected structure touching a canopy. Custom palettes follow in Phase 5E.

#### 5D routing preview — 0.5.4-preview.1

- Penalize ground cuts that only lower the road beneath low leaves. If the
  ordinary survey would still create one, compare full-width routes before
  choosing. A short detour can beat a trench. Keep low-canopy cuts available
  when the route has no worthwhile alternative.
- Regression covers a clear centerline with a wider footprint that clips
  canopy, forcing a choice between a trench and a short bend.
- Test by resurveying the affected road and previewing the full footprint
  at its original width and grading. Refreshing an estimate can refine the
  existing corridor, while resurveying can choose a new corridor.
- Selective removal, approval and replanting are still pending.

#### 5D combined preview — 0.5.4-preview.2

- Construction planning proposes clearing a supported tree only when the
  selected corridor would otherwise remain blocked or use a canopy trench,
  and only when a suitable matching sapling site exists. Toggle proposals
  under Features. Preview and confirmation show the tree work before any
  blocks change. A survey can accept a tree-blocked full-width footprint
  when the centerline remains walkable and the proposed work resolves it.
- Plan supports simple single-column oak, birch, spruce and cherry trees.
  Require upright matching logs and a nonpersistent crown, avoid adjacent
  build materials, trim only the obstructing natural leaves assigned to the
  trunk, and reserve clearance around the sapling site. Ambiguous trees are
  left in place.
- Workers clear the tree operations before paving and plant using matching
  saplings delivered through normal camp supplies. Creative test build
  validates and includes the same tree operations in its undo snapshot.
  Road data v8 stores the proposal toggle and reads earlier versions.

### Phase 5E — custom road material palettes (0.5.5)

- Edit surface and edge weights separately in the Design menu. An empty
  mix uses the style's built-in distribution for that part of the road.
- Server validates a fixed allowlist of eight paving materials and weights
  from 0 to 100. Mixes use each coordinate's seeded hash and relative
  weights. Estimates count exact planned blocks; percentages describe the
  mix and can vary on short roads.
- Survey preflight, tree-aware replanning, previews, Creative test builds,
  and physical jobs use the selected materials. Palette edits keep the
  surveyed route and refresh the estimate. Paid plans lock their tasks.
- Road data v9 persists both mixes. Earlier saves use existing style
  defaults. Regression covers default output, deterministic mixes, edge
  placement, materials, persistence, validation and paid plan locking.

### Phase 5F — maintenance and resurfacing (0.5.6)

- Completed roads retain a durable construction footprint. Scan loaded
  blocks for damage and quote work for the whole road or a section.
  Repairs restore recorded paving and fixed features. Resurfacing applies
  one permitted paving material within the selected area.
- Reuse construction commissioning, camp supplies, preview, crew claims
  and task persistence. Skip conflicts and preserve intact blocks.
  Paid progress is fixed across save/reload. Record executed resurfacing
  in the durable footprint even when the remainder is cancelled.
- Road data v10 stores the baseline alongside an active maintenance plan.
  Regression covers damage, conflicts, fixtures, section selection,
  staged discard, reload, and partial resurfacing cancellation.

### Phase 5G — extensions and intersections (0.5.7)

- Completed waypoint rods can anchor linked extension projects. Each
  extension copies the design defaults, keeps its first waypoint linked
  and has its own survey and construction quote.
- Surveys reserve other road footprints and use intact completed paving as
  a level, task-free crossing surface. Marker and fixture columns stay
  reserved. Crossing cells retain original ownership and are checked again
  before construction payment.
- Road data v11 stores parent links and shared cells. Regression covers
  crossing an existing custom material, refusing damaged or active roads,
  shared ownership when another road crosses, and linked project reload.

#### Phase 5G follow-up — reuse completed roads (0.5.7.1)

- Compare the direct survey with a candidate that favors existing paving.
  Rank buildable plans by walk length, new paving and canopy cuts so a
  modest detour can reduce construction. Routes can join and leave a
  completed road between waypoints.
- Use the existing width while following shared paving. New approaches
  still use the chosen road width. Shared cells retain their original
  grade and carry no build tasks. Resurvey to update a saved centerline.
