# Wrightport energy

Wrights spend Forge Energy (FE) when they work on blocks. Flight itself costs no energy. Creative mode and the Creative Wright Controller bypass block costs. To disable energy costs and generator output, set `energy = false` under `[features]` in `config/wrights-server.toml`. If `<world>/serverconfig/wrights-server.toml` exists, edit that override instead. See the [server guide](SERVER.md).

## Which store pays?

| Launch | Source |
| --- | --- |
| Placed Wrightport | The launching port's own buffer. Connect an FE cable to a side of the lower half or fit a generator module. The chunk must be loaded. |
| Personal Wrightport | Energy items that allow extraction in the player's inventory, then Curios. The Personal Wrightport's own buffer counts as an energy item. |

A placed port cannot draw from the player's batteries. A personal job can draw from multiple items, up to `personalEnergyRate` per block. With the default limit of 10,000 FE, a more expensive block will stall even if the player carries enough energy.

Both port items can hold charge. A new port starts empty. Breaking a placed port with a pickaxe preserves its charge. While a player stands on a block in the `wrights:item_chargers` tag, the mod also moves energy from other carried batteries into personal ports. This includes Mekanism's chargepad when Mekanism is installed.

## Capacity and upgrades

Both types of port have one slot for Energy Upgrades and one for Wright Bay Upgrades. Each research track has three levels. They let you fit two, four or six upgrades of that kind per port. Research raises the limit. You still have to install the items.

| Upgrades of the corresponding kind | Capacity at default settings | Wright bays at default settings |
| --- | ---: | ---: |
| 0 | 250,000 FE | 4 |
| 1 | 375,000 FE | 5 |
| 2 | 500,000 FE | 6 |
| 3 | 625,000 FE | 7 |
| 4 | 750,000 FE | 8 |
| 5 | 875,000 FE | 9 |
| 6 | 1,000,000 FE | 10 |

The server setting `portEnergy` sets the fully upgraded capacity. A port starts with two eighths of that amount and each Energy Upgrade adds one eighth. The minimum is 1,000 FE. Removing an Energy Upgrade can discard charge above the new limit. The server setting `maxWrightsCarried` can limit the number of bays further.

The server setting `portEnergyTransfer` defaults to 10,000 FE per transfer into or out of a port. This is separate from the personal job limit.

## Generators

Both hangars have three module slots and a fuel slot. Fit one of each supported kind. The Fuel Generator is available from the start. Solar and kinetic generation each require research.

| Module | Works in | Config key | Default output |
| --- | --- | --- | --- |
| Solar Module | Both ports | `solarEnergyPerTick` | 10 FE per tick in daylight under open sky, half in rain |
| Fuel Generator Module | Both ports | `fuelEnergyPerTick` | 40 FE per burning tick, up to 64,000 FE from one coal |
| Kinetic Charger Module | Personal only | `kineticEnergyPerBlock` | 25 FE per whole block travelled on foot, in water or in the air |

The same slots take a Fusion Core in a personal port. It makes no energy, see below.

Placed ports generate every eight game ticks. Carried or worn personal ports generate every 20 ticks. Solar runs first, then kinetic where available, then fuel. Riding, spectator movement and steps over ten blocks in one tick do not count toward kinetic charging.

Put furnace fuel in the Fuel slot. The generator pauses when the buffer fills or you remove the module. With a lava bucket, the empty bucket stays in the slot.

Hotter Burn research also lifts the Fuel Generator Module: it burns as fast and gets as much from each coal as a Coal Generator of the same level, measured against `fuelEnergyPerTick`. Set `hotterBurnFuelModule` to `false` to leave the module as it is.

## Coal Generator

A **Coal Generator** is a block that burns furnace fuel and makes Forge Energy. It needs no research. Craft it from a furnace, 4 Copper Plating, 3 iron ingots and 1 redstone. Right-click it to put fuel in its one slot. Hoppers and pipes can fill it from every side, and take out the bucket a lava bucket leaves.

