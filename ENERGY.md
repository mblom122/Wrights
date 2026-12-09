# Wrightport energy

Wrights spend Forge Energy from the port that launched them. The flying wright does not carry a battery. One block is one charge, taken after the block is legal to build and before the world changes. If the block does not stay, the charge is returned.

Creative mode does not pay, and neither does a player who carries a Creative Wright Controller. Set `energy` to false in the server config and every action is free.

## Who pays

| Launch | Where the energy comes from |
| --- | --- |
| Placed wrightport | That block's buffer. Cables can fill it. |
| Personal wrightport | That item's own Forge Energy buffer first (inventory or Curios), then other energy items the player carries. |

A wright from a placed port never falls back to the player's batteries. If that port's chunk is not loaded, the action simply cannot be paid.

A placed port holds **1,000,000 FE** and accepts or emits **10,000 FE** per transfer. Placing one starts it empty. Cables or a battery have to fill it. After that, the saved amount is what it has.

The personal wrightport item exposes a Forge Energy buffer of its own, sized by its tier, so energy cubes, cables that charge items, and wireless pads that talk FE can fill it in the inventory or Curios slot. Mekanism's chargepad only powers one inventory item per tick and only then tries Curios, so while you stand on a pad Wrights also moves FE from your other batteries into any personal wrightport you hold or wear.

A personal wright can pull at most **10,000 FE** for one block, and only if the items together hold the whole cost. A shortfall does not leave a partial drain.

## Personal wrightport tiers

The size of the personal wrightport's buffer comes from its tier. A newly crafted one is Mk I. An upgrade kit, right-clicked onto the wrightport in the inventory, raises it one tier and keeps the charge it has.

| Tier | Buffer | Bays | Module slots | Config |
| --- | --- | --- | --- | --- |
| Mk I | 250,000 FE | 4 | 1 | `personalEnergyMk1`, `personalBaysMk1`, `personalModulesMk1` |
| Mk II | 500,000 FE | 6 | 2 | `personalEnergyMk2`, `personalBaysMk2`, `personalModulesMk2` |
| Mk III | 1,000,000 FE | 10 | 3 | `personalEnergyMk3`, `personalBaysMk3`, `personalModulesMk3` |

A personal wrightport made before tiers existed has no tier written on it and counts as Mk III. If the server lowers a buffer size, a wrightport that holds more is read as full and keeps no extra.

## Generator modules

A personal wrightport takes generator modules in the Modules panel of its hangar, one of each kind, as many as its tier has slots. They fill that wrightport's own buffer. Placed wrightports take none.

| Module | Config | Default | Makes energy when |
| --- | --- | --- | --- |
| Solar Module | `solarEnergyPerTick` | 10 | It is day, the dimension has a sky, and the player's head is under open sky. Rain halves it. |
| Fuel Generator Module | `fuelEnergyPerTick` | 40 | Fuel is burning. One coal burns for 1,600 ticks, so it makes 64,000 FE. |
| Kinetic Charger Module | `kineticEnergyPerBlock` | 25 | The player moves on foot, in water, or in the air. Paid per whole block. |

- Modules only run while the wrightport is in the player's inventory, hands, or Curios slot. One in a chest or on the ground makes nothing.
- They run once a second, so the charge steps up in one-second amounts. Solar runs first, then kinetic, then fuel, so fuel only covers what the free sources did not.
- Each wrightport runs on its own modules. Two wrightports with a Solar Module each both charge.
- The Fuel Generator burns anything a furnace burns, from the Fuel slot in the hangar. The next item is lit only while the buffer has room, and a burning item pauses when the buffer is full, so nothing is wasted. A lava bucket leaves its bucket in the slot.
- Taking the Fuel Generator Module out pauses the fire. What is left of the burning item is kept on the wrightport.
- The kinetic charger ignores riding, spectator mode, and any step longer than 10 blocks in one tick, which is a teleport.
- With `energy` set to false, no module makes anything and no fuel is burned.

## Cost per block

Defaults. All of these are server config.

| Action | Config | Default |
| --- | --- | --- |
| Place | `energyPlace` | 75 |
| Mirrored place | `energyMirrorPlace` | 100 |
| Exchange | `energyExchange` | 150 |
| Mine | `energyMine` | 125 |
| Void | `energyVoid` | 250 |

How they combine:

- A normal place is 75. Clearing a block first, then placing, is 75 + 250.
- A mirrored place is 100, plus 250 when that cell is cleared first.
- Exchange is 150 for the swap. The void cost is not added on top.
- Mining is 125. Mining with void drops is 250, and the mine cost is not added on top. Mirror mining, Quarry, Dig with me, and Find ores all pay this.

