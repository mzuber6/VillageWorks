# Village Works — living implementation plan

The original discussion is preserved locally in `docs/ChatLog.txt` (not tracked in Git). This plan is the repository-facing record of all design decisions.
Later decisions supersede earlier proposals. Target: Fabric Minecraft 26.2, Java 25,
loader 0.19.3, Subair multiplayer server. Standalone mod; no edits to existing mods.

## Product requirements
- Survival public works, beginning with roads, extensible to additional occupations.
- Name-tag right-click lightning rods to register ordered markers; name irrelevant,
  consume tag on registration only. Subsequent interactions open management UI.
  Create/select named projects, insert/reorder/remove waypoints, preserve ownership.
- No route preview until paid initial survey (3 emeralds per project, >=2 markers).
  Worker physically surveys; free resurvey after edits, faster than initial survey.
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
   paid survey/free resurvey, terrain-aware route, preview.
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