It gives its power to every block that touches it and takes Forge Energy: a Wrightport, a research lab, a Crystal Grower on top of it, an Advanced Assembler, an Energy Cable, or a machine or cable of another mod. All of them get equal shares. Generators that touch each other pass power along, so a row of them works as one.

It holds 100,000 FE (`coalGeneratorCapacity`). When that is full it stops and burns nothing until there is room again. While it burns, the fire in its front glows and flickers, smoke rises from the chimney, and it gives light. A generator you break drops its fuel, and the power it held is lost.

**Hotter Burn I, II and III** in the Research Lab make it burn faster and get more from each coal. The research belongs to the player, so it reaches the generators that player has already placed within a second. The lamps on the front show the level.

| Level | Research | Age | FE per tick | FE from one coal | Config keys |
| --- | --- | --- | ---: | ---: | --- |
| 0 | None | Scout | 40 | 64,000 | `coalGeneratorFePerTick`, `coalGeneratorFePerCoal` |
| 1 | Hotter Burn I | Ranger | 80 | 80,000 | `hotterBurn1FePerTick`, `hotterBurn1FePerCoal` |
| 2 | Hotter Burn II | Vector | 160 | 100,000 | `hotterBurn2FePerTick`, `hotterBurn2FePerCoal` |
| 3 | Hotter Burn III | Tempest | 320 | 125,000 | `hotterBurn3FePerTick`, `hotterBurn3FePerCoal` |

Other fuels give by their burn time: a block of coal ten times a coal, a lava bucket 12.5 times, a stick a sixteenth. A generator works for the player who placed it. With research switched off on the server, every generator is at level 3.

## Crystal Generator

The **Crystal Generator** is the strong generator of the late game. It is two blocks high: a broad ring lying flat over a foot, with its fuel standing on a pedestal in the middle of the ring. It burns Amethyst Shards, Amethyst Blocks and Resonance Crystals, and nothing else.

Forge Energy per tick, by fuel and by research:

| | Amethyst (shard or block) | Resonance Crystal | Holds | Config keys |
| --- | ---: | ---: | ---: | --- |
| Without research | 2,000 | 10,000 | 2,000,000 | `crystalGeneratorFePerTick`, `crystalGeneratorCrystalFePerTick` |
| Resonance Overdrive | 5,000 | 25,000 | 5,000,000 | `resonanceOverdrive1FePerTick`, `resonanceOverdrive1CrystalFePerTick` |
| Stronger Overdrive 1/2 | 20,000 | 100,000 | 20,000,000 | `resonanceOverdriveFePerTick`, `resonanceOverdrive2CrystalFePerTick` |
| Stronger Overdrive 2/2, with an Overdrive Core | 100,000 | 500,000 | 100,000,000 | `resonanceOverdrive3FePerTick`, `resonanceOverdrive3CrystalFePerTick` |

