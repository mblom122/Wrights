# Wrights on a dedicated server

## Installation and upgrades

1. Use the Java, NeoForge and Curios that belong to your Minecraft version. Curios is needed on the server and each client. Each Minecraft version has its own Wrights JAR.

   | | Minecraft 1.21.1 | Minecraft 26.1.2 |
   | --- | --- | --- |
   | Java | 21 | 25 |
   | NeoForge | 21.1 or newer for 1.21.1, tested with 21.1.265 | 26.1.2.71 or newer, tested with 26.1.2.130 |
   | Curios API | 9.2 or newer, tested with 9.5.1 | 15.0 or newer, tested with 15.0.1 |
   | Wrights file | `wrights-mc1.21.1-<version>.jar`, or `wrights-<version>.jar` up to 1.0.0 | `wrights-mc26.1.2-<version>.jar` |

2. To take a world from 1.21.1 to 26.1.2, see [Moving a world to a newer Minecraft](#moving-a-world-to-a-newer-minecraft) first.
3. Stop the server cleanly. Back up the world, config, server mod set and any Global library. Keep a matching client profile for rollback.
4. Put **one** Wrights JAR in each `mods` directory. Use the same file on the server and all clients. Compare SHA-256 hashes if two development builds share a version number. Move older Wrights versions outside `mods` first.
5. Start with a staging copy. Check the server log for missing dependencies, duplicate mods and data loading errors before inviting players. Run the checks below, save, stop and restart before upgrading the live world.

The `serverBundle` Gradle task produces a ZIP containing the Wrights JAR for Minecraft 1.21.1 and this guide. It does not include Minecraft, NeoForge, Curios, third-party integrations or a world. Copy the JAR out of the archive. The repository's `modpack/mods` is a development folder and can contain multiple versions.

JEI is a client integration. Jade, Applied Energistics 2, Refined Storage, Mekanism, Framed Blocks, Create and Copycats+ are optional. Use matching versions and their required dependencies on the appropriate sides. The AE2 19.2.18 test setup includes GuideME 21.1.22. The storage test also includes Refined Storage 2.0.9. Create, Copycats+ and Mekanism are supported on Minecraft 1.21.1 only. Test the exact pack you intend to deploy.

## Server settings

On the first start, NeoForge loads `config/wrights-server.toml` from the server instance. If `<world>/serverconfig/wrights-server.toml` exists, it takes precedence for that world. Edit the active file with the server stopped. To give a world its own settings, copy the generated file into its `serverconfig` folder and edit that copy. Back up both locations.

The numbers below are starting points for a staging trial. Measure tick times, memory and save duration with several active players before raising them.

| Key | Default | Suggested first trial |
| --- | ---: | ---: |
| `maxWorkingJobs` per player | 16 | 2 |
| `maxJobs` including queued work per player | 200 | 50 |
| `maxWrightsPerJob` | 10 | 4 |
| `maxJobHistory` per player | 32 | 12 |
| `blocksPerTick` per wright | 16 | 4 |
| `copyPositionsPerTick` per copy | 1024 | 256 |
| `wakePorts` | true | true |
| `wakePortsPlayer` chunks at once per player | 2 | 1 |
| `wakePortsTotal` chunks at once for all players | 8 | 4 |
| `maxAxis` | 512 | 128 |
| `maxBlocks` selection volume | 134217728 | 262144 |
| `maxPreviewBlocks` | 48000 | 8192 |
| `ghostBudget` for client rendering | 4096 | 2048 |

- The work limits apply to each player, job or wright as indicated. Several players can still create considerable load. Swap and Place can use twice the normal crew limit. Lowering `maxJobHistory` can remove older undo entries as new jobs finish.
- `maxJobs` is one limit for builds, shapes, copies, digging, ore jobs and standing harvests. Jobs that wait cost little: a player with more than 25 of them has the whole queue looked at a little less often, and at least once a second. What costs time is wrights at work, so lower `maxWorkingJobs` and `maxWrightsPerJob` first on a busy server.
- The default of `maxJobs` was 50 in older versions. A config file written then still says 50 and keeps that limit. Change it to 200 in the active `wrights-server.toml` with the server stopped. Existing jobs are kept if you set it lower than a player already has. They only can't start new ones.
- `maxJobs` does not count quarries that wait for a wright that can dig what is left of them. A player can have as many of those on top, and past that a quarry ends without waiting.
- `maxBlocks` limits volume, including empty space. With `creditPool = 0`, lowering it also reduces the job credit pool. Check saved designs against the new limits before changing an established server.
- Keep `requireChunksLoaded = true` to wait for missing chunks. Turning it off can skip positions. Nearby port searches only inspect loaded chunks. A remote port visit can load the registered destination.
- `wakePorts` lets a job call a wright from a connected wrightport in a chunk that is not loaded, and lets wrights fill a Storage Chest there. Only that one chunk is loaded, and nothing in it ticks. A port is let go in the tick its wright leaves, and a chest ten seconds after it was last used, or after 30 seconds when others wait. No more than `wakePortsPlayer` for each player and `wakePortsTotal` in all are held at once. All of a player's are let go when they log out. With `wakePorts = false` only loaded ports and chests are used. Measured in a flat test world: eight chunks at once were there after 0.2 seconds and took about 6 ms of server time together, less than 1 ms in any one tick. Minecraft also reads the eight chunks round each of them in part. A thousand places waiting in line cost 0.4 ms a tick.
- `maxPreviewBlocks = 0` keeps the bounds and omits block data in server previews. Individual server previews have a ceiling of 90,000 cells. Lowering `ghostBudget` reduces client drawing work.
- Review `copySettings` and `copyAll` with the actual machine mods. Full copies in Creative can include contents. Some machines store resources in custom tags. Disable both options if operators want every machine placed empty.
- For world isolation set `globalLibrary = false` in the existing `[features]` section. This leaves the world library available when blueprints are enabled.

## Saves and multiplayer

The world contains its own blueprint library, progress and port records. Back up the whole world. **Global** uses the operating system account running the server. Separate server instances under one account can share the same library. Use separate accounts or disable Global if the worlds should stay independent.

- With `APPDATA` set, the directory is `%APPDATA%\Wrights\blueprints`.
- Otherwise it is `.wrights/blueprints` under the Java user's home directory.
- Back up the entire directory, including `library.dat` and `library.dat.bak` when present. A staging server using the live account can change the live library. Use a separate account and a copy of the library for a migration rehearsal.

Save editor changes before disconnecting. On the same server, cancelling a private edit leaves the shared version alone. If another player has saved or deleted the design, reopen the library before trying again. Duplicate a design first to work on independent versions. Two separate server processes can still overwrite edits to the same design.

Building jobs wait while their owner is offline. After reconnecting, check the Jobs screen, remaining materials, range, power and loaded chunks. Check an existing crafting order in the storage network before submitting a replacement.

## Moving a world to a newer Minecraft

A 1.21.1 world made with Wrights 1.0.0 or later can be opened on 26.1.2. It cannot go back to 1.21.1 afterwards.

1. Stop the 1.21.1 server cleanly and keep a full backup of the world and the Global library.
2. Open a **copy** of the world with the 26.1.2 server, its own Curios and its own Wrights JAR.
3. Ports, wrights, names, energy, research, blueprints, finished jobs and jobs under way come along, and so does a worn wrightport. Let each player log in once and check theirs before you go on with the copy.
4. Optional mods that have no version for 26.1.2 yet, such as Create, lose their blocks and items. That is the game's doing, not that of Wrights.

## Staging checks

- Connect two separate clients. Start work from adjacent ports belonging to different players, including matching coordinates in different dimensions. Disconnect one owner and confirm the other job keeps progressing. Rejoin, switch dimensions and check ownership, holograms and queue order.
- Record inventories, named drones, FE and progress. Unload a work area, return, save and restart during work. Check completed cells, undo, full hangars and a missing return port. Reconcile counts after drones land.
- Edit the same blueprint from two clients. Save one, then cancel or save the other. Verify the first player's changes survive. Repeat after deleting the design.
- Test protection and claim mods with a non-owner in Survival. Check placing, exchange, mining and undo across the claim boundary before enabling those tools on a shared server.
- Test AE2 or Refined Storage with actual crafting machines, a full inventory, a disconnected link and a player logging out while a delivery is pending. Count both stored and delivered items.
- Compare normal activity with concurrent large copies and jobs. Watch server tick time, heap use, save duration and client reconnects. If the trial fails, stop and restore the matching world, library, configs and mod versions from backup.
