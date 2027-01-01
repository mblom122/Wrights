# Wrights

A NeoForge mod for Minecraft 1.21.1 and 26.1.2. Wrights copy a build and place it again. Mark a structure, save it as a blueprint, and send a wright to build it from your inventory, a bound chest, or a linked digital network. Mirror can repeat the block in your other hand, or a whole blueprint, around an anchor.

## Your first job in Survival

1. Craft a **Wright Controller**, a **Wrightport**, a **Basic Assembler** and the parts of a Scout: four Rotor Assemblies, a Power Core, a Chassis and a Fabricator Head. Put the parts in the Basic Assembler and press Assemble.
2. Place the two-block Wrightport and right-click either half to open the hangar. Keep the block above it free: the wrights leave through the roof there. Click **+** and put the wright in. Supply Forge Energy through a side of the lower half, or fit a Fuel Generator Module and put furnace fuel in the Fuel slot.
3. With the controller on your hotbar or in a hand, open the hangar, click the chest button and right-click a container inside the port's boundary. Stock it with the blocks for the job. You can also link a digital network.
4. With the controller on your hotbar or in a hand, press **B**. Start with **Place** inside the port's boundary. **Learn** in the menu has six short lessons and explains the controls for each tool.

The five tiers are Scout, Ranger, Vector, Tempest and Apex. Only a Scout is built from parts. Each tier above it takes a finished wright of the tier below, an Upgrade Kit and the new parts. Rotors control flight speed, the head controls work rate and reach, and the core reduces energy use. Parts are put in and changed only in an assembler. A **Basic Assembler** builds or upgrades a whole wright up to Vector. The **Advanced Assembler** builds all five tiers with four arms. Choose any tier and press **Build** once: it goes through every tier up to that one, from the best wright you have below it or from a new Scout. It keeps a queue, takes parts from AE2 or Refined Storage, and takes in wrights you send from their ports. Those come down through the ring above it; an arm fetches parts that lie in the assembler from the bench. It is also the only way to make Obsidian and Netherite Plating, the Tempest and Apex parts, the Carry Module, the Crystal Generator and the Fusion Core. A wright needs all four matching rotors, a head and a core to fly. Wrights with mixed parts from older worlds still fly, and an assembler can make them whole with only the parts they lack.

Both assemblers also make parts and materials, in the **Components** tab of the Basic Assembler and the **Build** tab of the Advanced Assembler. The Basic Assembler makes the Ranger and Vector parts, Copper, Iron and Gold Plating, Lift Coils and Swarm Thread, and needs no power. The Advanced Assembler makes all of these and the Tempest and Apex parts too, and runs on FE. In the Basic Assembler a part takes 20 seconds, as long as a wright, and a batch of a material 10. Faster Assembly I and II bring that down to 12 and 6 seconds, and then 8 and 3. The Advanced Assembler makes a material in 4 seconds and a part in 8, or in 2.5 and 5 with Hyper Assembly. Servers can change the times. When a wright waits for parts, the Advanced Assembler makes the missing ones from Ranger and up by itself, all the way from raw materials. It leaves alone what a part or material you ordered is about to use. It can also keep a number of each part and material in stock: set **Always keep** in the Build tab, and it makes new ones from what lies in it when there are fewer. Orders always go first. A hopper or pipe below takes out what is kept in stock. Scout parts you put in yourself, or they come from the network. Parts from Ranger and up are made only in an assembler. A Crafting Table still makes Copper, Iron and Gold Plating, Lift Coils and Swarm Thread, but an assembler gives more: 6 platings or Lift Coils for what 4 cost in a Crafting Table, and 12 Swarm Thread for what 8 cost. Four rotors are one job. Scout parts are made in a Crafting Table.

## Research and upgrades

Place a **Basic Research Lab**, put in **samples** and pick a project on the map. By default the lab uses one sample every 15 seconds while its chunk is loaded. You research one project at a time, and the rest wait in your queue. Each player has their own research. All your labs share the queue and work together: two labs are 1.8 times as fast as one, and each extra lab adds a little less. No lab starts a sample that the project does not need.