- **How long a piece burns** is the same at every level: an Amethyst Shard 30 seconds (`crystalGeneratorShardSeconds`), an Amethyst Block as long as 4 shards, 2 minutes (`crystalGeneratorBlockShards`), a Resonance Crystal 2 minutes (`crystalGeneratorCrystalSeconds`). So a shard is worth 1,200,000 FE without research and 60,000,000 at level III, and a Resonance Crystal 24,000,000 without research and 1,200,000,000 at level III.
- **It holds** what it makes from Resonance Crystals in ten seconds at its level (`crystalGeneratorBufferSeconds`).
- **Fuel.** The fuel slot holds one stack of one fuel. Right-click the generator with fuel in your hand to put in as much as there is room for; with no room, or anything else in the hand, its window opens. Hoppers and pipes fill it from every side of both blocks, and take nothing out. The piece that burns is always burnt out, at its own rate, before the next is lit, also when the next is another fuel.
- **It wastes nothing.** When nothing takes its power and it is full, it stops and lights no new piece.
- **Power out.** It gives its power out through the four outlets on the sides of its lower block, through its bottom, and through the light blue plate on top, which its four arms hold. The sides of the upper block are closed. An Energy Cable carries 10,000 FE per tick, so from Stronger Overdrive on, or with Resonance Crystals, use Resonance Cables or Beam Links.
- **Research.** Crystal Generator is a project of the Tempest age in the Power part of the research map, and needs the Advanced Assembler and the Tempest Power Core, which its recipe takes. Resonance Overdrive is a project of the Tempest age (24 samples) and needs Crystal Generator. Stronger Overdrive is one project of the Apex age with two levels: the first (40 samples) needs Resonance Overdrive, and the second (64 samples) also needs the Apex Power Core and opens the Overdrive Core. What a generator makes follows the research of the player who placed it. They were called Resonance Overdrive I, II and III before, and nothing that was researched is lost.
- **Overdrive Core.** The last level also needs an Overdrive Core fitted to the generator: right-click the generator with it, or put it in the core slot in the window. You can take it out of that slot again. The fuel that burns then keeps the time it has left, at the new rate. Without it the generator stays at the level before, and its window says so. The window calls the levels of a generator Overdrive I, II and III. The core comes off when the generator is broken. You can see that it is in: a gold capsule sits in each of the four claws, and a gold halo turns over the ring. While the generator burns, strands of light wind up round the fuel into the halo, lightning jumps from the capsules to the fuel, and waves of light spread out from the halo. It is made in the Advanced Assembler, after Stronger Overdrive 2/2, from 1 Apex Power Core, 4 Resonance Crystal and 1 Nether Star.
- **What you see.** The fuel stands still on the pedestal: a cluster of dark amethyst shards, a small Amethyst Block on one corner, or a Resonance Crystal. While it burns it glows and a white wave rises through it, the ring turns round it, a ring of violet plasma runs inside the ring, four claws shoot thin lasers down on it, a pulse of light runs up the strips on the arms, and it hums. A Resonance Crystal is brighter than amethyst, with a pale heart. With Resonance Overdrive everything is faster and stronger. With fuel but nothing to do, the next piece stands there unlit; an empty generator's pedestal is bare. It gives light while it burns.
- **The window** names the fuel that burns and the time it has left, and writes large numbers short: 20M is 20,000,000 and 1.2G is 1,200,000,000.
- **Recipe.** It is made in the Advanced Assembler from 4 Obsidian Plating, 2 Resonance Crystal, 4 Lift Coil and 1 Tempest Power Core.
- **Settings from before the three levels.** `crystalGeneratorFePerShard` and `resonanceOverdriveFePerShard` are no longer read: what a piece gives is its rate times the time it burns. A server that still had the old 4,000 in `resonanceOverdriveFePerTick` gets the new 20,000 once; a number you chose yourself stays.

## Solar Panels

A **Solar Panel** is a block that makes Forge Energy from daylight. There are five, one for each age. It works when it is day and nothing is above it. Rain or thunder halves what it makes. At night, under a roof, and in the Nether and the End it makes nothing.

| Panel | Research | Age | FE per tick | In rain | Holds | Config key |
| --- | --- | --- | ---: | ---: | ---: | --- |
| Scout Solar Panel | Solar Module | Scout | 10 | 5 | 2,000 | `scoutSolarPanelFePerTick` |
| Ranger Solar Panel | Ranger Solar Panel | Ranger | 25 | 12.5 | 5,000 | `rangerSolarPanelFePerTick` |
| Vector Solar Panel | Vector Solar Panel | Vector | 60 | 30 | 12,000 | `vectorSolarPanelFePerTick` |
| Tempest Solar Panel | Tempest Solar Panel | Tempest | 150 | 75 | 30,000 | `tempestSolarPanelFePerTick` |
| Apex Solar Panel | Apex Solar Panel | Apex | 400 | 200 | 80,000 | `apexSolarPanelFePerTick` |

The Solar Module's research opens the Scout panel as well. Each later panel has its own project in the Power part of the research map, and needs the one before it.

| Panel | Recipe |
| --- | --- |
| Scout | 3 glass, 2 Copper Plating, 1 daylight detector, 1 redstone |
| Ranger | 1 Scout Solar Panel, 4 Iron Plating, 1 Lift Coil |
| Vector | 1 Ranger Solar Panel, 4 Gold Plating, 1 Swarm Thread |
| Tempest | 1 Vector Solar Panel, 4 Obsidian Plating, 1 Resonance Crystal |
| Apex | 1 Tempest Solar Panel, 4 Netherite Plating, 1 Resonance Crystal |

