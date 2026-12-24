# Wrights

A NeoForge mod for Minecraft 1.21.1. Wrights copy a build and place it again. Mark a structure, save it as a blueprint, and send a wright to build it from your inventory, a bound chest, or a linked digital network. Mirror can repeat the block in your other hand, or a whole blueprint, around an anchor.

## Your first job in Survival

1. Craft a **Wright Controller**, a **Wrightport** and a **Scout** wright. The crafting grid below uses four matching Rotor Assemblies, a Power Core, a Chassis and a Fabricator Head.
2. Place the two-block Wrightport and right-click either half to open the hangar. Put the wright in a free bay. Supply Forge Energy through either half, or fit a Fuel Generator Module and put furnace fuel in the Fuel slot.
3. With the controller in hand, open the hangar, choose **Bind Chest** and right-click a container inside the port's boundary. Stock it with the blocks for the job. You can also link a digital network.
4. Hold the controller and press **B**. Start with **Place** inside the port's boundary. **Learn** in the menu has six short lessons and explains the controls for each tool.

| Left | Middle | Right |
| --- | --- | --- |
| Rotor | Power Core | Rotor |
| | Chassis | |
| Rotor | Fabricator Head | Rotor |

The five tiers are Scout, Ranger, Vector, Tempest and Apex. Only a Scout is built from parts. Each tier above it takes a finished wright of the tier below, an Upgrade Kit and the new parts. The chassis sets the highest tier you can fit. Rotors control flight speed, the head controls work rate and reach, and the core reduces energy use. You can fit parts one by one in the hangar, or let a **Basic Assembler** build or upgrade a whole wright up to Vector. The **Advanced Assembler** builds all five tiers with four arms, keeps a queue, takes parts from AE2 or Refined Storage, and takes in wrights you send from their ports. It is also the only way to make Obsidian and Netherite Plating and the Tempest and Apex cores. A wright needs all four matching rotors, a head and a core to fly.

## Research and upgrades

Place a **Basic Research Lab**, put in **samples** and pick a project on the map. By default the lab uses one sample every 15 seconds while its chunk is loaded. You research one project at a time, and the rest wait in your queue. Each player has their own research. All your labs share the queue and work together: two labs are 1.8 times as fast as one, and each extra lab adds a little less. No lab starts a sample that the project does not need.

Research has five ages: Scout, Ranger, Vector, Tempest and Apex. Each age has its own sample with its own slot in the lab, and a sample also works for earlier ages. To reach the next age, let your wrights build blocks, fly a full wright of your age and research most of its projects. Then pay a wright core, some metal and levels. The Basic Research Lab does the first two ages. Research the **Research Lab** in the Ranger age to go further.

A **Crystal Grower** grows **Resonance Crystals** for the Advanced Assembler and the platings and cores it makes. Research the Advanced Assembler or a Tempest part to make one; it takes 4 diamonds, one for each laser. Right-click it with 4 Amethyst Shards and 2 Swarm Thread, and give it power: place it right beside your own Wrightport, or connect a cable. It leaves half of the port's power for your wrights. By default a crystal takes 5 minutes and 6,000,000 FE, or 1,200,000 FE when no mod that makes power is installed (`crystalGrowSeconds`, `crystalGrowerFePerTick` and `crystalGrowerPrice`). Without power it waits and goes on later. Hoppers and pipes can fill it and take the crystals out.

A **Coal Generator** burns furnace fuel and makes power for what touches it, and **Energy Cables** carry it further. Both can be crafted from the start. **Hotter Burn** research makes the generator, and the Fuel Generator Module of your ports, burn faster and get more from each coal. See [ENERGY.md](ENERGY.md).

- **Blueprints** unlocks New template and Use template, then opens the path to Mirror. **Shape** leads to Exchange.
- **Mining** unlocks Quarry, Tunnel and Stairs. Research Mining and Controller Modules before Scanning to find and mine ores with a Scanning Module.
- Research the **Personal Wrightport** to carry your hangar in your inventory or wear it in the Curios slot. Its wrights can use blocks and energy from your inventory.
- A new port starts empty. By default, it has four bays and can store 250,000 FE. Research and fit Wright Bay Upgrades and Energy Upgrades to reach ten bays and 1,000,000 FE. See [Wrightport energy](ENERGY.md) for modules, block costs and server settings.

Creative mode and a Creative Wright Controller bypass research. The server can also disable research.

## Controller

