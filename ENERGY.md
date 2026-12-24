# Wrightport energy

Wrights spend Forge Energy (FE) when they work on blocks. Flight itself costs no energy. Creative mode and the Creative Wright Controller bypass block costs. To disable energy costs and generator output, set `energy = false` under `[features]` in `config/wrights-server.toml`. If `<world>/serverconfig/wrights-server.toml` exists, edit that override instead. See the [server guide](SERVER.md).

## Which store pays?

| Launch | Source |
| --- | --- |
| Placed Wrightport | The launching port's own buffer. Connect an FE cable to either half of the tower or fit a generator module. The chunk must be loaded. |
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

Placed ports generate every eight game ticks. Carried or worn personal ports generate every 20 ticks. Solar runs first, then kinetic where available, then fuel. Riding, spectator movement and steps over ten blocks in one tick do not count toward kinetic charging.

Put furnace fuel in the Fuel slot. The generator pauses when the buffer fills or you remove the module. With a lava bucket, the empty bucket stays in the slot.

## Crystal Grower

A Crystal Grower uses 1,000 FE per tick while a crystal grows (`crystalGrowerFePerTick`), 6,000,000 FE for one crystal by default. It stores 1,000,000 FE (`crystalGrowerCapacity`) and takes in up to 10,000 FE per tick (`crystalGrowerMaxInput`). Cables fill it from every side.

It also takes power from a placed Wrightport that touches it and has the same owner. It takes only what the port holds above half. With both generators in the port, 50 FE per tick, one crystal takes 100 minutes.

## Cost per action

The configured values are base costs. Parts scale the cost of each block.

| Action | Server setting | Default base FE |
| --- | --- | ---: |
| Place | `energyPlace` | 75 |
| Place a mirrored copy | `energyMirrorPlace` | 100 |
| Exchange | `energyExchange` | 150 |
| Mine | `energyMine` | 125 |
| Void | `energyVoid` | 250 |

Clearing a cell before placing adds the void cost to the placement cost before applying the part multiplier. Exchange pays only the swap cost. Mining with drops voided pays only the void cost.

**Scan pulse** costs `energyScan` (20,000 FE by default) once per pulse. It draws from carried energy items. A scan uses neither the port's per-block limit nor a wright's part multiplier. Mining marked ores and digging access tunnels costs energy per block as usual.

## Mixing parts

A working wright needs four rotors of one tier, a Fabricator Head and a Power Core. The chassis must be at least as high as its highest part. The chassis has no energy multiplier.

| Tier | Rotor draw and core rating | Fabricator draw | Place FE | Mine FE | Void FE |
| --- | ---: | ---: | ---: | ---: | ---: |
| Scout | 115 | 110% | 83 | 138 | 275 |
| Ranger | 130 | 125% | 94 | 157 | 313 |
| Vector | 150 | 140% | 105 | 175 | 350 |
| Tempest | 175 | 160% | 120 | 200 | 400 |
| Apex | 200 | 180% | 135 | 225 | 450 |

The last three columns assume all parts are the same tier. For mixed tiers, multiply the base cost by the rotor draw, divide by the core rating and multiply by the Fabricator Head's percentage. Round up once at the end. A matching core cancels the rotor multiplier, so only the head changes the cost.

For example, a Scout head and four Scout rotors with an Apex core cost 48 FE per ordinary placement at default settings. The calculation is `75 * 115 / 200 * 1.10 = 47.4375`, rounded up to 48 FE.

## If a job stalls

When a crew cannot pay for its next block, it docks and the job waits. A placed port with wrights and no charge shows amber lamps. Check the launching port, the loaded chunks and the full cost of the next action. A job can resume once a wright can pay the ordinary cost and then stall again if that cell also needs clearing.