A panel gives its power to every block that touches it, the same way a Coal Generator does: a Wrightport, a machine, an Energy Cable, or a machine or cable of another mod. Panels that touch each other pass power along, so a field of them needs only one cable. A panel holds what it makes in 10 seconds of full sun (`solarPanelBufferSeconds`) and stops when that is full.

The lines between its cells glow and pulse while the sky gives it power, and go dark at night or under a roof. Click a panel to open its window. It says what the panel makes now, or why it makes nothing, and what it holds. Jade shows the same. Setting a panel's rate to 0 switches that panel off.

## Charging items

The Coal Generator, the Crystal Generator and every Solar Panel have a charging slot in their window, with a power sign while it is empty. An item in it is filled from what the machine holds, before the machine hands the rest to its neighbours.

- **What goes in:** one Personal Wrightport or Wrightport, or an item of another mod that takes Forge Energy. Nothing else.
- **How fast:** up to 10,000 FE per tick (`generatorChargePerTick`), and never more than the item takes or the machine holds. A small generator charges as fast as it makes power. 0 switches charging off.
- **Shift-click** sends such an item to the charging slot, also when it could burn as fuel. Is the slot taken, the item stays where it is.
- **Hoppers and pipes** do not see the charging slot or the core slot. They only fill the fuel slot.
- A full item stays in the slot until you take it out. When the machine is broken, the item drops.

## Energy Cable

An **Energy Cable** carries Forge Energy. It needs no research. Craft 6 from 2 Copper Plating and 1 redstone. It joins by itself to other cables and to every block beside it that has Forge Energy. It runs on into the machine, so it does not end in the air. A Wrightport takes power on the four sides of its lower half and from below: its upper half and its top are closed, so nothing stands over the hatch.

A run of cables holds no power. What goes in at one end is handed to the machines at the other ends in the same tick, in equal shares, and what they cannot take is never accepted. So nothing is lost on the way, whatever the length. A run moves up to 10,000 FE per tick in all (`energyCableTransfer`). A run can be up to 4,096 cables; more than that are left out. Loops are fine.

The line along a cable pulses while power goes through it, and is steady and dim two seconds after the power stops.

### Resonance Cable

A **Resonance Cable** is the same thin cable for the late game: a run of only Resonance Cables moves up to 1,000,000 FE per tick in all (`resonanceCableTransfer`). It is black with gold edges, has a crystal in every joint, and light on all four sides that goes from violet to light blue, where the Energy Cable has one cyan line. While power goes through it, white light runs along it. It joins to Energy Cables too, and a run with both kinds in it moves what an Energy Cable does, so keep a strong line pure. It is opened by Resonance Overdrive. Craft 8 from 8 Energy Cables round the edge, with 2 Gold Plating and 1 Resonance Crystal through the middle.

## Beam Link

A **Beam Link** sends Forge Energy through the air, with no cable. It is a small block that sits on any face of another block, as a button does. It breaks off when that block goes. On a machine it sinks a little into it. It does not go on a side that is closed for power: the top and the upper half of a Wrightport, the upper sides of a Crystal Generator, and all but the bottom of a Crystal Grower.

Each link is one of two kinds, and you change it by hand:

- A **Send link** (arms in, cyan line) takes the power of the block it sits on, if that block lets power out: a generator, a Solar Panel, a Wrightport, a battery of another mod. It also takes what generators and Energy Cables beside it hand it. It is no battery: what comes in goes on in the same tick or the next.
- A **Receive link** (arms out, amber line) puts what it gets into the block it sits on: a Wrightport, a machine, or an Energy Cable that carries it further.

| | Beam Links (Tempest age) | Stronger Beams 1/2 (Apex age) | Stronger Beams 2/2 (Apex age) | Config keys |
| --- | ---: | ---: | ---: | --- |
| Reach of one beam | 32 blocks | 64 blocks | 64 blocks | `beamLinkRange`, `beamLink2Range`, `beamLink3Range` |
| FE per tick over one beam | 10,000 | 100,000 | 500,000 | `beamLinkFePerTick`, `beamLink2FePerTick`, `beamLink3FePerTick` |