With the controller in hand, **Ctrl + Shift + scroll** switches between Build, Jobs, Info, Link / Bind and Mining. Hold **Shift** for the tool menu: scroll to pick a tool, click to see its modes, right-click to go back, and let go to use it. **Shift + right-click** opens quick settings for the tool. **B** opens the menu, with Build, Wrights and Dig on the front and Blueprints, Research, Hangar, Learn and Settings under them.

**New template** marks a blueprint. Select two corners or drag a box. Move lets you reposition the box before saving. Chests and machines can be saved empty or with permitted settings. Copying their full contents requires Creative mode and server approval.

**Use template** places a blueprint. A hologram follows where you look. The list shows every block and where it will come from. Survival spends those items. Creative builds for free. A job waits in the queue when no wright is free.

**Mirror** uses an anchor. Ctrl-right-click a block face to set it, and Ctrl-right-click air to clear it. Blocks mode places the block in your other hand. Blueprints mode builds mirrored copies of the blueprint you are placing. Choose up to 32 copies around the anchored face, or mirror across the X, Y and Z axes. Breaking a block can send wrights to mine the copies as one job.

**Place** builds paths, bridges and stairs. **Shape** builds forms such as spheres, rings and walls from a material palette.

**Exchange** replaces selected blocks. With Void off, the wrights return the harvested drops. Undo in Survival needs the original block item, which can differ from the drops. For example, if stone dropped cobblestone, supply stone to undo the swap. Restock missing blocks and retry Undo. With Void on, the original gives no drops and can be restored without spending another block.

When a job runs out of blocks or energy, its crew flies home. The job waits for supplies and resumes automatically.

## Jobs and storage

- The Jobs list keeps queue order across restarts. In Survival, Undo and Redo need free wrights within reach of the site. If the original crew has moved on, another crew can take over.
- When a hangar orders wrights, keep its storage link until they dock. Changing the link stops delivery. Collect completed orders from the original network. Named wrights and other loadouts stay in storage when the hangar requests a stock wright.
- **World** stores blueprints in the current world. **Global** shares a library on the computer running the server. If a transfer to Global fails, the blueprint stays in World. A modpack missing some of a design's blocks hides that design in Global until you open the library with those blocks installed.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1 or newer
- Curios API 9.2 or newer for NeoForge 1.21.1
- Java 21

Optional integrations include Jade, JEI, Applied Energistics 2, Refined Storage, Mekanism, Framed Blocks, Create and Copycats+. AE2 links from a wireless access point. Refined Storage links from Link mode.

NeoForge 21.1.265 loads `config/wrights-server.toml` by default. A file at `<world>/serverconfig/wrights-server.toml` overrides it for that world. See the [dedicated server guide](SERVER.md) for installation, multiplayer settings, backups and an upgrade test plan.

## License

All Rights Reserved. You can read this source. Republishing the mod or the code needs permission.

## Development

Use Java 21. On Windows run the Gradle wrapper with `.\gradlew.bat`. On Linux or macOS use `./gradlew`.

| Task | What it checks |
| --- | --- |
| `build` | Compiles the mod, runs the JUnit tests and packages the release jar. |
| `serverBundle` | Runs the build and puts one current Wrights jar and the server guide in a ZIP under the Gradle build directory's `distributions` folder. Install Curios separately. |
| `runGameTestServer -PwrightsMinimal` | Starts a dedicated NeoForge test server with Curios and runs the in-game regression tests. |
| `runGameTestServer` | Repeats the tests with the optional development mods, including AE2. |
| `runGameTestServer -PwrightsRefinedStorage` | Adds Refined Storage and tests both storage adapters together. |

Each server run uses its own world and blueprint directory under the Gradle build directory and exits after the tests. Look for `logs/latest.log` under `gametest-minimal`, `gametest-integrations` or `gametest-storage`. Test fixtures and screenshot automation are excluded from the release jar.

`gradlew runClient` opens the test instance. The first run needs a network connection so Gradle can download Minecraft, NeoForge, and a Java 21 toolchain.

In a new world with cheats, these commands give you a controller and a complete Scout crew for a quick test.

```
/gamemode creative
/give @s wrights:controller
/give @s wrights:personal_wrightport
/give @s wrights:wright
```

Right-click the Personal Wrightport and put the wright into a free bay before starting a job.

`gradlew isolatedPack` writes the jar to `modpack/mods`. That instance still needs Curios beside it. Install Jade too when you want the wright tooltip.
