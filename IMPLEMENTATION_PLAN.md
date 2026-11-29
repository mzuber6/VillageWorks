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
