# Village Works

A Fabric mod for Minecraft 26.2 that commissions villagers for public works.
See [implementation plan](IMPLEMENTATION_PLAN.md) for long-term design and progress.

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