Research has five ages: Scout, Ranger, Vector, Tempest and Apex. Each age has its own sample with its own slot in the lab, and a sample also works for earlier ages. To reach the next age, let your wrights build blocks, fly a full wright of your age and research most of its projects. Then pay a wright core, some metal and levels. Scout projects need no power. From the Ranger age on each lab uses power while it works, more in each age: put a Coal Generator beside it or connect an Energy Cable, see [ENERGY.md](ENERGY.md). The Basic Research Lab does the first two ages. Research the **Research Lab** in the Ranger age to go further.

A **Crystal Grower** grows **Resonance Crystals** for the Advanced Assembler and the platings and cores it makes. Research the Advanced Assembler or a Tempest part to make one; it takes 4 diamonds, one for each laser. Right-click it with 4 Amethyst Shards and 2 Swarm Thread, and give it power: place it right beside your own Wrightport, or connect a cable. It leaves half of the port's power for your wrights. By default a crystal takes 5 minutes and 6,000,000 FE, or 1,200,000 FE when no mod that makes power is installed (`crystalGrowSeconds`, `crystalGrowerFePerTick` and `crystalGrowerPrice`). Without power it waits and goes on later. Hoppers and pipes can fill it and take the crystals out.

A **Coal Generator** burns furnace fuel and makes power for what touches it, and **Energy Cables** carry it further. Both can be crafted from the start. **Hotter Burn** research makes the generator, and the Fuel Generator Module of your ports, burn faster and get more from each coal. See [ENERGY.md](ENERGY.md).