- **Send or Receive.** A new link is a Send link. Sneak and right-click it with empty hands to make it a Receive link, and again to change it back. A link that is changed lets go of the beams it had to others. Beams that others have to it stay.
- **Joining: from, then to.** Right-click the link the power comes from, then the link it goes to. Any two can be joined, Send or Receive, and power goes over the beam only that way. The same two clicks part them again. The two in the other order turn the beam round. A right-click on the link you picked lets go of it. Do it with empty hands, or with the Wright Controller while Link is picked; then a left-click anywhere lets go too. A line over the hotbar says what happened, with the places of both links.
- **One rule for all links.** What comes to a link, over all beams to it and from its own block together, goes to its own block first if that block uses power. The rest goes in even shares over the beams from it. That holds for a Receive link, and for a Send link that another link beams to when it sits on a machine or a Wrightport: it fills that block and never takes power out of it. On a generator, a cable or a battery of another mod, a Send link gives the power of its block, also in the middle of a row.
  - **In a line** the first machine is filled first, then the second, and so on to the end, all in the same tick. Example: 100,000 FE per tick comes in and the first machine uses 50,000, so the second gets 50,000; when the first is full, the second gets all 100,000. A link on the way needs no machine of its own: put it on any block.
  - **A machine takes only so much in a tick.** A Wrightport, a Research Lab and a Crystal Grower take 10,000 FE per tick each (`portEnergyTransfer`, `labMaxInput`, `crystalGrowerMaxInput`). When a beam brings more than that, the next ones in the row get the rest and fill at the same time. An empty Wrightport that holds 250,000 FE is full in 25 ticks.
  - **Split**, with several beams from one link, all of them get even shares. A beam counts as one, however many links hang behind it. What one cannot use goes to the others. When an amount does not divide, the odd FE goes to a new one each time.
  - **Together**, with several beams to one link, all of them add up. A link that needs less than it could get asks each beam, and its own block if it is a Send link, for as much.
- **Links help each other.** A Receive link can beam on to a Send link. Example: Send link A beams to Receive link B, and B to Send link C. The machine at B is filled first. What is left goes on to C, comes on top of what C takes from its own block, and goes out over the beams from C.
- **Networks.** All links that are joined, straight or over other links, make one network. There is no limit on how many links a network has, or how many beams go from or to one link. Where one way is full or there is too little power, a network uses other ways, so that as much power as possible is moved.
- **The limit is for each beam**, not for the link. A link with three beams sends three times as much as with one. All that goes through a beam counts: what the link takes from its own block and what it passes on together.
- **No rings.** A click that would let power go round in a ring is refused and says so. If a ring comes about in another way, as in an older world, power still never goes round: one beam of the ring stays idle until another one is gone.
- **Older worlds.** Beams between links that stand already keep the way they were joined: from the Send link, and between two Send links from the one that was clicked first. Before, power could also go back over the beam of a Send link. A beam that could only be used backwards, from a link with no power to one that has it, is turned round by itself, once.
- **Nothing is lost.** A network takes no more than its Receive links have room for. If you break a Send link with power on its way through it, that power goes to the other links. Walls do not stop a beam. All links must be in the same dimension.
- **Reach and limit follow the owner of the link a beam comes from**, the player who placed it. The beam comes from the link you clicked first. New research also counts for links that already stand.
- **Clear all links.** With the Wright Controller in the main hand and Link picked, middle-click a Beam Link: all its beams go, its own and those of others to it. A beam from a link whose chunk is not loaded stays. On the chest or the digital storage you have linked, a middle-click unlinks that.
- **Out of reach or not loaded.** A link that is too far away, as after a change of the settings, waits and is not forgotten. So does one whose chunk is not loaded: the rest of the network goes on without it, and no chunk is loaded for it. If the link that is away is the only way to other links, those wait too. A link that is broken is forgotten.
- **What you see.** A Send link has its arms in against the crystal and a cyan line round its foot; a Receive link has its arms out and an amber line. Both have a blue crystal. They fold over when you change it. The beam goes through the middle of each block on its way. When the two links are not in line, it turns squarely: half the way out, over, and the rest of the way. A beam always joins two links, so you can tell what is joined to what: a wide, pulsing beam with small white blocks of light running the way the power goes, and while nothing goes through, a thin, dim line with much smaller lights that creep along it the way the power would go. While a Send link sends, small blocks of light run up its arms and into its crystal, and become the beam. Jade shows the kind, how many links it gets power from and sends power to, how many links its network has, and how much goes through this link. On a link that sends on it also shows how much of the power goes into its own block and how much is sent on.
- **A Send link on a Wrightport empties that port when it is the first in the row.** When another link beams to it, it fills the port instead. That stays so while the other link is in a chunk that is not loaded.
- **Research.** Beam Links is a project of the Tempest age in the Power part of the research map and needs the Advanced Assembler project, which opens the Resonance Crystal and Gold Plating its recipe takes; the Beam Links project itself opens Obsidian Plating and the Lift Coil. Stronger Beams is one project of the Apex age with two levels, and needs Beam Links.
- **Recipe.** At a crafting table, after the research: 1 Resonance Crystal on top, 2 Gold Plating with 1 Lift Coil between them in the middle, 1 Obsidian Plating at the bottom. It gives 1 Beam Link.
- `energy = false` in the server config switches Beam Links off with everything else.

