# Village Works

A Fabric mod for Minecraft 26.2 that commissions villagers for public works.
See [implementation plan](IMPLEMENTATION_PLAN.md) for long-term design and progress.

## Phase 1 — surveying test build (0.1.3)

Minecraft 26.2, Java 25, Fabric Loader 0.19.3+, Fabric API 0.158.0+26.2.
Replace the previous Village Works jar with `build/libs/village-works-0.1.3-phase1.jar`.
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
   unemployed, non-nitwit villager with an empty hand and confirm the survey.
   Creative intentionally skips name-tag and emerald consumption.
4. Wait until the villager checks the route and the completion message appears.
   Right-click a registered marker or click **View road** in the completion message.
5. Select **Show preview**. The proposed route should use diagonal steps,
   avoid obstacles and prefer gentle grades; green particles mark the centerline.
   Red particles indicate a changed or obstructed surveyed cell.
6. Register a third rod and select **Insert marker** with position 2.
   Verify the preview is invalidated and the next survey is free.
7. Check the floating "Road name - number" labels above rods. Open a rod and
   verify the clicked waypoint is highlighted. Choose **Reorder waypoints**,
   drag rows, and save; numbers should update and the survey become invalid.
   Cancel should leave the order untouched. Remove a waypoint and resurvey.
8. Restart the world and open a registered marker; the project, markers, paid flag,
   and route should persist. Existing 0.1.0 routes keep their old geometry until
   resurveyed (free). To check a first-time payment, create a new project.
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