The buffer is charged for the whole block at once. It does not take a partial payment.

## Scan pulse

The Scanning Module on the controller charges once per pulse, not per block.

| Action | Config | Default |
| --- | --- | --- |
| Scan pulse | `energyScan` | 20,000 |

- The pulse is paid by the energy items the player carries, in the inventory and then in Curios. A personal wrightport counts, and so does any other Forge Energy battery. A placed wrightport never pays for a scan.
- It is all or nothing. If the items together hold less than the cost, nothing is taken and no scan is sent.
- The `personalEnergyRate` limit does not apply, since that limit is per block.
- Wright parts do not change it. No wright flies for a scan.
- Mining the marked ores afterwards costs the normal mine or void cost per block, and so does each block of a tunnel.

## Parts change the cost

The costs above are for a wright with no parts fitted. Each wright scales them by its own parts:

| Tier | Rotor draw | Fabricator draw |
| --- | --- | --- |
| Basic | 100% | 100% |
| Scout | 115% | 110% |
| Ranger | 130% | 125% |
| Vector | 150% | 140% |
| Tempest | 175% | 160% |
| Apex | 200% | 180% |

- A faster rotor draws more. A Power Core divides by the rotor draw of its own tier, so a core of the same tier as the rotor cancels the rotor's extra draw. A higher core makes the wright cheaper, down to half. A lower one makes it dearer, up to double.
- A stronger Fabricator Head draws more for every action, and no core covers that. A wright that does more per tick always pays more per block.
- The result is rounded up, so a block never becomes free.

With the same tier in every slot, the defaults come to:

| Tier | Place | Mine | Void |
| --- | --- | --- | --- |
| Basic | 75 | 125 | 250 |
| Scout | 83 | 138 | 275 |
| Ranger | 94 | 157 | 313 |
| Vector | 105 | 175 | 350 |
| Tempest | 120 | 200 | 400 |
| Apex | 135 | 225 | 450 |

The cheapest loadout is a Basic rotor and fabricator on an Apex core, at 50%. The dearest is an Apex rotor and fabricator on a Basic core, at 360%.

## When the buffer runs out

If the next block cannot be paid, the crew docks and the job stays queued. The ghost stays. The job shows **Stalled · no energy**.

Work resumes when some port on that crew, or the player's batteries for a personal wright, can pay one block of that job's place, mirror, exchange, or mine cost. A void surcharge is checked on the block itself, so a buffer that can pay a plain place may still stall again on a cell that must be cleared first.

While a placed port is empty and still has wrights stored, its corner lamps turn amber. Red, yellow, and green keep their usual meaning once the buffer has energy again: empty crew, everyone out, or someone home.

Unloaded chunks still pause the build the way they did before. No energy is spent on a cell the server cannot touch.

## Config keys

All live in the Wrights server config.

| Key | Default | Meaning |
| --- | --- | --- |
| `energy` | true | Turn the whole cost system on or off |
| `portEnergy` | 1000000 | Placed-port buffer size |
| `portEnergyTransfer` | 10000 | What cables can move into or out of that buffer per transfer |
| `personalEnergyRate` | 10000 | Most FE one personal-port block may pull from items |
| `energyPlace` | 75 | Place one block |
| `energyMirrorPlace` | 100 | Place one mirrored copy |
| `energyExchange` | 150 | Exchange one block |
| `energyMine` | 125 | Mine one block |
| `energyVoid` | 250 | Void one block, or the extra cost of clearing before a place |
| `energyScan` | 20000 | One scan pulse from the Scanning Module |
| `personalEnergyMk1` | 250000 | Buffer of a Mk I personal wrightport |
| `personalEnergyMk2` | 500000 | Buffer of a Mk II personal wrightport |
| `personalEnergyMk3` | 1000000 | Buffer of a Mk III personal wrightport |
| `solarEnergyPerTick` | 10 | Solar Module, per tick in daylight under open sky |
| `fuelEnergyPerTick` | 40 | Fuel Generator Module, per burning tick |
| `kineticEnergyPerBlock` | 25 | Kinetic Charger Module, per block moved |

## Later

This is the buffer, the per-block costs, the part scaling, the stall, the personal wrightport tiers, and the generator modules. Tiers and modules for placed wrightports, a distance surcharge, an NBT surcharge, and Silk Touch or Fortune multipliers are not part of this version.