## Fusion Core

A Fusion Core goes in a module slot of a Personal Wrightport. A placed Wrightport does not take it. It needs its own research project in the Apex age.

1. Charge the port to 50,000 FE (`fusionCoreStart` in the server config). The core starts, and the charge stays in the port. A port that cannot hold that much starts it when it is full.
2. From then on, everything the wrights of that port do costs 0 FE: placing, digging, voiding, swapping, Fortune, Silk Touch and ore scans. The port can be empty, and `personalEnergyRate` does not hold them back.
3. Take the core out and it stops. Put it back and the port must hold 50,000 FE to start it again.

It stays started when the charge falls, and through saving, dropping and moving the port. It only takes the price away: it never fills the port, and gives nothing to other items, cables or modules. Wrights from a placed port still use that port's own store.

`fusionCore` in the server config turns it off. A core that had started goes on when it is turned on again.

## Research labs

Projects of the Scout age need no power. From the Ranger age on, a lab uses power while it works on a sample. The price follows the age of the **project**, not of the sample. It is the same in a Basic Research Lab and a Research Lab.

| Age of the project | FE per tick for each lab | FE for one sample (15 seconds) |
| --- | ---: | ---: |
| Scout | 0 | 0 |
| Ranger | 20 | 6,000 |
| Vector | 80 | 24,000 |
| Tempest | 300 | 90,000 |
| Apex | 1,000 | 300,000 |

- **How to give it power.** Put a Coal Generator beside the lab, or join them with an Energy Cable. Neither needs research. Solar Panels, Beam Links, and generators and cables of other mods work too. Power goes in from every side and never comes out again.
- **From a Wrightport.** A lab also takes power from a placed Wrightport that touches it and has the same owner. It takes only what the port holds above half.
- **Labs that work together** each pay the full price. Four labs on a Vector project use 320 FE per tick.
- **Without power** a lab stands still. It keeps the sample and the time it has put in, and goes on when it has power again. Other labs with power go on meanwhile. The lab screen and the sign over the lab say how much power is missing.
- **A lab that waits uses nothing**, whether it waits for samples, for a new project or for the next age.
- A lab stores 200,000 FE (`labCapacity`) and takes in up to 10,000 FE per tick (`labMaxInput`). The charge is saved with the world. A lab you break drops its samples, and the power it held is lost.
- `researchFePerTick` sets the price for each age, Scout first. 0 means that age needs no power.
- A lab whose owner is online in Creative pays nothing.
- **Worlds from before this change.** Their labs start with an empty store, so projects from the Ranger age on wait until the lab gets power. No samples and no progress are lost.