- **Blueprints** unlocks Copy with Use template, then opens the path to Mirror. **Shape** leads to Swap.
- **Dig** unlocks Quarry, Tunnel and Stairs. Research Ore Ping after it to find and mine ores, then Scanning to see further. A lens shows which ore is which.
- **Survey** makes the Survey Module. A wright that has it flies over the land round its placed Wrightport and fills your **ore map**, which you open under Dig in the main menu, or from the port. Ore survey under Dig sends it out. Tick the ores you want there and press Mine selected: wrights dig them around that port and all ports connected to it. **Standing Order** (Ore orders, under Routines) keeps as many of them in stock as you say, and **Deep Scan** looks 7 by 7 chunks round the port.
- Digging clears the place and gives nothing at first. **Keep the Blocks** brings you what is dug. **Fortune** and **Silk Touch** make modules for single wrights, and **Own Pickaxe** lets a wright dig with the enchantments of a pickaxe you give it. A better build head digs faster, digs harder blocks and digs more of them at once. Obsidian and other blocks that need a diamond pickaxe take a Vector or better.
- **Harvest Crystals**, in the Vector age, lets wrights look after Budding Amethyst. Pick Harvest under Routines and right-click a block once: from then on a free wright comes for each crystal on it as soon as it is full-grown, until you delete the harvest. Click more blocks nearby to add them to the same job, use Ctrl + scroll to take in a whole geode, or pick the area with two corners. Routines, Harvest lists them all: show, pause or delete one or all, or click one to change its name, area, wrights and dig mode. Wrights never take buds or Budding Amethyst. It works where the world is loaded, and it waits when there is no room for the shards. AE2 certus crystals count too, and packs can add more to the block tags `wrights:crystal_clusters` and `wrights:crystal_buds`.
- Research the **Personal Wrightport** to carry your hangar in your inventory or wear it in the Curios slot. Its wrights can use blocks and energy from your inventory.
- A new port starts empty. By default, it has four bays and can store 250,000 FE. Research and fit Wright Bay Upgrades and Energy Upgrades to reach ten bays and 1,000,000 FE. See [Wrightport energy](ENERGY.md) for modules, block costs and server settings.
- Research **Carry** in the Tempest age to let a wright lift one block with everything in it and bring it along. See [Carry](#carry).

Creative mode and a Creative Wright Controller bypass research. The server can also disable research.

## Controller

With the controller in hand, hold **Shift** for the tool menu. It opens on the tool you use: scroll to pick, left-click to go in or to open the quick settings of the tool you use, right-click to go back, and let go to use it. A quick Shift + left-click opens those settings at once. Shift + middle-click goes back to the tool you used last, one more click to the one before it, and letting go of Shift switches to it. **Ctrl + Shift** goes straight to Wrights, Jobs, Build, Dig, Storage and Routines. In every tool right-click does the next thing and left-click lets go of the last one, and the line above the hotbar names both. Over a chest or a machine the tools rest, and a right-click opens it as usual. **Shift + B** opens the Personal Wrightport you carry. **B** opens the menu, with Wrights, Jobs, Build, Dig, Storage and Routines on the front and Blueprints, Research, Ports, Learn and Settings under them.

**Copy** copies a build. Right-click two corners or aim a box, and the copy hangs where you look: right-click places it, left-click goes one step back, and middle-click opens the editor, where you name it and save it as a blueprint. Move lets you reposition the box and copies there. Chests and machines can be saved empty or with permitted settings. Copying their full contents requires Creative mode and server approval.

**Use template** places a blueprint. A hologram follows where you look. The list shows every block and where it will come from. Survival spends those items. Creative builds for free. A job waits in the queue when no wright is free.

**Mirror** uses an anchor. Ctrl-right-click a block face to set it, and Ctrl-right-click air to clear it. Blocks mode places the block in your other hand. Blueprints mode builds mirrored copies of the blueprint you are placing. Choose up to 32 copies around the anchored face, or mirror across the X, Y and Z axes. Breaking a block can send wrights to dig the copies as one job.

**Place** builds paths, bridges and stairs. **Shape** builds forms such as spheres, rings and walls from a material palette.

**Swap** replaces selected blocks. With Void off, the wrights return the harvested drops. Undo in Survival needs the original block item, which can differ from the drops. For example, if stone dropped cobblestone, supply stone to undo the swap. Restock missing blocks and retry Undo. With Void on, the original gives no drops and can be restored without spending another block.

Wrights fly to their work and home again. With **Wormhole** research (Vector age), wrights of all tiers go from one of your Wrightports to another by portal, placed or worn, when that is clearly quicker than flying. With only one Wrightport they fly. **Apex Wormhole** comes last and is for Apex wrights only: an Apex goes by portal from its Wrightport to its work and home again, and opens its own small portals between two places more than 28 blocks apart (`apexWormholeBlocks`).

When a job runs out of blocks or energy, its crew flies home. The job waits for supplies and resumes automatically.

## Carry

A wright from the Personal Wrightport you wear can lift one block with its contents, such as a full chest, a machine or a spawner, and follow you until you set it down.

1. Research **Carry** and make a **Carry Module** in the Advanced Assembler.
2. Hold the module and right-click to fit it to a wright in the port you wear. Sneak and right-click takes it back.
3. Hold **Ctrl + Shift** with the controller, open Build and choose Move block. Right-click a block to lift it, and right-click where it shall stand. **Ctrl + scroll** turns it.

By default a lift costs 500,000 FE (`carryEnergy`), more than a port holds without Energy Upgrades. Energy items you carry count too. Carrying and setting down are free. Blocks that are part of something larger, unbreakable blocks and blocks where you may not build stay where they are. Packs can add more to the block tag `wrights:never_carry`. The world keeps a carried block safe through logout and death. `carryEnabled` turns Carry off; a block that is already carried can still be set down.

## Jobs and storage

- The Jobs list keeps queue order across restarts. In Survival, Undo and Redo need free wrights within reach of the site. If the original crew has moved on, another crew can take over.
- **Wrights chests**: the Dump, Storage, Supply and Request Chests have a rule built in, and wrights carry items between them. A chest takes a label, shown on a plate on its front, a Filter that takes or refuses items and item tags, and a Sort button. The Filter button is in the bar over the open chest; Shift + right-click on any chest with the Controller in hand opens the same settings, whatever tool is picked. The Storage page in the menu lists your chests and lets you change all of this from anywhere. Under Routines > Logistics you pause what wrights carry by themselves, and make your own routes from one chest with a rule to another. With the Storage tool, right-click gives an ordinary chest the picked rule and left-click removes it. Chest Space research opens up to 54 slots, and a Stack Upgrade makes every slot hold up to 16 stacks. A broken chest drops as one item with everything in it, and set down again it is the chest it was.
- **Machine Feeding**: research it in the Vector age, then hold the Controller, press Shift + right-click on a furnace, blast furnace or smoker and choose Run machine. Click what goes in, and wrights bring it from Dump and Storage Chests and carry what the machine makes to the Storage Chest that takes it. A furnace gets fuel from a short list of its own, coal and charcoal to begin with. Wrights feed only machines they know: furnaces, blast furnaces and smokers, and blocks a pack maker adds to the block tag `wrights:machines` after seeing that the block takes what it works on from above and gives what it made below. A brewing stand cannot be run yet, and a bucket or filled bottle is never fed to one.
- **Who does what** on the Wrights page decides which wrights go on a job, and **Table** shows it for all of them. For each kind of job you let everyone go, some go first, or only some go. A job for only some wrights waits when they are away.
- A hangar takes finished wrights from a linked network, with their names and parts. When you ask for more than there are, your Advanced Assembler can build the rest as Scouts, which fly to that hangar when they are done.
- **World** stores blueprints in the current world. **Global** shares a library on the computer running the server. If a transfer to Global fails, the blueprint stays in World. A modpack missing some of a design's blocks hides that design in Global until you open the library with those blocks installed.

## Requirements

Each Minecraft version has its own Wrights file, and the file name says which. Files named `wrights-<version>.jar`, up to 1.1.0, are for 1.21.1.

| | Minecraft 1.21.1 | Minecraft 26.1.2 |
| --- | --- | --- |
| Wrights file | `wrights-mc1.21.1-<version>.jar` | `wrights-mc26.1.2-<version>.jar` |
| NeoForge | 21.1 or newer for 1.21.1 | 26.1.2.71 or newer |
| Curios API | 9.2 or newer | 15.0 or newer |
| Java | 21 | 25 |

Optional integrations include Jade, JEI, Applied Energistics 2, Refined Storage, Mekanism, Framed Blocks, Create and Copycats+. Create, Copycats+ and Mekanism are supported on 1.21.1 only. AE2 links from a wireless access point. For Refined Storage, choose Link under Wrights and right-click an RS Controller.

NeoForge 21.1.265 loads `config/wrights-server.toml` by default. A file at `<world>/serverconfig/wrights-server.toml` overrides it for that world. See the [dedicated server guide](SERVER.md) for installation, multiplayer settings, backups and an upgrade test plan.

## License

All Rights Reserved. You can read this source. Republishing the mod or the code needs permission.

## Development

Use Java 21. Minecraft 26.1.2 also needs Java 25, which Gradle can download. On Windows run the Gradle wrapper with `.\gradlew.bat`. On Linux or macOS use `./gradlew`.

The code in `src/` is written for Minecraft 1.21.1. [Stonecutter](https://stonecutter.kikugie.dev) builds the same code for 26.1.2 with `gradlew -Pwrights26 :26.1.2:jar --no-configuration-cache`. Settings for each version are in `versions/<version>/gradle.properties`. Do not run Stonecutter's tasks for switching version, because they rewrite `src/`.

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

Shift + right-click the Personal Wrightport in your hand and click **+** to put the wright in. Then right-click with it to wear it before starting a job.

`gradlew isolatedPack` writes the jar to `modpack/mods`. That instance still needs Curios beside it. Install Jade too when you want the wright tooltip.