## Crystal Grower

A crystal takes at least 5 minutes. What it costs depends on the mods on the server:

| Mods on the server | FE per tick | FE for one crystal |
| --- | ---: | ---: |
| Another mod that makes power | 1,000 | 6,000,000 |
| None | 200 | 1,200,000 |

The full price is `crystalGrowerFePerTick`, and the low price is a fifth of it. 0 means it needs no power. The mods that count are in `crystalGrowerPowerMods`; add others your pack has. The generators of Wrights itself do not count. Set `crystalGrowerPrice` to `FULL` or `LOW` to always use that price. A crystal that has begun keeps its progress when the price changes.

A Crystal Grower stores 1,000,000 FE (`crystalGrowerCapacity`) and takes in up to 10,000 FE per tick (`crystalGrowerMaxInput`). **Everything goes through its bottom:** power, ingredients and finished crystals. The other sides are closed to cables, Beam Links, hoppers and pipes. A generator or an Energy Cable right under it gives it power. To use both power and pipes there, put a cable or pipe of another mod that carries both under it, or fill it by hand.

## Cost per action

The configured values are base costs. Parts scale the cost of each block.

| Action | Server setting | Default base FE |
| --- | --- | ---: |
| Place | `energyPlace` | 75 |
| Place a mirrored copy | `energyMirrorPlace` | 100 |
| Swap | `energyExchange` | 150 |
| Dig and keep | `energyMine` | 200 |
| Dig with Fortune I, II and III | `energyFortune` | 500, 600, 700 |
| Dig with Silk Touch | `energySilk` | 800 |
| Void | `energyVoid` | 100 |

Clearing a cell before placing adds the void cost to the placement cost before applying the part multiplier. Swap pays only the swap cost. Digging with Void pays only the void cost. A pickaxe with more than Fortune III costs 100 FE more for each level. Worlds that still had the old defaults for `energyMine` (125) and `energyVoid` (250) get the new ones once.

**Carry** costs `carryEnergy` (500,000 FE by default) for each block lifted, from the port you wear and carried energy items. A port holds 250,000 FE without Energy Upgrades. Carrying and setting down cost nothing.

**Scan pulse** costs `energyScan` (20,000 FE by default) once per pulse. It draws from carried energy items. A scan uses neither the port's per-block limit nor a wright's part multiplier. Mining marked ores and digging access tunnels costs energy per block as usual.

## Mixing parts

A working wright needs four rotors of one tier, a Fabricator Head and a Power Core. The chassis must be at least as high as its highest part. The chassis has no energy multiplier.

| Tier | Rotor draw and core rating | Fabricator draw | Place FE | Dig and keep FE | Void FE |
| --- | ---: | ---: | ---: | ---: | ---: |
| Scout | 115 | 110% | 83 | 220 | 110 |
| Ranger | 130 | 125% | 94 | 250 | 125 |
| Vector | 150 | 140% | 105 | 280 | 140 |
| Tempest | 175 | 160% | 120 | 320 | 160 |
| Apex | 200 | 180% | 135 | 360 | 180 |

The last three columns assume all parts are the same tier. For mixed tiers, multiply the base cost by the rotor draw, divide by the core rating and multiply by the Fabricator Head's percentage. Round up once at the end. A matching core cancels the rotor multiplier, so only the head changes the cost.

For example, a Scout head and four Scout rotors with an Apex core cost 48 FE per ordinary placement at default settings. The calculation is `75 * 115 / 200 * 1.10 = 47.4375`, rounded up to 48 FE.

## If a job stalls

A new job goes to wrights whose port can pay for its blocks. If none can, it waits in the queue and starts by itself when one has power.

When a port cannot pay for the next block, only its own wright goes home, and the others take over its blocks. It goes out again when the port can pay for eight blocks, for all that are left, or is full. When no wright on the job can pay, others that may go and have power take over. If there are none, the job waits. A placed port with wrights and no charge shows amber lamps. Check the launching port, the loaded chunks and the full cost of the next action. A job can resume once a wright can pay the ordinary cost and then stall again if that cell also needs clearing.
