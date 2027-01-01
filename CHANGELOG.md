# Changelog

## 1.1.0 (unreleased)

### Recipes

- Scout, Ranger and Vector Wrights no longer need anything from the Nether. A Scout Power Core takes 2 Amethyst Shards instead of Glowstone Dust, a Ranger Power Core takes 4 Redstone, and a Vector Power Core takes 2 Amethyst Shards.
- The Basic Assembler takes 6 Copper Ingots, 2 Iron Ingots and 1 Redstone. It no longer needs a Crafting Table.
- The Wrightport takes 6 Iron Ingots, 2 Copper Ingots and 1 Amethyst Shard.
- The Scout Solar Panel and the Solar Module take an Amethyst Shard instead of a Daylight Detector, which needed Nether Quartz.
- The Supply Chest takes 1 Redstone instead of an Emerald.

### Building in Survival

- Blocks can no longer be duplicated by building them. A double slab now costs two slabs, and candles, sea pickles, pink petals and snow layers cost as many as the block holds. The material list, swaps, undo and refunds count the same way. Blocks from other mods that hold several of an item, such as Copycats+ boards, follow what they drop.
- Copied crops are planted young. Cauldrons, composters, respawn anchors and beehives are placed empty. Creative building still copies them exactly.
- Undo leaves a block standing if somebody added to it or took from it, such as another slab or candle.
- Swapping a block leaves torches, levers, signs and redstone on it in place when the new block can hold them. What it cannot hold comes back with the old block, or is thrown away with it when Void is on.
- If another mod refuses the new block, a swap changes nothing. The old block, everything on it and its experience stay as they were.
- Every skin on a copied Copycats+ block with several parts, such as a slab, byte or board, now costs its item. Breaking the copy gives the items back.

### Digital storage

- Applied Energistics 2 no longer crafts the same order twice when two players need it, or when you link another block of the same network while it is planning.
- If you link another network before a craft has started, the first network drops the order. A craft that has started is finished.

### JEI

- Wrights now have recipe pages. Look up a Scout, Ranger, Vector, Tempest or Apex to see the parts it takes, on the tab of each assembler that can build it.
- Wrights, and parts that only an assembler makes, now open on the assembler's tab instead of an information page. The Basic Assembler comes first.

### Controller

- Hold Shift with the controller to see which finished build is next and how many you can undo. Tap Z once per build. You can change the shortcut in Controls.
- Undo now leaves a block another player rebuilt in the same spot, even when they used the same material. Only the original blocks you undo are refunded.
- If the only Wrights that can take a job are flying home, you are told that they are on their way home instead of that none are available.

### Visual guide

- Follow the gold rings in captured game menus. The view on the right enlarges the target. In **Try it**, click either ring to advance.
- Learn how to place a lab, insert samples and start Shape research. Use the controller settings to preview and build a 5 × 3 wall. Check the actual slots on assemblers, generators and chests.

- Open **Learn** and choose **Watch setup** to try a short animation for any of the six lessons. Watching leaves your world and lesson progress unchanged.
- Open **Learn → Guide → Visual guide** to search 166 three-step examples or browse the mod's items. Each of the 81 items opens its own example with a picture and a short tip.
- Try individual shapes and swaps, ore lenses, deliveries, Tidy, port travel and research queues. Explore each tier of Wright parts, samples, solar panels and stack upgrades.
- Filter setups by topic or search for a material, machine or action. Use S or the speed button to slow down or speed up a demonstration.
- Explore amethyst harvesting, wireless power, ore surveys, standing orders, tunneling, stairs, hollow domes and Silk Touch.
- Click a model or step, drag the progress bar, or use the arrow keys to move around. Space pauses and resumes. Replay starts over.
- Drag a 3D setup to turn it. Scroll to zoom and press R to reset the view. Choose **Try it** to start each step yourself by selecting the highlighted station.
- Follow Wrights as they carry crops, feed a furnace and place blocks. In **Try it**, explore how fuel and cables affect machines. Building guides use Replay and show the same stair spacing as the controller.
- These local simulations shorten production times. They use no items or power from your world.

## 1.0.0

This release covers all changes since 0.3.0, including work previously listed under 0.3.1. See the [release notes](https://github.com/mblom122/Wrights/releases/tag/1.0.0) for the final controls, requirements and upgrade steps.

### Release fixes

- Save energy changes immediately when generators transfer power or machines receive it, including the Research Lab and Crystal Grower.
- Prevent large inventories from wrapping to negative totals. Refuse chest sorts that cannot fit the original items and preserve every stack when a sort fails.
- Keep client-side storage GameTest classes out of the distributed jar.

### Development history

The entries below record changes during development. Later revisions supersede earlier controls, research requirements and network versions. Install the same 1.0.0 jar on every client and server.

- **Lists you pick an item from show what you have the most of first**, then by name: filters, route and rule items, the Tidy page, the Storage page while you pick for a chest, and the block picker. What you have is what you carry, what lies in your chests and your digital storage. With a search word, the item with just that name stays first. The list holds still while you look at it.
- **Wrights fetch right away, or wait for the amount you choose.** A furnace that is emptied no longer waits for 8 ingots. Rules that take things out, Empty it and Run machine, now have a choice: **Right away**, as soon as anything is there, or **Wait for** a number you set or a full stack. Right away is the usual, also for the rules you have.
  - With Empty it, each item in the list may wait for a number of its own.
  - What is left over does not lie there for ever. When nothing new has come for 1 minute, it is fetched too.
  - Only one wright comes for a few items. More come when there is more than one can carry.
  - What is put in starts with a full stack, and the page shows how many that is: 64, 16 or 1.
- **The items of a rule are a list.** Each line has a picture, the name, its numbers with - and +, and a cross to take it off. The list is sorted by name. Drop an item anywhere on it. Only a Storage chest keeps an order of your own.
- **Everything or My picks.** Rules that take things out have a switch over the list. Your picks and their numbers are remembered while Everything is on. You can say what is never taken, and how many of each kind stay. A rule without items takes everything, as before.
  - A whole chest with Empty it or Supply has the same list now.
  - Coal and other dark items can be seen in all lists and on the signs.
  - The search field for items is ready to type in at once.
  - The button for a whole group of items, such as all ingots, is called "Add a group" on every page.
- **The signs over your blocks show what each rule is about.** A picture of the first item in its list, or a star for everything. On a furnace with several rules you see the picture of each, also when there is room for one short line only.
  - Network version 45: the server and every player need this version. Nothing in your world has to be set up again.
- **Tags on blocks are now called rules, and each rule stands by itself.** A furnace shows its rules as a list: 1, 2, 3 and so on. Click one, and you see only its sides and its items. Nothing in your world has to be set up again.
  - "+ New rule" adds an empty rule and asks what it should do. It starts on a side that suits it and has no rule yet: ore at the top, coal at a side, and what comes out at the bottom.
  - The types have clearer names, with one line on each button and an example when you point at it: **Empty it** (was Dump), **Keep filled** (was Request), **Supply**, **Storage** and **Run machine** (was Machine). The same names stand in the Shift menu, over the chests, under Logistics and in the help. The Dump Chest and the Request Chest are still called that.
  - Run machine is the first choice for a furnace: click it, click your raw iron, and wrights do the rest. It needs the research Machine Feeding, and the page says so.
  - The page warns when something cannot go in at the side you chose, and says which sides take it.
  - The words over the slots say what they are for. Run machine shows which of its two lists a click adds to. Coal and other dark items can be seen in their slots.
  - In Storage mode the names of the types stand on a dark strip, and the lines tell which items the rule on that side has. The same words no longer float over the block you look at.
  - "Changed to …" by the hotbar no longer runs under the slot of your other hand, and the type buttons of a furnace on the Storage page have room for their words.
  - The research Chest Tags is now called Chest Rules. What you have researched stays. The lines of a filter are no longer called rules.
- **The scroll wheel is free again in Storage mode.** It goes along your hotbar as usual. Hold Shift and scroll to change the type of rule.
- **You see your wrights tidy.** Tidy now, Auto tidy, Auto fill and another item for a slot are now done by a wright. It leaves the Wrightport you wear, or else a placed one near you, flies to your storage, and comes back to you with what was missing.
  - You need a wright for it, in a port you wear or in a placed one nearby. It must be free, and may Carry on the Crew page. It takes no power.
  - It takes and hands over things in front of you, where you see it, and never through a wall.
  - A wright carries as much as its Fabricator lets it, and goes again until all is done. A click sends as many wrights as there is work for. Auto tidy and Auto fill send one at a time, and never one that a job waits for.
  - The Tidy page shows what is on its way, and says so when it waits for a free wright.
  - Nothing is lost when you leave, die, go to another dimension or take the port off on the way.
  - Network version 45: the server and every player need this version.
- **A Tidy button in your inventory.** It opens the Tidy page straight away while you wear or carry a Personal Wrightport. You can turn it off in Settings, under Screen.
- **A wright you put in close by is just there.** No portal and no flight when you stand at the Wrightport or use your Personal Wrightport. Wrights still fly in when you do it from far away. Wrights that come out of a chest or digital storage always fly in.
- **Pick any item for a slot on the Tidy page.** Set an empty slot to Keep, or press **Keep another item**, and a list opens under the slots: what you carry, or all items with an empty search field. You can also drag an item from JEI onto a slot. Your own items are not used up.
  - A search shows the item with just that name first: "glass" gives Glass before all the coloured ones.
  - What lies in the slot goes to your storage, and the new item is fetched at once. If the storage has no room, it stays there and the page says why.
- **Auto tidy and Auto fill instead of Tidy by itself.** Auto tidy sends away what should not be there. Auto fill fills your Keep slots. Use one or both. If you had Tidy by itself on, both are on now.
  - It no longer looks as if nothing happens. When your storage had none of an item, it did not look again for half a minute, also when you had just put some in. Now it looks again when you close a chest, and every five seconds.
  - Auto fill also fills up the stack in your hand while you build. It never takes anything out of your hand.
  - Network version 44: the server and every player need this version.
- **An Edit button for every routine.** Routes, harvests and ore orders each have one in their list. It opens the routine as it is set now, with Save and Cancel. Cancel changes nothing. A routine you save keeps its place, and a paused one stays paused.
- **All sides means that every side is tried.** The top is tried first, then the four sides, and the bottom last. What the first side has no room for goes to the next. A route with iron ore to all sides of a furnace now works. Only when no side takes the item does it say so.
- **The game says where dug blocks and crystals go.** Without a bound chest they go to your storage first, and else to your inventory. It said only inventory before.
- **Info is straight in the Shift menu.** It is in the first row, where the group "Wrights" was. That group is gone.
- **Jobs is no longer in the Shift menu.** There was nothing to do with it there. Press B and open Jobs as before. Look at a job with Info to see how far it is.
- **The page of a block says what to do now.** A click on an item you have just added no longer unpicks it.
- **A new screen for the rules of a block.** Hold the Controller and press Shift + right-click on a chest or a machine.
  - A machine is shown folded out, with its six sides. Click a side to use it. Each side says what goes in or out.
  - Say which items a rule is about: click or drag them in your inventory, drag them from JEI, search in all items, or choose a group such as all planks. Your own items are not used up.
  - Set how many of each. A Keep filled or Run machine rule fills up to that number. An Empty it or Supply rule for a side leaves that many behind.
  - One sentence says what the rule does, such as "Keeps 32 Coal in the top side."
- **Routes with several blocks and with sides.** A route in Logistics can take from up to 8 blocks and bring to up to 8, and for a machine you choose which sides it uses. Choose them on the page, or in the world with a right-click on each block and side. Your old routes work as before. Network version 41: the server and every player need this version.
- **The click does what the line says in Storage mode.** With the Controller over a chest, a right-click opens it when the line says so, and over a machine that has the rule it opens the settings. The left-click line now says "remove the rule", or "take this side off rule 1" when the rule has more sides.

### Dedicated servers and multiplayer

- After a server crash, a job no longer says that it is finished while blocks are missing. The parts of the world that your wrights have changed are now saved together with the job. Before, Minecraft could leave them out of a save when it had saved them less than ten seconds ago.
- Saving the world no longer makes the server stand still when there are many or large jobs and blueprints. Most of that work is now done beside the game.
- Closing a world right after a far trip no longer hangs at "Saving worlds". Minecraft itself can wait forever there for a chunk that is not finished, also without mods. Turn it off with `helpClosing` in the server config.
- Nearby Wrightport searches stay in loaded chunks. The port list updates when a chunk loads or a port changes. Nearby ports share the same crew status check each tick.
- Building jobs wait for their owner to reconnect. Returning drones keep their owner when a port is full, replaced or missing. Ports in another dimension at the same coordinates remain separate.
- Closing a hangar, moving away or changing dimensions during docking no longer opens a stale menu. Disconnecting clears unsubmitted crafting plans.
- Blueprint editor changes stay private until saved. Cancelling leaves other players' changes intact. A stale editor cannot overwrite a newer save or bring back a deleted blueprint.
- Server previews respect a zero or very small block limit. Large previews have a 90,000-cell network ceiling. Holograms, jobs, ore marks and wright locations support long dimension IDs.
- The new `serverBundle` task packages one Wrights JAR and a [dedicated server guide](SERVER.md). Install Curios separately.

### Changes

- **Wormholes are now research.** Until you have them, wrights rise out of a Wrightport and fly the whole way there and back, over hills and houses.
  - **Wormhole** (Vector age, needs the Vector Rotor Assembly) takes wrights of every tier from one of your Wrightports to another by portal, on the way to work, home and between chests. A wright goes in at the nearest port and comes out at the port nearest to where it is going, only when that is clearly quicker than flying. With one port it flies. **In worlds you already have, your wrights fly until you research it.** Wrights that are in a portal when you update come out as they should.
  - **Apex Wormhole** (Apex age) is the last upgrade for wrights. It needs Wormhole, all four Apex parts and Apex Head Boost at 3/11. An Apex then opens portals wherever it is: from its port to its work and home, between places of work, to chests and to its next job.
  - The Personal Wrightport you wear counts as one of your ports. The small portal is behind you, moves with you and is never in front of your eyes.
  - The time in the portals is about a second however far it is. An Apex with **Apex Wormhole** is at work in half a second and home in under one, and a little later with the Personal Wrightport. It costs the same power as flying.
  - Wrights no longer open a portal at a chest or a place of work, also not on the way from their port and home. Only an Apex with **Apex Wormhole** does that.
  - Network version 43: the server and every player need this version.
  - An Apex uses its own portals for ways longer than 28 blocks. On shorter ones flying is as quick or quicker. Change it with `apexWormholeBlocks` in the server config.
- **Tidy your inventory with the Personal Wrightport.** Press **Tidy** in its window to keep your inventory, your hotbar or both in order together with your storage.
  - Each slot is Free, Locked or Keep. Things in a Free slot go to your storage. A Locked slot is never touched. A Keep slot holds the amount of one item that you choose: too many are sent away, and missing ones are fetched.
  - Press **Tidy now**, or turn on **Auto tidy**, **Auto fill** or both. They are off until you turn them on, and wait while you have a window open.
  - Your hotbar and slots with tools start locked. Armor, the off hand, the item in your hand, your ports and your controller are never sent away.
  - It works with your bound chest, your chests with a rule and their filters, and your digital storage. It uses no energy.
  - It also uses the chests of your placed Wrightports nearby, both to put things away and to fetch what a Keep slot needs. A Wrightport counts when you stand in its area, or in the area of one it works with. What you picked as its storage still holds, and chests of other players are never used.
  - The chest that fits an item best comes first, then the nearest to you. Dump, Request and Machine chests at your Wrightports are never emptied, and Supply chests are used last.
  - Press **Storage** on the page to see which chests and Wrightports are used. After **Tidy now** you see where things went and why something stayed. Click a chest or a Wrightport to see it in the world.
  - Network version 42: the server and every player need this version.
- In JEI, every Wrights item and block now has an information page that says what it is for, the chests too.
- The Scanning Module no longer stands alone at the end of JEI's list. It is now in the creative tab beside the other modules, and the Stack Upgrades stand beside the chests.
- Where a wright is shown, its tier number now stands with the name, such as "Scout, Tier 1".
- **The Crystal Generator has a slot for the Overdrive Core.** Put the core in and take it out in its window. Right-clicking the generator with a core still works, and a generator that already has one shows it in the slot. When the core goes in or out, the fuel that burns has just as long left as before.
- **Charge your items in every generator.** The Coal Generator, the Crystal Generator and all Solar Panels have a charging slot with a power sign. It charges a Personal Wrightport, a Wrightport and things from other mods that take Forge Energy, up to 10,000 FE per tick (`generatorChargePerTick`). Shift-click sends such an item straight there. Hoppers and pipes leave it alone.
- **Solar Panels have a window.** Right-click one to see what it makes, what it holds, and to charge an item.
- **Beam Links: the first click is from, the second is to.** Power goes over a beam only from the link you click first to the one you click second, whether they send or receive. The two in the other order turn the beam round, and the same two clicks part them. The line over the hotbar says so while you join them.
  - A Receive link can beam on to a Send link: what its own machine has no room for is added to what that Send link takes itself, so its receivers get more. Any number of beams can meet in one link.
  - **In a row, the first machine is filled first, whichever kind its link is.** Before, a Send link in the middle of a row gave its machine nothing, and took power out of a Wrightport. Now it fills its own machine or Wrightport first and sends the rest on, as a Receive link does. A Send link at the start of a row still takes power out. **If you have a Send link on a Wrightport to take power out of it, and another link beams to that link, it now fills the port instead.**
  - A Receive link on a cable fills all machines on that cable before anything goes on. Before, a machine that was full could make it send on too much.
  - Jade shows how much of the power goes into a link's own block. A Wrightport takes 10,000 FE per tick, so with a strong beam the next ones in the row fill at the same time.
  - A beam with no power in it shows small, dim lights that creep the way the power would go, so you always see its direction.
  - All links now share in the same way: the link's own machine first, and the rest evenly over the beams from it. A click that would let power go round in a ring is refused.
  - Beams that stand already keep their direction. **Before, power could also go backwards over the beam of a Send link.** A beam that could only be used that way is turned round by itself. If something gets no power after the update, look which way the small lights go. Network version 41: the server and every player need this version.
- **Put fuel in a Crystal Generator with a right-click.** Hold Amethyst Shards, Amethyst Blocks or Resonance Crystals and right-click it. As many as there is room for go in. If there is no room, or you hold something else, its window opens as before.
- **You can see an Overdrive Core in the Crystal Generator.** Four gold capsules sit in its claws and a gold halo turns over the ring. While it burns, light winds up round the crystal into the halo, lightning jumps from the capsules, and waves of light spread out.
- **A new top on the Crystal Generator.** The power input on top is light blue like the others, and the arms below now hold the plate. The four spikes are gone.
- **A new look for the Resonance Cable.** Black and gold, with a crystal in every joint and light on all four sides that goes from violet to light blue. While power goes through it, white light runs along it.
- **Pick which wright goes in.** Click the + of a free place in a Wrightport or Personal Wrightport to see your wrights, the highest tier first, with where they are and how many. Click one to put it in. It keeps its name, parts and modules. "Add several" opens the window for more than one. Network version 41: the server and every player need this version.
- **Resume all** has a button of its own on the Jobs page, beside Pause all. It resumes every paused job and says how many.
- **Wrights work in clearer steps.** A Scout now does one block per tick, down from 3. A Ranger does 4 (was 7), a Vector 8 (was 11) and a Tempest 13 (was 15). An Apex still does 19. It counts for building, digging, swapping and undoing, and digging a block still takes as long as before.
- **Head Boost: research that lets your wrights do more blocks at a time.** Each tier now starts lower and grows with research: Scout 1, then 2. Ranger 2, 3, 4. Vector 4, 6, 8. Tempest 7, 10, 13. Apex 13, 15, 17, 19, and then one block more for each level up to 27. The wrights you already have follow your research. Their tooltips show the number you have now.
  - **One project for each tier, with levels.** It shows how many you have, such as 3/11 for Apex. Research it again for the next level, or put several levels in the queue.
  - **An Apex can learn to reach a full cube of 3 x 3 x 3 blocks**, 27 in all, when it builds, digs, swaps and undoes. Until now it could not reach the eight corners of that cube. Each level from 4 to 11 lets it take one more corner from every place it works, the one that saves it the most trips, so it needs fewer places and gets done sooner.
- **Stronger Beams and Stronger Overdrive are projects with two levels.** They were Beam Links II and III, and Resonance Overdrive II and III. Resonance Overdrive I is now called Resonance Overdrive. What they give and cost is the same.
  - Everything you have researched, begun or put in the queue is kept, for these and for Head Boost. The old names still work in `/wrights research`.
  - Network version 42: the server and every player need this version.
- **No names lie half under a button on the research map any more**, at the Research Lab and on the Research page. A name that a button or the open card would cover is left out until you move the map. The card tells all about every project, also when it shows what the project costs in power. Until now long texts, such as the one for Wormhole, could lose their last line there.
- **A Scout does one block, then the next.** It rests a fifth of a second between blocks, so you see each one by itself. Before, it did 20 blocks a second and it looked like two or three at once. Flowers and sand on top of a block now go before the block under them.
- **Better wrights build much faster.** Wrights now pick the place where they reach the most blocks also when they build and undo, as they already did when digging. Before, an Apex placed only about four blocks from each place and was no faster than a Vector.
- **The light of Tempest and Apex wrights ends on top of the block they hold.** Before, it went through the block to its bottom. It fits slabs, carpets and other low blocks too.
- **Middle-click on a copy opens the blueprint editor.** You can name the copy, turn it, change its layers and blocks and choose what is placed before you save it. Save and Cancel both take you back to placing it. The small window with only a name is gone.
- **Right-click and left-click have a line each** in the help over the hotbar for Harvest with two corners, Copy and the other tools. With both corners set, Harvest says that another right-click confirms the area.
- **Right-click with a Personal Wrightport in your hand to wear it.** If you wear another one, they swap places. Shift + right-click opens it. A short help text over the hotbar says so while you hold it. While wrights from the port you wear are out, it stays on and says why.
- **A small panel for the Personal Wrightport you wear** shows its power, how many wrights it has and has room for, how many are out, the Fusion Core and the job they are on. Turn it off or pick another corner under Settings > Screen.
- **The Fusion Core starts at 50,000 FE** instead of a full port. It then keeps running, also when the port is empty.
- **Go back to the tools you used last.** Hold Shift with the controller and middle-click: the first click marks the tool you had before this one, and each click after that goes one further back. Let go of Shift to switch to the marked one, or left-click it to open its quick settings at once. The row says **Last used** at the top. The four last ones are listed in the Shift menu, and the row shows which comes next. The tool you end on goes first in the list, so the same few can be switched between for as long as you like. A tool you only scroll past does not count, and Shift by itself never switches. The click follows your Pick Block key, and you can give it a key of its own under Controls.
- **Shift + B opens your Personal Wrightport**, worn or carried. Change the key under Controls.
- **The controller can stay on the hotbar.** Choosing a tool, Link, a chest to bind and the ore map in the menu now work with the controller in any hotbar slot or in the off hand, not only in the main hand. A tool you choose puts the controller in your hand. Clicks in the world still need it there.
- **What you opened in the Shift menu is bigger.** The group and the tool above the row you are in stand out by their size too, not only by their colour.
- **A held Wrightport shows its connections in the air too.** You no longer have to aim at a block. A line, also through blocks, goes to the closest port in range to the north, east, south and west.
- **A port tells you about a job its wrights could take.** When a job near it waits only because no wright there is set to that kind of work, its screen says so in yellow. Click it to change the work. Nothing changes by itself. Network version 39: the server and every player need this version.
- **A house button on every menu page** takes you back to the front page.
- **Remember last page** in the settings now goes to the very page you closed, also one inside another, and Back still goes the normal way. When that page is gone, such as a job that is over, the one before it opens. **It is now on for everyone**, also if you had it off before, and it works after you die, leave the world or close the game too. You can turn it off under Settings > Screen. E now closes the menu too.
- **One click opens the quick settings in the Shift menu.** After you scrolled to another tool or shape you had to click twice. Quick clicks are no longer lost either, and a click or scroll right as you press Shift belongs to the menu. Before, Shift and middle-click at once could change the material of your shape.
- **Link has its own place in the Shift menu**, after Routines. It was under Wrights before.
- **The controller remembers Storage.** It comes back with the same rule picked after another hotbar slot, and after you leave the world. Before, it came back with the tool you had before Storage, or jumped back to Build by itself when you had just passed a shape.
- **Scroll to another rule anywhere.** With Storage in hand the wheel picks a rule also when you look at the sky or the ground, not only at a chest. Hold Shift to scroll in the Shift menu, and use the number keys for the hotbar.
- **Several rules on one block.** A furnace, or another block with different sides, can have up to 8 rules, also of the same type. Each has its own sides and its own items.
  - Hold the Controller, pick Storage and a rule, and right-click a side. Right-click another side to add it to the rule. Left-click a side to take it away. The last one removes the rule. Nothing is broken.
  - The sides a rule uses light up in its colour while you hold the tool, and two lines say what right-click and left-click will do.
  - Shift + right-click opens the settings, with a list of the block's rules, "+ New rule", and a button for each side.
  - Example: one Keep filled rule puts ore in the top of a furnace, one puts coal in a side, and an Empty it rule carries the iron from the bottom to your storage. It works the same with machines from other mods.
  - Chests still have one rule for the whole chest. What you set up before works as it did.
  - Network version 40: the server and every player need this version.
- The game's short messages, such as "New rule 1: Keep filled (top)", no longer stand on the row of rules or in the Shift menu. They stand over the row, and beside the title of the menu.
- Help text you have moved low on the screen yourself no longer covers the hearts and the hotbar when it has many lines.
- **The wheel no longer scrolls rules on a Dump Chest or another special chest.** Its rule is built in, so only that rule is shown.
- **Open a port from the menu.** Pick a port under Ports, in the list or on the map, and press **Open this port**. Its whole screen opens, also for the Personal Wrightport you carry. The button is grey, and says why, when the port is too far away or in another dimension. The screen closes when the port is broken or you go too far away.
- **Link in the main menu.** The last button at the bottom of the B menu closes the menu and sets the controller to Link. It stays there, so you can link several things in a row.
- **Stats of a wright.** Click a wright under Wrights to see its speed, work, reach, bag, energy, modules, home and job.
- **The right wrights go on with a paused job.** When its own wrights are busy or gone, the ones you chose go first, and then the best ones. Before, it could be any wright.
- **You can have 200 jobs at once, up from 50.** It is one limit for everything: builds, shapes, copies, digging, ore jobs and harvests.
  - **Worlds and servers from before keep 50** until you change `maxJobs` in `config/wrights-server.toml`, or in the world's own `serverconfig` folder.
  - Many jobs now cost a server far less time. Waiting jobs no longer slow each other down, and wrights find the next block to dig faster.
  - With more than 25 waiting jobs it can take up to a second before the next one starts. The first in the queue still goes first.
- **Storage has its own place in the menu.** It is a sixth pad on the front page and a group of its own in the Shift menu, before Routines. The front page shows how many chests you have and whether something is wrong.
  - **Chests** lists your chests with a rule. Click one to change its rule, filter, priority, name, picture and label colour, to show it in the world, or to remove its rule. "+ Add a chest" gives you the tool for a new one.
  - **Items** shows everything in the chests together with what your digital storage holds. You can search it and turn pages. The digital storage is read once each time you open the list.
  - **Problems** collects what is wrong: chests that wait, items no chest takes, items that wait at a port, and a digital storage your wrights cannot reach. Click a line to see the chest in the world for five seconds, or press Set up to go to it.
  - **Your digital storage has one switch.** Carrying between your chests and the digital storage is now on or off for all your ports at once, with one priority, and a new port starts the same way. If it was on at one of your ports, it is on for your next ones too. Which storage each port uses is still ticked in the Wright Hangar.
  - A line in a filter can now keep out a whole item tag with one click.
  - The tab Storage under Routines is now called **Logistics**. It shows what your wrights carry by themselves, one line for each rule: Empty it, Keep filled and Run machine.
    - **Pause any of the three, and choose who does it.** It holds for all ports that share chests. A wright that already carries finishes its trip. A chest that waits because of this says so.
    - **Your own routes.** A route carries what you choose from one chest with a rule to another, up to 32 for each network of ports. Keep a number there, move all, start when the chest is over half full, or leave a number behind. Choose items, item tags or everything, who flies it, and how many at a time.
    - The list shows how each route is doing, and why when it cannot run. Show outlines both chests in the world. Pause, delete, or click a route to change it.
    - Keep filled comes first, then your routes from the top, then Empty it and Run machine. A route follows the filters of the chests, and two routes never carry the same item in a circle.
    - Network version 36 for this: the server and every player need this version.
  - You can no longer change a chest from the page if you may not use blocks where it stands, for example under spawn protection. You can still remove your own rule.
  - Network version 34: the server and every player need this version.
- **Tick which storage a Wrightport uses.** A new button beside the wright in the Wright Hangar opens three ticks: **Chosen chest**, **Storage network** and **Digital storage**. Tick any of them, or none. It holds for all the port does: digging, harvests, builds, undo, ore orders, modules and carrying between chests.
  - All three are ticked from the start. **A port with a bound chest uses only that chest**, also in worlds from before, until you tick more. Then what you tick stays, also when you bind another chest. If you unbind the only chest a port uses, all three are ticked again.
  - The storage network is every chest with a rule at the port and at the ports it works with. The digital storage is your linked Applied Energistics 2 or Refined Storage network. Link it once, and all your ports can use it, but no other player's port can.
  - Only what is ticked is used. With both the storage network and digital storage ticked, what finds no room goes to your inventory. Otherwise the wrights wait.
  - When nothing that is ticked can be used, the job waits and says why: the chest is gone, full or shut, there is no Storage or Supply Chest, no digital storage is linked, or the network is off. Only the wrights of that port wait, and those that work with another port that has room move there and go on. Nothing is dropped.
  - With nothing ticked the wrights keep what they carry. A load between two chests goes back, and what a job dug waits at the port until you tick something.
  - The On and Off switch for digital storage on the Storage page is still there, and now says **Carrying**. It is only about wrights that carry items between your chests and the digital storage by themselves.
  - Network version 33: the server and every player need this version.
- **Wrights' own chests join a Wrightport by themselves.** Storage, Dump, Supply and Request chests that stood there before the port join it when it is placed, and in worlds from before when the port loads. An ordinary chest still has to get its rule again.
- A bound chest that is also a Dump or Supply chest is filled as it should. Digging could say that it was full while it was empty.
- **Portals above a placed Wrightport.** A wright that goes by portal rises out of the port and up into a portal above it, and comes home down through it. This needs research, see Wormholes above.
  - The block above the port must be free. Grass, torches and other things you can walk through are fine. With a solid block there the wrights stay in the port, and the port and the waiting job say "Needs a free block above the port". Wrights from your other ports take the work, and it goes on by itself when the block is gone.
  - **In worlds you already have, a port right under a ceiling sends no wrights until the block above it is free.** Wrights that are out still come home to it, and nothing is lost.
  - The Personal Wrightport works as before. The Advanced Assembler may have a block right above it.
- **Several Wrightports can share one bound chest.** Every port bound to a chest now puts things in it and takes from it. Before, only the first one could put things there, and the jobs of the others said the chest was full while it was empty.
  - When one of the ports is unbound or taken away, the others go on with the chest and its rule. Worlds where ports already share a chest work without binding them again.
  - Both halves of a double chest count as the same chest. When one half is broken, the ports use the half that is left.
  - What is dug up at a port that uses only its bound chest goes in that chest and in no other, also when it is full. A port without a bound chest sorts it into its chests with a rule, as before.
- **Cables and Beam Links reach into the machines.** An Energy Cable no longer stops in the air at the edge of the block, and a Beam Link sits deeper in the machine it is on. The Coal Generator has outlets on both sides and the back, and the Crystal Generator on all four sides. The violet lid of the Crystal Generator is now a seat for a Beam Link.
  - The rings on the Energy Cable are white, like the machines.
  - A Wrightport takes no power through its top or its upper half, so the air over the hatch stays free. **Move cables that go to the upper half down one block.** A Beam Link there comes off as an item when a block beside it changes.
  - **A Crystal Grower takes power, ingredients and pipes only through its bottom, and gives crystals out there.** Growers with cables, hoppers or a Wrightport beside them need their connection moved under them.
- **A map of your ports.** Ports has two tabs, List and Map. The map shows your placed ports from above in chunk squares, how far each reaches, and lines between those that connect. Two ports connect when their areas share a chunk. Drag to move, turn the wheel to zoom, and click a port to see its energy, wrights and connections.
  - Each placed port has a switch, Works with other ports. It is on, also in worlds you already have.
  - While you hold a Wrightport, the world shows the area it would get and which ports it would connect to.
  - The map shows ports far away without loading them. Their energy is then not known.
- **Ports that connect help each other.** Wrights work wherever a connected port reaches. When a wright leaves for a job, it moves to the port nearest the work and comes home there. That port pays for its work, and its place there is kept from the moment it leaves.
  - The nearest port needs a free bay, power, something to build with and a free block above it. If no port has all that, the wright keeps its home. Ports never share power.
  - Wrights you pick yourself go first. Then the highest tier that is free goes, and then the nearest.
  - A wright also moves when its own port has no power or is broken, and goes on with the job.
  - Turn on **Stays here** on a wright in the hangar or on the map, and it never moves. It works only where its own port reaches, and other ports cannot borrow it.
  - A free wright of one port can go on a job of another, also when its own port has an ore order or a survey. One that is out on a survey or carries between chests is not taken from it: it ends that chunk or load first, and then goes to the job that waits.
  - **Ore orders and surveys use all connected ports too.** They cover the land round every one of them, and any free wright may go. The ore always goes to the port with the order, and each port pays for its own wrights.
  - **Mine selected on the ore map digs around all connected ports too.** The list counts the ore of all of them, and says how many ports there are. A port that does not work with others keeps to its own land. Network version 38: the server and every player need this version.
  - **Ports far away can lend a wright.** When nobody near is free, a job, an order or a survey calls one from a connected port in a chunk that is not loaded. It moves to a port near the work and needs as long as the way takes. The job says that it is on its way, or why none can come.
  - A Storage Chest with a higher priority is filled first also when its chunk is not loaded. Wrights wait a moment for it, at most ten seconds, and then use the next chest.
  - Only the one chunk is loaded for that, for a short time and never more than two for each player. Servers can change it with `wakePorts`, `wakePortsPlayer` and `wakePortsTotal`.
  - If a port between two others is broken or switched off, only the wrights that no longer reach the job go home. The job says why.
  - If the game crashes while wrights move, each one is in one port when the world opens again. The world's `data` folder has a small file for this, `wrights_moves.txt`.
- **Ports that connect share their storage.** A port with the storage network ticked uses the chests of every port it works with: to fetch blocks, to store what is dug and to carry between Dump, Supply, Request and Storage chests.
  - A Request chest that lacks something comes first. Then the Storage chest with the highest priority is filled first, also when it stands at another port. After that come its filter and how near it is. Digging and undo now follow the same order.
  - The port a wright lives in pays for what it carries. Ports never share power.
  - A port with a bound chest still uses only that chest, and its wrights carry nothing between the others. One of Wrights' own chests, or a chest you gave a rule, stays there for the other ports. An ordinary chest that is only bound to a port is that port's alone.
  - Only your own ports and chests are shared, and only within one world. Turn off Works with other ports to keep a port's chests to itself.
  - When the only chest that has an item, or room for it, is not loaded, the waiting chest or job says so.
  - Between chests that are far apart, a wright goes by the portals of your Wrightports when you have the Wormhole research.
  - If a port is not loaded, a haul from it ends after `haulTripSeconds`, and what the wright carried waits at the port.
  - Network version 33: the server and every player need this version.
- Two wrights no longer plan for the same empty slot in a chest with different items.
- **Pick which work a wright takes.** Click a wright in the hangar of a Wrightport or a Personal Wrightport and press **Work**. Tick the kinds you want, such as Quarry and Tunnel. It is never sent on any other work by itself. Wrights take any work until you pick, also in worlds you already have.
  - Put it on a job by hand and it goes all the same. If you change its work while it is on a job, it ends that job first.
  - If only wrights that are set to other work are free, the job waits and says so. Ore orders, surveys and chests do the same.
- **Parts are changed only in an assembler.** The hangar, a right-click with a part and the crafting grid no longer put parts in a wright or take them out, and no longer build one. The Basic Assembler builds a Scout and upgrades up to Vector, and the Advanced Assembler does every tier.
  - Wrights with mixed parts from older worlds keep their parts and still fly. They can be made whole in an assembler, which takes only the parts they lack and gives the old ones back. After that they can be upgraded.
  - A hangar still takes finished wrights from your inventory, a bound chest or a linked network. If you want more than there are, your Advanced Assembler can build the rest as Scouts, and they fly to that hangar.
  - A wright that is out on a job can no longer be taken out of its port from the list of ports, by another player or with many others at once. That could give you two of it. The same went for a port that was broken or put away while a job still counted on its wright.
  - A wright keeps everything its item carries, also data from other mods, when it docks, flies, is upgraded or comes home.
- **The Crystal Generator's arms pulse.** While it burns, a pulse of light runs up the strips on its four arms to the gold tips, faster under Resonance Overdrive. The status text of the Coal Generator and Crystal Generator no longer lies over the line under it.
- **All your labs work together.** You have one research queue, and every lab of yours shows it and works on it. Two labs are 1.8 times as fast as one, and each extra lab adds a little less. Before a lab starts a sample it checks that the project still needs it, so none is wasted when many labs finish a project together. Queues of labs in older worlds are joined into one.
- **Labs need power from the Ranger age on.** While it works on a sample a lab uses 20 FE per tick for a Ranger project, 80 for Vector, 300 for Tempest and 1,000 for Apex. Scout projects stay free. Each lab pays for itself. Put a Coal Generator beside the lab or connect an Energy Cable; neither needs research. A Wrightport of yours that touches the lab gives what it has above half.
  - Without power a lab stands still and keeps its sample and its progress. The lab screen, the project card and the sign over the lab say what is needed.
  - **Labs in worlds you already have stop at Ranger projects and later until they get power.** Nothing is lost.
  - Servers can change the prices with `researchFePerTick`, and the store with `labCapacity` and `labMaxInput`.
  - Network version 21: the server and every player need this version.
- **Each kind of sample has its own slot.** A Research Lab has five slots and a Basic Research Lab two. A lab uses the project's own kind first, then the nearest later one. Hoppers and pipes fill the slots but no longer empty them. A lab you break gives back the sample it was working on.
- **Ores have colours and names.** Scanning no longer needs a module, and there is a new project before it, Ore Ping. A ping is short and cheap and marks every ore nearby in white. Scan reaches twice as far.
  - A lens shows which ore is which. The Metals Lens tells iron, copper and gold apart, then come the Minerals, Gems and Deep Lens. Use a lens once and it stays in for good. Ores you have no lens for are white and say "Unknown signal". You can still scan and mine them.
  - Pick what to look for under Dig and Mine ores, or in the quick menu. Only the kinds you pick are marked.
  - In a world where Scanning is done you get Ore Ping and the Metals Lens. Other ores are white until you fit their lens.
- **Wrights find ore for you.** Research Survey, put a Survey Module in a wright and put it in a placed Wrightport. Then pick Ore survey under Dig. The ore map is under Dig in the main menu too, and on the port. Wrights fly over the chunks round the port, with a light under them, and the map shows the ores in each one. Each chunk costs 5,000 FE.
  - Tick the ores you want and press Mine selected. Only ores you have the lens for have a name. The map is kept right when ores are dug or placed.
  - The first Survey project reaches 3 by 3 chunks, Standing Order 5 by 5 and Deep Scan 7 by 7. A chunk that is not loaded waits. Nothing is paid for a chunk that was not finished.
  - A **standing order** keeps ores in stock. Choose how many of each, and wrights mine more when there is less in the port's chest, or in a linked AE2 or Refined Storage. It looks for more ore by itself and stops at the number. When it waits, it says why. It works while you are in the game, also in creative, where other digging gives nothing. It digs fewer blocks of ores that give several each, such as redstone. If what it digs never reaches the stock, it stops and says so, and Try again starts it once more.
  - The buttons on the ore map, in the order and under Mine ores are larger, and the texts are shorter. When the wrightport has no chest, the order has a button to choose one. In another world than the port, the button says that you must go there first. The order page stays with the port it was opened for, also when you walk past another. Dig a tunnel to each vein is under More settings now, and Mine ores still shows whether it is on.
  - Ore mined for a standing order gives no experience orbs unless a player is within 8 blocks. Mine selected and other digging give them as before.
  - A vein of 12 blocks or more is a rich find, when you have ticked that ore or have it in a standing order there. You are told once for each chunk, and the map marks it.
  - The light under the wright is off when the game's Particles setting is Minimal.
- Wrights now ask a linked AE2 or Refined Storage network whether it has room before they dig a block. When the network and the chest are full, the block stays, the job waits and says "The network is full". A stack that is not full counts as room too, in a chest and in your inventory. Before, what they dug could end up on the ground and be lost. What a job holds while it waits is saved with the world. If the job ends, you get it, also when you were away.
- **A wright only flies on to a job it may do.** One that finished a job could go straight to the next in line, also when you had picked others for that one.
- **Research has no limit on projects.** Worlds save research by the name of each project, and old worlds keep all they have. Research from a newer version or an add-on is kept even when the game does not know it. Server and players need the same version of Wrights.
- **Wrights never remove a block that holds something.** Chests with items, machines with energy, tanks and other mods' blocks stay standing, whatever options are on. The job says how many it left.
  - Digging leaves every block that can store something, also an empty one, and special blocks such as Budding Amethyst. This now holds for Mirror mining too. Special blocks are also never replaced, copied or placed.
  - A build that may replace chests takes only new, empty ones.
  - Undo takes back a chest or machine only if it is exactly as the job placed it.
  - Packs can add blocks to the block tag `wrights:never_dig`.
- **Crews split Shape jobs better.** A tall, thin column now gets as many wrights as a line of the same length instead of one. Neighbours start at opposite ends and meet in the middle. Thin walls are always divided along their length. A shape that one wright can build from one spot still gets one wright.
- **New screens for both ports.** The Wright Hangar shows the wright you pick in the middle, with its core glowing and its rotors turning. Click one of its parts to read what it does and what the next tier gives. The panel beside it says what the wright can become and what that takes.
  - The Personal Wrightport shows you in the middle with your wrights on platforms around you. Click one to see it, click twice to take it out, and Ctrl+click to mark several.
  - Send to upgrade is always there. When something is missing it says what: research, parts or an Advanced Assembler. A click on missing research opens it on the map.
  - A wright at the assembler stays on the screen and shows how far it has come. Call back brings it home as it was, until it is built.
  - Click the name of a wright to give it a new one.
  - Your own items and the port's modules, fuel and upgrades are under Bag and modules.
  - The modules of a wright are beside it. An empty place shows how many modules you have that fit: in your bag, in the chest bound to the port and in a linked AE2 or Refined Storage network. Click a place to choose one from a list that tells where each lies, or to take out the one that is in. The old one goes back to your bag or to where the new one came from. You can also Shift+click one in your bag.
  - The Storage button of the Wright Hangar opens the page of its chests with a rule.
  - What the game answers is written on the screen, and long names are shown whole.
  - A click always means the wright you saw, also when someone else takes one out at the same moment.
- **Wrights harvest crystals.** Research Harvest Crystals in the Vector age, pick Harvest under Routines and right-click Budding Amethyst once. From then on a free wright comes for each crystal as soon as it is full-grown, until you stop the job. More blocks nearby join the same job, and Ctrl + scroll takes in a whole geode. Buds and Budding Amethyst are left alone. Jobs shows how many crystals are ready and how many are taken. It goes on after a restart, never loads the world by itself, and waits when there is no room for the shards. Server and players need the same version of Wrights.
  - Every harvest has a name and a row of its own under Routines, Harvest. Show outlines it in the world for five seconds, and you can pause and delete one or all of them. Click a row to change its name, its area, how many wrights come, who they are and Keep, Fortune or Silk Touch, for that harvest only.
  - Pick the area with Two corners too: right-click one corner, then the other, and once more to start. Ctrl + scroll moves the side you look at. "Blocks to each side" is now "Area" and shows the real size.
  - A harvest that has nothing to take is no longer a waiting job. Jobs shows it in a group of its own, Routines, with "Watching - no crystals ready". When something is wrong, such as a full chest, it is still under Waiting with the reason.
  - Ore orders have the same list: all your ports with an order, to show, pause and delete.
  - Harvests in worlds you already have get the names Harvest 1, Harvest 2 and so on. Network version 33: the server and every player need this version.
  - Certus crystals from AE2 count too. Packs can add crystals to the block tag `wrights:crystal_clusters`, and what they grow on to `wrights:crystal_buds`.
- **There are four ways to dig.** The Dig page shows them as cards, with the time, the energy and who digs. Void clears the place at once and gives nothing. Keep blocks digs block by block and brings you what drops. Fortune gets more from ores, and Silk Touch keeps blocks whole.
  - **Keep the Blocks** is a new project in the Scout age. Fortune I and Silk Touch follow in the Ranger age, Fortune II in the Vector age, and Fortune III and Own Pickaxe in the Apex age. Until Keep the Blocks is done, digging gives no blocks. The next age still opens when three quarters of an age's projects are done, so new projects raise the goal a little. An age you have reached is kept.
  - Fortune and Silk Touch are modules for single wrights, and only wrights that have one go on such a job. A tool in your other hand no longer decides the drops.
  - A better build head digs faster, digs harder blocks and digs more of them at once. Mining levels on the Dig page shows all five. An Apex wright takes no time at all.
  - Wrights of every tier use their whole reach when they dig. Each stop takes as many blocks as it can, close to the last one, and the wright stays until they are gone. A 5 by 5 hole two deep takes a Scout about 13 stops where it took 25, and the others 8 or 9 where they took 10 to 12.
  - Obsidian and everything else that needs a diamond pickaxe takes a Vector or better. One such block takes a Vector 3 seconds at most and a Tempest 2.
  - When your wrights can't dig some of the blocks, the job says at the start how many are too hard and which wright they need. The others go on with the rest. Then the job waits under Jobs with only the hard blocks, and goes on by itself when a wright that can dig them is free. It takes no place from new jobs, and leaves what you build there alone. Delete it there if you don't want them. Dig with me and ore orders end without them. A job with nothing they can dig no longer waits for ever: it says "Obsidian needs a Vector wright or better".
  - Digging and keeping a block now costs 200 FE and voiding one 100 FE. Fortune costs 500 to 700 FE and Silk Touch 800 FE.
  - A block that a named banner hangs on is left, so the banner stays up. So is a block under sand, gravel or anything else that falls, when a named banner stands on it, or when it is suspicious sand or gravel. This goes for digging, Mirror, clearing before a build, Swap and Undo.
  - Signs and hanging signs are taken like any other block, with words or without, and so is what they stand or hang on. The sign goes in the chest when the job keeps blocks, and is gone with Void. Its words are lost.
  - Clearing a block before building in its place now costs the lower Void price.
  - Mirror mining follows the same rule: until Keep the Blocks is researched, the copies vanish too.
- **You decide who does what.** The Wrights page has two new views. Who does what lists six kinds of job: Build, Quarry, Tunnel, Ores, Blueprints and Swap. For each one, let everyone go, let some go first, or let only some go. Table shows all wrights and all kinds of job at once.
  - **The best wright goes first.** The highest free tier takes the job, also when wrights of your choice go first. Others join only when the job is so big that they make it finish sooner, and a better one that gets free may join later. The job says so, for example "Apex can do this alone".
  - A job that needs Fortune or Silk Touch says how many of your wrights have it, before you start and while it runs: "Needs Fortune: 1 can go".
  - A job for only some wrights waits when they are away, and says who it waits for.
  - Only you pause a job. One that loses its wrights, because they were taken out or their port was broken, waits and goes on by itself when one can take it. Jobs from older worlds that the game paused for this go on too. A job you took the last wright off stays paused.
  - Two waiting jobs at the same place no longer wait for each other for ever.
  - Turn on Always ask to pick when a job starts. A job that is going has its own choice under Crew.
  - Wrights without a name now have a short one, so you can tell them apart. Renaming works as before.
  - A job that waits says why and what you can do, such as "Bind a chest to Digger's wrightport" or "Put a Fortune Module in Digger". It looks at the wrights that may go on it.
  - When a digging job is done it also says how many blocks were already gone, so the numbers add up.
  - A Wrightport without a chest no longer stops a job that wrights from another port can do.
- **Scanning needs no module any more.** Research Scanning, and Scan and Mine ores are there. It builds on Mining only.
  - The Scanning Module can no longer be made. Take an old one out of your controller by right-clicking the controller with an empty cursor. Then hold the module and right-click to get back what it was made of.
  - Controller Modules is gone from the research map. If you have researched it you keep it. It no longer counts towards the Ranger age, and an age you have opened stays open.
- **Hold Shift for the new tool menu.** The tools stand as holograms on platforms over the controller. It opens on the tool you use, so Shift and scroll goes straight through the shapes when you are on Shape. Scroll to pick, left-click to go in, right-click to go back, and let go of Shift to use what is selected. The tools you came from stay in view, and locked ones are grey and say what they need.
  - Shape forms, Exchange forms, Stairs up or down, and capture style can now be picked here too.
  - The menu starts with Wrights, Jobs, Build, Dig and Routines. Build holds Place, Shape, Copy, Swap, Mirror and Move block, in the order you unlock them, and locked tools always come last. Build goes back to the tool you used last.
  - Hold Ctrl+Shift to go straight to Wrights, Jobs, Build, Dig and Routines. Let go of Ctrl and go on from there. Scrolling goes round within a row.
  - Shift + left-click opens the quick settings of the tool you use, however fast you click, and never hits a block. Scroll to another tool, and a left-click makes that one yours first. A tool without quick settings says so.
  - The menu always says what scroll, left-click, right-click and Ctrl do with what is marked.
  - Ctrl + Shift + right-click opens the page of the tool you use. It opened the front page before.
- **A chest or a machine is left alone by the tools you aim with.** Look at one with Quarry, Tunnel, Stairs, Mine ores, Harvest, Shape, To me, Bridge or Swap: the preview turns grey, a line says why, and nothing starts. Right-click opens the chest as usual. Digging an area with a chest inside it still works, and leaves the chest.
- **A new front page.** Press B, and the wright on the left is a button to your wrights. Jobs has its own button beside Build and Dig, with the number of jobs that run.
  - Wrights shows who is ready first, with tier, modules and what each one does. Ports nearby lists the wrightports close enough to help you, and the wrights in them. Click a wright for its modules, its jobs, its port and the job it is on.
  - With no wrights of your own, the page opens on Ports nearby.
  - Jobs shows how many operations a job took, such as "40 blocks in 6 operations, 17s", and how many it has used so far while it runs. Click the job to see how many blocks each operation took. A job from before this was counted shows no number.
  - A job that waits for a better wright says how many blocks are left.
  - Who does what, Table, Stock and Link are tabs beside it.
  - Carry is now Move block, under Build in both menus. Aim at a spawner with a tool that leaves it, and the line on the screen says that Move block can lift it, or what you need for that.
  - Routines is new. It holds the work that goes on by itself: Storage, which was under Wrights, and Harvest, which was under Dig. A card for each says in words what it does now, or what to research first.
  - Every page tells the same number of ready wrights, and what the others do: "4 ready, 5 at work, 1 missing parts". A wright without all its parts no longer counts as ready.
  - The tools have one name everywhere. The line over the hotbar follows the menu, like Dig > Quarry or Build > Copy > Two corners. Jobs, research, help and settings say Dig, Swap and Copy where they said Mining, Exchange and New template.
  - On the page of a wright an empty place for a module tells how many you have for it. Click it to go to the port.
  - The help, Learn and README are read through and follow the menus as they are now, and the help tells about the rule Run machine.
  - The Shift menu has the same order: Wrights, Jobs, Build, Dig and Routines.
- **Run your jobs with the Controller in your bag.** Who does what, how many wrights a job gets, Pause, Stop, Undo and sending wrights home only need a Controller somewhere on you. What aims in the world still needs it in your hand, and the button says so.
- **Messages in the menu lie on top.** A message no longer hides behind the tabs. It shows at the top left, over the name of the page, where nothing can be clicked. Point at a long one to read all of it. What the server answers is shown there too.
- **A port says which chest it is bound to.** Both port screens always show the chest's name and how far away it is. Without one they say "No chest bound" in yellow, with a Bind button beside it. They also say when the chest is gone, full or can't be reached. Look at a placed port with the Controller in hand to see a line to its chest.
- The network version is now 13, so the server and every player need this version.
- **The same clicks in every tool.** Right-click does the next thing, left-click lets go of the last one, and Shift is only the tool menu. The line above the hotbar names the buttons.
  - Shift + right-click no longer sets corner 2 or clears an anchor. In the tool menu it goes one level back, and at the top it does nothing. On a chest it still opens the chest's settings, and Ctrl + Shift + right-click still opens the tool's page.
  - Left-click lets go of a held spot, then of the anchor, and lets a pinned blueprint or copy follow your aim again. That click never hits a block. With nothing to let go of it is the ordinary click.
  - Left-click stops choosing a chest. A click on something that is no chest says so, and you go on choosing.
- **Two corners needs no Shift any more.** Right-click corner 1, then right-click corner 2. The line above the hotbar says which one is next, and a held button never sets both.
- **Copy goes straight on to paste.** When the box is set, with Two corners, Box or Move, it is copied and the copy hangs where you look. Right-click places it, and it stays in hand for the next one.
  - Left-click goes one step back: from paste to the box, then corner 2, then corner 1.
  - Middle-click opens the blueprint editor, where you name the copy and save it as a blueprint. It works wherever you aim, also at air, and the line above the hotbar names the key you have bound. Until the copy is saved it is not in your Blueprints list, and it is gone when you leave the world.
  - Network version 33: the server and every player need this version.
  - A double-click on corner 2 never places anything. The copy has to be there for a moment first.
  - When nothing can be copied, a line says why, and corner 1 stays.
  - The page with name, turning and what to copy no longer opens by itself. Ctrl+Shift+right-click opens it while the box is there.
- **The menu on B is new.** Jobs, Build and Dig are platforms on the front page, with your job, your wrights and your energy beside them. Blueprints, Research, Ports, Learn and Settings are below. Everything the old menu could do is still there.
  - Each page shows the settings you use most, and More settings has the rest. Locked tools say which research they need.
  - Escape closes the menu and Backspace goes back one page. The menu opens on the front page. Settings > Screen can make it open the page you used last.
  - Research shows the whole map wherever you are. Projects are still started at a lab.
  - Ports shows the ports you carry and the ones you have placed, and the wrights in them, on one page.
- **New: Learn.** Six short lessons show you one thing at a time while you play: get your first wright, build a bridge, build a shape, copy a building, dig a hole, and fit new parts. A card at the top left says what to do next. Each lesson gives experience the first time. Servers can change how much with `lessonExperiencePercent`, and 0 gives none. A number on Learn tells how many new lessons you can take.
  - The help pages are under Learn > Guide, and can be searched.
- **Docking leaves your view alone.** The game no longer switches to third person when new wrights fly in, and the hangar stays open. The setting Watch docking is gone.
- **Quick settings have the same look.** Shift+right-click shows what you are editing as a hologram beside its settings. For Shape, To me, Bridge, Stairs, and Exchange it is built from the blocks you chose and changes as you change form, size or materials.

- **New: Carry.** A wright from the Personal Wrightport you wear lifts one block with everything in it, such as a full chest, a machine or a spawner. It follows you, also to other dimensions, until you set the block down.
  - Research Carry in the Tempest age and make a **Carry Module** in the Advanced Assembler. Hold it and right-click to fit it to a wright in the port you wear. Sneak and right-click takes it back.
  - Move block is under Build in the Shift menu. Right-click lifts a block and right-click sets it down. A preview shows where and how it will stand, and Ctrl+scroll turns it.
  - The wright stays behind you and to one side, out of your view and out of walls.
  - A chest with a rule keeps its rule, with its filter, priority, name and owner, and joins the net of the place where you set it down. Lift half of a double chest, and the rule stays with the other half.
  - A carried block is kept safe through logout, death and a crash. It waits until you wear a port with a wright that can carry it.
  - A lift costs 500,000 FE by default. Servers can change `carryEnergy` or turn Carry off with `carryEnabled`, and packs can add blocks to the block tag `wrights:never_carry`.
- **Wrights have module slots.** A wright keeps its modules when it is upgraded, made whole, sent between ports or called home. The Carry Module is the first one.

- **New block: Coal Generator.** It burns furnace fuel and makes 40 FE per tick, 64,000 FE from one coal. Craft it from a furnace, Copper Plating, iron and redstone. It needs no research. It gives power to every machine, port and cable that touches it, and generators in a row work as one. The fire glows and smoke rises while it burns.
  - **Hotter Burn I, II and III** in the Research Lab take it to 80, 160 and 320 FE per tick, and to 80,000, 100,000 and 125,000 FE from one coal. Generators you have already placed get it too, and so does the Fuel Generator Module of your ports. The lamps on the generator show the level.
  - Servers can change every number: `coalGeneratorFePerTick`, `coalGeneratorFePerCoal`, `hotterBurn1FePerTick` to `hotterBurn3FePerCoal`, `coalGeneratorCapacity` and `hotterBurnFuelModule`.
- **New block: Beam Link.** Power without cables. A small link that sits on any face of a block. A Send link (arms in, cyan line round its foot) takes the power of the block it sits on and beams it to the Receive links (arms out, amber line) you join it to; each of those puts it into its own block. Sneak and right-click with empty hands to change Send to Receive. Right-click one link and then the other to join them, and again to part them, with empty hands or with the controller in Link mode, where a left-click lets go of the one you picked. Join a Send link to as many links as you like; each beam reaches 32 blocks and carries 10,000 FE per tick. A beam always joins two linked blocks: a thin line while no power goes through, and a wide, pulsing beam with small blocks of light running along it while it does. While a Send link sends, small blocks of light run up its arms and into its crystal, and become the beam. The beam goes through the middle of the blocks between them and turns squarely when the links are not in line. The arms fold in against the blue crystal on a Send link and out on a Receive link. Research Beam Links in the Tempest age. It is crafted from a Resonance Crystal, Obsidian Plating, 2 Gold Plating and a Lift Coil. All numbers are server settings.
  - **Beam Links make networks.** Send links can be joined to other Send links, to reach further or to let generators help each other. All links that are joined share their power evenly between the Receive links that have room. There is no limit of 16 Receive links any more, and rings are safe.
  - **Receive links can send on.** Join a Receive link to another one: the first fills its own machine, and what is left goes on to the next. Join it to two or more, and they share what is left evenly, and so on down the line. So links in a line fill one machine after the other, and links side by side fill at the same time. Power that one branch cannot use goes to the others, and what does not divide takes turns. A ring of Receive links is refused.
  - **Middle-click clears links.** With the controller in Link mode, middle-click a Beam Link to take away all its beams. On the chest or the digital storage you have linked, it unlinks that. Network version 39: the server and every player need this version.
  - **Beam Links II and III.** Each beam carries 100,000 FE per tick over 64 blocks with Beam Links II, and 500,000 with the new project Beam Links III in the Apex age. The limit is for each beam, not for all beams of a link together. Settings that still had the old numbers (4,000 and 16,000) move to the new ones once; numbers you chose stay. The setting `beamLinkMostLinks` is gone.
  - Links in worlds you already have keep their joins. Network version 33: the server and every player need this version.
- **Crystal Generator: three fuels and three levels of Resonance Overdrive.** It now also burns Resonance Crystals, which give five times what amethyst does. FE per tick from amethyst and from a Resonance Crystal: 2,000 and 10,000 without research, 5,000 and 25,000 with Resonance Overdrive I, 20,000 and 100,000 with II, 100,000 and 500,000 with III. A shard burns 30 seconds, an Amethyst Block and a Resonance Crystal 2 minutes, at every level. See [ENERGY.md](ENERGY.md).
  - **Resonance Overdrive I and III are new projects.** The project you may already have is now Resonance Overdrive II. You keep it, and get Resonance Overdrive I too, so you can make Resonance Cables. Level III also needs an **Overdrive Core** fitted to the generator with a right-click. It is made in the Advanced Assembler from an Apex Power Core, 4 Resonance Crystals and a Nether Star.
  - **Each fuel has its own look, and stands still.** A cluster of amethyst shards, a small Amethyst Block on one corner, or a Resonance Crystal. Only the ring turns. A white wave rises through the fuel while it burns, and a pulse of light runs up the arms.
  - **The window** names the fuel that burns and the time left.
  - **Settings.** `crystalGeneratorFePerShard` and `resonanceOverdriveFePerShard` are gone; see the table in ENERGY.md for the new keys. An untouched `resonanceOverdriveFePerTick` of 4,000 becomes 20,000 once.
  - Resonance Overdrive I counts in the Tempest age, so that age asks for one more project before the Apex age opens.
  - A copy with settings no longer brings along the fuel that burns in a generator or a port.
- **New block: Resonance Cable.** The Energy Cable's big brother, with white rings and a violet line: a run of only Resonance Cables carries 1,000,000 FE per tick (`resonanceCableTransfer`). Opened by Resonance Overdrive I. Craft 8 from 8 Energy Cables, 2 Gold Plating and 1 Resonance Crystal.
- **New block: Crystal Generator.** The strong generator of the late game, two blocks high, with a crystal that turns in a ring. It burns Amethyst Shards: 2,000 FE per tick, 30 seconds for each shard. An Amethyst Block counts as 4. Research it in the Tempest age. Resonance Overdrive, a project of the Apex age, doubles what it gives. All numbers are server settings.
  - **It moves while it burns.** The ring turns round the crystal, the four claws on the posts shoot thin violet lasers down on it, and splinters come loose from the crystal and drift away. Under Resonance Overdrive the ring turns twice as fast and more splinters fly. When the fuel runs out the ring slows down and stops.
- **Coal Generator: lighter smoke.** Its chimney now gives small, light puffs.
- **New blocks: five Solar Panels.** Scout, Ranger, Vector, Tempest and Apex make 10, 25, 60, 150 and 400 FE per tick in daylight under open sky. Rain halves it, and at night they make nothing. All five rates are server settings.
  - A panel gives its power to the blocks that touch it, and panels that touch work as one. The lines between its cells glow while it makes power. Click it to see what it makes now.
  - The Solar Module's research opens the Scout panel. Each later panel is a new project in the Power part of the research map, and is made from the panel before it and the plating of its age.
  - The four new projects count in their ages, so each of the Ranger, Vector and Tempest ages asks for one more project before the next age opens.
- **New block: Energy Cable.** It joins by itself to machines, ports and other cables, and carries up to 10,000 FE per tick with no loss (`energyCableTransfer`). Craft 6 from 2 Copper Plating and 1 redstone. It needs no research. Its line pulses while power goes through.
- **The other pages have the same look too.** That is choosing blocks, placing, the order blocks are taken in, blueprints, blueprint items, shapes, materials and the messages on the screen. Tooltips on Wrights pages have a dark frame. Tooltips of the game and other mods are as before.
  - These pages shrink to fit, so buttons and texts are no longer cut at a high GUI scale or in a small window. The Place page shows Location, Size and Confirm without scrolling, except in very small windows.
  - Dropping a block from JEI on a blueprint now hits the right square at GUI scale 4 and up too.
- **Tempest and Apex wrights wrap the block they hold in light.** Tempest closes a hologram round the whole block, and Apex lets the energy of its beam run over every side of it. The block now stands at the bottom of the beam, and the beam lights it up in the dark.
- **New block: Basic Assembler.** Put in the parts of a new wright, or a wright and the parts of its next tier, and press Assemble. The arm fetches one part at a time and solders it on, and turns the wright over to put its Fabricator Head on last. A desk lamp lights the bench while it works. One press builds one wright after another until the parts run out. It builds up to Vector, keeps the wright's name and hands back the old parts. Faster Assembly I and II in the Research Lab speed it up.
- **New block: Advanced Assembler.** Four arms work at once and build all five tiers. It keeps its own stock of parts and a queue of up to 16 wrights, runs on FE, and can be filled by hand, by pipes and hoppers, or from AE2 or Refined Storage, where it also orders what runs out. Research it in the Tempest age. Hyper Assembly in the Apex age makes it faster.
  - **One order goes all the way.** Choose any tier, also Apex, and press Build once. It goes through every tier up to that one, as long as the parts are there, can be made by it, or come from AE2 or Refined Storage. Parts for all the tiers are fetched and ordered from the start, and old parts that come off are used again. If something is missing on the way, the wright waits on the bench and goes on when it comes. A name, modules and all else it carries stay with it.
  - It starts from the wright you put in, else from the best finished one below that tier, in the assembler or in your inventory, else from a new Scout. The Build tab says which, and lists what each tier lacks.
  - Cancel gives back the wright as it was after its last whole tier, with the parts and energy of the tier it was in.
  - Its menu has two tabs. **Build** shows everything it can build in one grid: the wrights, their parts, platings and more. **Storage** shows the parts and materials inside and your own inventory.
  - The queue and what is done stand on the right in both tabs. Click a thing under Done to take it. Nothing is lost in older worlds.
  - **Put all in** in the Storage tab moves everything that belongs there from your inventory. Your hotbar and your wrights stay with you.
  - Wrights and components made here are laid aside on the bench until you take them. Only wrights from a port, and parts and materials from AE2 or Refined Storage, come through the ring. An arm fetches everything else out of the bench, through a small hatch in the deck, and old parts go back down there. Wrights have a larger hatch in the middle, and an arm lifts them out of it, lays them aside and fetches them again. When another wright is on its way, the one that rests there is first put down into the bench, which takes 1.5 seconds more. You still find it under Done.
- **The Advanced Assembler has sounds of its own.** You hear the arms, the welding and the ring, and no motor. They follow the arms at every speed.
- **Tempest and Apex parts, Obsidian Plating and Netherite Plating are made in the Advanced Assembler.** Pick one in its Build tab and press Build. They can no longer be crafted by hand. Platings come four at a time, and each batch and each core takes a Resonance Crystal.
  - If a component needs another one that is missing, that one is put in the queue first.
  - Ingredients can be put in by hand, by pipes and hoppers, or come from AE2 or Refined Storage. Finished platings come out below, and finished cores go to the parts stock.
  - Platings and cores you already have work as before.
- **Both assemblers make parts and materials.** Pick one in the Components tab of the Basic Assembler or the Build tab of the Advanced Assembler, put in what it needs and press Build. The Basic Assembler makes the Ranger and Vector parts, Copper, Iron and Gold Plating, Lift Coils and Swarm Thread, with no power. The Advanced Assembler makes all of these, and the Tempest and Apex parts too.
  - An assembler gives more materials than a Crafting Table: 6 Copper, Iron or Gold Plating or Lift Coils for what 4 cost, and 12 Swarm Thread for what 8 cost.
  - Parts from Ranger and up are now made only in an assembler and cost the same as before. Four rotors are one job, enough for one wright. Scout parts are still made in a Crafting Table.
  - When a wright waits for parts, the Advanced Assembler makes the missing ones by itself, all the way from raw materials. It cannot make Scout parts: put them in, or let AE2 or Refined Storage bring them.
  - It leaves alone the materials that a part or material you ordered is about to use. If your order lacks something that is not on its way, the wright goes first.
  - In the Basic Assembler a part takes 20 seconds, as long as a wright, and a batch of a material 10. Faster Assembly I makes that 12 and 6 seconds, and Faster Assembly II 8 and 3. Servers can change it for materials with `assemblerMaterialTicks`, `assemblerMaterialFast1Ticks` and `assemblerMaterialFast2Ticks`.
  - The Advanced Assembler makes a material in half the time of a part: 4 seconds, not 8, and with Hyper Assembly 2.5, not 5. The energy is the same.
  - **The Advanced Assembler can keep things in stock.** Pick one in the Build tab and set Always keep. When there are fewer, it makes new ones by itself, also what they are made of. Several numbers take turns, a batch at a time.
    - Orders and wrights in line always go first, and what they are to use is left alone. It uses only what lies in the assembler and never asks AE2 or Refined Storage.
    - A hopper or pipe below takes out what you keep in stock, also wright parts, but not what something in line is to use.
    - Each tile shows how many are inside. A small corner marks what is always kept: green when the stock is full and orange when it is short.
  - The Crafting Table recipes for the materials are still there.
  - AE2 and Refined Storage can have all of it made. Put a Pattern Provider or an Autocrafter beside the Advanced Assembler, with a processing pattern for exactly one batch, and lead what comes out below back to the network. A network can fill half of the queue, so there is always room for your own orders.
  - JEI shows which assembler can make each thing, and an item's tooltip says it too.
- **An AE2 access point that is on no network says so, and so does an AE2 or Refined Storage network without power.** They used to show as linked, though no parts could come from them.
- **Send wrights from their ports to be upgraded.** Press Upgrade in a hangar or a personal port, and the selected wright goes to your Advanced Assembler for its next tier and comes back to its port with its name. The button shows which parts are missing before you send it.
- **Wrights go up one tier at a time.** Only a Scout is built from parts. Ranger, Vector, Tempest and Apex Chassis are now Upgrade Kits: a finished wright of the tier below, its kit and the new parts make the next one. At the Basic Assembler the arm lifts the old body off, swaps the core, welds on the new panels, hood and rotors, and swaps the head. Wrights and chassis you already have still work. The crafting grid makes only Scouts.
- **Wright parts are made of new things.** There is a plating for each tier: Copper, Iron, Gold, Obsidian and Netherite. Chassis and Upgrade Kits use the most, and rotors and cores use some. Rotors from Ranger and up need a Lift Coil. Plating and Fabricator Heads from Vector and up need Swarm Thread. Obsidian and Netherite Plating and the Tempest and Apex cores need a Resonance Crystal.
  - A first Apex takes 4 netherite ingots instead of 8, but more copper, iron and redstone.
  - An Upgrade Kit no longer takes the kit of the tier below.
  - The new items open together with the parts they are used in. Copper Plating is open from the start.
  - Parts, kits and wrights you already have work as before.
- **New module: Fusion Core.** Put it in your Personal Wrightport and charge the port to 50,000 FE. The core starts, uses none of the charge, and from then on the wrights from that port build, mine and scan for free.
  - It is made in the Advanced Assembler, in the Build tab.
  - Research it in the Apex age. It takes 64 Apex samples, and needs the Solar Module, the Kinetic Charger, Energy Upgrades III and the Apex Power Core first.
  - You wear it on your chest, with straps and cables to the port. It is dark until it starts. Over a chestplate it moves out by itself. `fusionCoreWorn` hides it and `fusionCoreDistance` moves it further out.
  - Take the core out and it stops. Charge the port again to start it again. It never charges the port, items or machines, and a placed Wrightport does not take it.
  - Servers can turn it off with `fusionCore`, and set the charge that starts it with `fusionCoreStart`.
- **New block: Crystal Grower.** A small machine that grows Resonance Crystals. Right-click it with 4 Amethyst Shards and 2 Swarm Thread, and connect power. You can watch the crystal grow in five steps while the four arms shoot light at it and small violet lights fly in and build it. When the strips turn violet it is ready: right-click with an empty hand to take it.
  - Research the Advanced Assembler or a Tempest part to make it. It takes 4 diamonds, one for each laser. The crystals take none.
  - Power goes in through its bottom: put an Energy Cable, a Beam Link or a generator under it.
  - A crystal takes 5 minutes and 6,000,000 FE: 1,000 FE each tick. When no mod that makes power is installed, it takes 1,200,000 FE: 200 FE each tick. It stores 1,000,000 FE. Without power it waits, and nothing is lost.
  - Hoppers and pipes can put ingredients in and take crystals out through its bottom. A comparator shows how far the crystal is.
  - Servers can change `crystalGrowerFePerTick` (0 means no power), `crystalGrowerPrice` (which of the two prices it uses), `crystalGrowerPowerMods` (the mods that count as making power), `crystalGrowerCapacity` and `crystalGrowerMaxInput`.
  - Resonance Crystals can no longer be crafted. The ones you have still work. JEI shows how to grow them, and servers can change the time with `crystalGrowSeconds`.
- **Research is a map with five ages.** Scout, Ranger, Vector, Tempest and Apex are rings around your lab, and Controller, Wrights, Digging, Ports, Power and Storage are a slice each. Click a slice to go there, click a project for its card, and Shift+click to queue it. The queue takes as many projects as you like. The bar below shows what is running, the queue and how many goals are left to the next age.
  - Turn the wheel to zoom freely, from the whole map to a close look. Hold the mouse over a slice to see what it is for and how much is ready.
  - A slice is as large as its part of all the projects, so Controller with four no longer takes as much room as Power with eleven. A slice gets a little more only when its projects would not fit. The map is smaller around, so everything on it is larger. The name of an open slice stands in the row of buttons, where it covers no project.
  - Each age has its own sample. A sample also works for earlier ages. A lab with samples that are too weak waits and says so.
  - The next age opens when your wrights have built enough blocks, you have flown a full wright of your age and you have researched most of its projects. It costs a wright core, some metal and levels. Mirror, Scanning and the Kinetic Charger now belong to the Ranger age.
  - Server config: `ageBlocks`, `ageLevels` and `ageResearchPercent` set the goals. Operators can use `/wrights research age <players> <1-5>`.
  - Old worlds keep every finished project and start in the age of their best wright part.
- **New block: Basic Research Lab.** It is the first lab, and does every project of the Scout and Ranger ages. A chalk board shows the project it works on. The Research Lab is now a project at the end of the Ranger age, is built from a basic one, and is needed from the Vector age on. Labs you already have keep working for every age.
- **The Research Lab shows its project.** The hologram over it is what it is working on, and goes out when it rests. Its drawer shows one sample when one is left, and two when there are more.
  - Hoppers and pipes can put samples into the Research Lab, but can no longer take them out. The Basic Research Lab works as before.
- **Storage from other mods can be the supply chest.** A block that holds items the way other mods' chests, crates and drawers do can now be bound as a supply chest, also when it is not a vanilla container.
- **Chest rules, first part.** A chest can have a rule: Empty it, Storage, Supply or Keep filled. The rules are kept with the world, so they work on any chest, and a double chest has one rule. There are no menus for it yet. Operators can try it with `/wrights storage tag <pos> dump`, `tag <pos> storage|supply [any|remember|pick <items and #tags>]`, `tag <pos> request <item> <count>`, `want <pos> <item> <count>`, `priority <pos> <number>`, `untag <pos>` and `list`.
  - A chest joins the net of your nearest placed wrightport that covers it, or your personal net when there is none.
  - The chest already bound to a wrightport, and your own bound chest, become storage chests that take anything.
  - Server config: `chestSorting` turns it all off, and `logisticsScansPerTick` sets how many chests with a rule the server looks into each tick.
- **Wrights sort chests with a rule.** The idle wrights of a placed wrightport now fly items between its chests with a rule. They leave the port, pick the items up at one chest, put them down at the other and fly home.
  - A dump chest is always emptied. Its items go to a request chest that is short of them, else to a storage chest picked for them, else to one that already holds them, else to one that takes anything.
  - A request chest is filled to its count and not past it, from dump chests first, then storage, then supply.
  - Nothing is moved from one storage chest to another, and a chest without a rule is never touched.
  - Items are never lost. When the chest they were going to is full or gone, they go to another chest that wants them, else back where they came from, else to you, else onto the ground at the port.
  - Building and digging come first: a wright that a job takes stops hauling at once, and what it carried is put away.
  - A wright carries more with a better Fabricator: 4 items a trip with the Basic one, then 8, 16, 32, 64 and 256. A trip costs the port 50 FE and 1 FE an item.
  - Wrights do not fly to chests in chunks that are not loaded.
  - Server config: `haulCarry`, `haulEnergyTrip`, `haulEnergyItem`, `haulTripsPerTick` and `haulTripSeconds`.
- **Builds take from chests with a rule, and what is dug up is sorted.** This still happens at once, without a flight.
  - A build takes from the bound chest first, then from the supply chests and then the storage chests of the net, and after that from the digital store. It never takes from a dump or a request chest.
  - A wrightport with Supply or Storage chests no longer needs a bound chest to build.
  - Blocks a wright digs up, and blocks handed back by an undo or an exchange, go to the chest the rules point to: a request chest that is short of them, a storage chest picked for them, one that already holds them, one that takes anything. After that come the digital store and you, as before.
  - The material list counts the chests with a rule too.
  - A port or player with only the old bound chest works as before.
- **Set up chests with the controller.** Hold Shift and pick Routines > Storage.
  - Look at a chest: its name and its rule show, with a row under them: Empty it, Storage, Supply, Keep filled and No rule. Shift + scroll picks one, and a line under the chest's name says what each mouse button does now.
  - Right-click does the next thing: it gives a chest without a rule the picked one ("New rule: Storage"), changes the rule when another one is picked ("Rule changed to: Supply"), and opens a chest that already has the picked rule. Left-click removes the rule; a chest with a filter, a name, items to keep or a priority asks for a second left-click first. Every click gets an answer on screen.
  - One of the mod's own chests keeps its rule: the other rules are dimmed without a padlock, and the text names the chest ("This is a Supply Chest. Its rule is fixed.").
  - Each rule has one sentence on what wrights do with such a chest, under the row and in the quick settings.
  - What a chest takes is called its Filter. An open chest with a rule has a line by its bar that says it ("Filter: all ingots, not Gold Ingot", "Wants: 64 Torch") and a button that opens it: Filter, Items on a chest that is kept filled, Feed on a machine. The button is in every such chest, also with no Controller in hand, and on a Dump or Supply chest it opens the chest's settings. Where the screen has no room for the line, the button stands in the chest window's title row and its tooltip says what the chest takes. Before, the line and its button showed only with the Controller in hand, and not at all on the mod's own chests in a window less than 286 high, as at 1920 by 1080 with the automatic GUI scale. The settings of the chest you opened last can be changed with no Controller in hand while you stand within 8 blocks of it. Giving a chest its first rule still takes the Controller. Sort only tidies what is in the chest now. A chest without a rule opened with the Controller in hand says how to give it one.
  - A chest with work that nobody does says why. A Dump chest that holds items, or a Request chest that is short, with nothing moving for five seconds, gets a yellow warning sign and one sentence: "No Wrightport covers this chest.", "No wrights in the Wrightport.", "The Wrightport has no power.", "The chest is blocked.", "No Storage chest takes Stone." or "No chest holds Torch." A chest that got its rule before the Wrightport was set down says to set the rule again, and one whose Wrightport has wrights that may not carry says where to change that. A chest that rests because its items kept coming back from the digital storage, or because they did not fit where they should go, says so and in how many minutes wrights try again. After thirty seconds with every wright out it says "All wrights are busy." in a plain colour. The sentence stands under the text that floats over the chest, in the line by the bar of the open chest (as a mark beside the Filter button where there is no line), and on the chest's line and at the bottom of the Storage page. It goes when the cause is put right.
  - A text in the bar of an open chest that is too long for its place slides slowly to its end and starts again, cut cleanly at the edges, and is given in full in a tooltip. Before, it was cut off.
  - The chest with the highest priority is filled first, wherever it stands and however its filter takes the item. Before, a chest that named the item came before one with a higher priority. Request chests that are short still come before storage, the highest priority among them first. Between chests of one priority it is as before, and then the nearest.
  - A chest with a rule whose Wrightport was broken joins your nearest other Wrightport that covers it, with its rule, filter, name and all else. When none covers it, it waits and says so, and joins the next Wrightport of yours that is set down in reach. Before, it stayed with the port that was gone and was never served.
  - The text that floats over a chest with a rule shows with the Controller in hand on the chests within 5 blocks of you, and on the one you look straight at up to 64 blocks away. Before, it showed on every such chest in sight.
  - A wright that has delivered a load flies straight to the next one. It goes back into the Wrightport only when there is nothing more to carry, a job takes it, or the port cannot pay for another load. Each load is paid for at its pick-up, as before.
  - Fixed: changing a chest's rule no longer throws away its filter or its list of items to keep. They stay with the chest, unused while the rule has no use for them, and are back when the rule is. Only removing the rule drops them. `/wrights storage tag <pos> storage` with nothing after it keeps the filter too; add `any` to clear it.
  - Shift + right-click on a chest leaves the click to another tool that is in the middle of a pick: the Copy tool's second corner, box and Move, the Wrightport's "point at a chest", Bind inventory and the Mining tool's chest pick.
  - Fixed: a Stack Upgrade held on the mouse went into the upgrade slot only when the mouse was perfectly still during the click. Every click on the slot counts now, left or right.
  - Holding Shift does not open the Shift menu while you look at a chest, a machine or another block that stores something, and a line says so. It opens over all other blocks, also beds, bells and those that are never dug. Ctrl + Shift opens it anywhere.
  - Shift + right-click any chest or other container with the Controller in hand, whatever tool is picked, for its settings. A chest without a rule offers the four rules there. The settings hold: what a Storage chest takes (Remember, Pick or Any), what is kept in a Keep filled chest and how many, its priority, and Remove rule. You choose among the items you carry.
  - While you hold the controller, each of your chests with a rule near you shows a small text over it: the rule in its colour, and under it what the chest is for, such as "Iron Ingot, Gold Ingot +2", "Anything" or "Coal 64". A chest without a rule shows nothing.
  - A wright on its way between two chests shows the item it carries.
  - `/wrights storage` is still there for operators.
- **Four chests with their rule built in: Dump Chest, Storage Chest, Supply Chest and Request Chest.** Craft one from a chest with four Copper Plating around it and a marker in the top left corner: an amethyst shard, a gold ingot, an emerald or lapis lazuli.
  - Placing one sets its rule for you right away, in the net of your nearest wrightport that covers it, or else your personal net. Breaking it removes the rule and drops what is in it.
  - It holds 27 stacks and never joins into a double chest. Hoppers, pipes and comparators work as with a chest.
  - The rule cannot be changed or removed while the chest stands. What it takes, what is kept in it, its priority and its name are set as on any other chest.
  - Black, with thin cyan lines and a glowing band and diamond in the colour of its rule.
- **Chest sorting is researched.** Two projects in a new Storage part of the research map:
  - **Chest Rules** (Scout age): the Storage task on the controller, the Storage page and the STORAGE button on a wrightport. Chests you set up before keep their rules and your wrights keep carrying; only new changes wait for the project.
  - **Wrights Chests** (Ranger age, after Chest Rules): making the Dump, Storage, Supply and Request Chest, and the rule one gets when you place it. One placed without the project is a plain chest until you have it.
- **Name plates on chests.** A chest with a rule that has a name shows it on a small dark plate on its front, with a picture of what is in it and an edge in the colour of its rule. Everyone sees the plate, with or without a controller, and a double chest has one plate across both halves. The plate glows, so it reads in the dark.
  - Open one of your chests with a rule, your own or from any mod, and a bar over it lets you type the name, pick the colour of the text from the sixteen dyes, turn the glow off, and pick the picture by clicking the slot with an item. The item stays in your hand; an empty hand lets the chest pick again.
  - Without a picked picture the plate shows the first item of the chest's filter, or else what the chest holds most of.
  - The floating text above a chest no longer repeats a name that the plate shows.
- **Filters as a list.** A storage chest set to Pick now has a list. Each line is an item or an item tag, marked Take (green plus) or Not (red minus). The list is read from the top and the first line that fits an item decides. "All ingots, but not Gold Ingot" is a Not line for Gold Ingot above a Take line for all ingots.
  - In the Storage page, pick a chest and click **List** to see it. Click the plus or minus to flip a line, the arrows to move it, and x to remove it. A click on an item in the grid adds a line at the bottom; with **Not this** on, it adds a Not line at the top.
  - Click a line for an item to see its item tags with readable names and counts, such as "All ingots (14)". A click on one makes the line cover the whole item tag.
  - A line in plain words says what the list comes to, such as "Takes all ingots, but not Gold Ingot." A line that can never be reached is dimmed and says why.
  - A list with only Not lines takes everything else. An empty list takes nothing.
  - Wrights bring an item to the chest that names it exactly first, then to one that takes it by an item tag, then to one that takes it because it only has Not lines, and last to a chest that takes anything. Priority decides between chests of the same kind.
  - The quick menu of the Storage tool shows the same rules. Filters from before are kept as Take rules.
- **Sort a chest.** The bar over an open chest with a rule has a **Sort** button and a button for the way it sorts: by type (the order of the creative menu), by name (A-Z), or by count (most first). Sorting merges part stacks and lays them out from the first slot. Nothing leaves the chest and no item is changed. Each chest remembers its way of sorting. Only the owner can sort, and a furnace or other block with slots of their own kind is left alone.
- **Bigger chests.** The Dump, Storage, Supply and Request Chests have six rows now. Three are open from the start, and the new projects **Chest Space I**, **II** and **III** (Vector, Tempest and Apex age) open one more each: 36, 45 and 54 slots. The rows follow the owner, so every chest you have placed grows at once. A locked row is dark, shows a lock and says which project opens it; it takes nothing in, from you, a hopper, a pipe or a wright, and a comparator reads the open rows only. Chests from before keep everything they held. With research switched off, in creative mode or with a Creative Controller every row is open.
- **A broken chest keeps what it holds.** A Dump, Storage, Supply or Request Chest that holds anything drops as one item with everything in it: every slot, the Stack Upgrade, its label, filter, items to keep, sort order and priority. Set it down and it is the chest it was, for whoever places it. It is the same by hand, with any tool, in creative and in an explosion. The item says what is in it, does not stack, is not lost to fire, lava, cactus or explosions, never fades away on the ground, and goes into no Wrights chest, shulker box or bundle. An empty chest with nothing set drops as the plain item, as before. A chest that holds more than one item can carry cannot be broken until something is taken out. The limit is on how much the chest is to send, 18,000 bytes compressed and 90,000 uncompressed, so that a full inventory or double chest of the heaviest chest items never throws a player out of the game. A full chest of ordinary items is about 500 bytes compressed, and a chest of 54 kinds of fully enchanted tools about 1,400; a chest of long written books with different text is over the limit. This replaces dropping everything in stacks on the ground.
- The warning before a left-click removes a rule also counts what the chest keeps unused from another rule, and a label colour, icon or glow you set.
- **Carry** is a kind of job on the crew page: choose which wrights carry between chests with a rule, which go first, and which never do. With nothing chosen, carrying works as before.
- **Machine Feeding.** A new research project in the Vector age, after Chest Rules. With the Storage tool a furnace, blast furnace or smoker can have the rule **Run machine**. Its list says what wrights put in, taken from Dump and Storage Chests, about a stack at a time; with an empty list it is fed nothing. A furnace is fed only what it can smelt, and gets fuel from a list of its own: coal and charcoal to begin with, never a bucket or a tool. What the machine makes is carried to the Storage Chest that takes it. A chest cannot have this rule. The Vector age now asks for 11 of its 14 projects.
  - What a machine has made is fetched a load at a time: when a load for the wright or half a stack lies in it, or when it has stopped growing for half a minute. A wright no longer flies for every single ingot.
  - A block of Applied Energistics 2 or Refined Storage cannot have the rule Run machine.
  - A brewing stand cannot have it yet: wrights cannot put its bottles in. The Storage tool says so when you aim at one.
  - Wrights feed only machines they know: furnaces, blast furnaces and smokers, and blocks a pack adds to the block tag `wrights:machines`. A block in `wrights:not_machines` is never one. Nothing is guessed from a block's sides any more: with Mekanism that offered the rule to bins, tanks, heaters and a drive array, and a bin or tank swallowed what it was fed.
  - A bucket or a bottle with something in it is never put into a machine, whatever its list says.
  - The first item of every load goes into a machine alone and is counted. A machine that does not hold it afterwards is not fed again until its rule is set again, and Routines > Storage says so on its row.
- **Wrights never put what they carry on the ground.** A load that no chest takes, because its chest filled up, lost its rule or was broken while the wright flew, used to end on the ground by the port when you were away. Now the wright first tries another chest, then the chest it came from, and what is left waits at its Wrightport. It is saved with the world and cannot despawn.
  - The Storage page shows it in red: **Waiting at the port**, with what and how many, and a **Take** button that puts it in your inventory as far as there is room.
  - It goes out again by itself, before anything else, as soon as a chest takes it. While an item waits at the port, wrights fetch no more of that item, so it cannot pile up. A port that holds 27 stacks starts no haul at all until some of it is gone.
  - Stand by your port with room in your inventory and you are handed it. Wrights no longer fill your inventory from far away.
  - Break the port and what waited at it drops there, as what lies in a broken chest does.
- The texts over chests with a rule no longer lie on top of each other where chests stand close. The one you aim at is shown in full, and the others get room or shrink to their rule.
- A chest with a rule is looked at the moment a player closes it, so wrights know at once what was put in or taken out, also in a world with thousands of chests with a rule.
- What waits at a port is handed to its owner only as far as their inventory has room, counted before and after, in every game mode. In Creative with a full inventory it was destroyed before.
- Routines > Storage tells of what waits at any of your ports, with the port's place, also when the page shows another port or was opened from Routines.
- Routines > Storage no longer says there is no room for what a Machine takes bit by bit, such as raw iron that waits its turn for the furnace.
- The network version is now 18: the server and every player need this version.
- **Digital storage in the storage net.** A placed Wrightport whose owner has bound an Applied Energistics 2 or Refined Storage network shows it as the first row of the Storage page, with an On and Off switch and a priority. Switched on, the port's wrights carry from Dump Chests into the network and fetch from it for Request Chests, as if it were one more Storage Chest. It starts off, at the lowest priority so chests are filled first, works while the owner is offline, and is off again when the port gets a new owner. Network version 11: the server and every player need this version.
- A chest that the digital storage already sees, through an Applied Energistics 2 storage bus or a Refined Storage external storage, is no longer carried into that storage and back for ever. Wrights carry nothing between the two, a Request Chest is never filled with what lies in it, and the chest's row on the Storage page says "In the digital storage". Network version 14: the server and every player need this version. To find out, only the blocks beside the chest are read: nothing is ever taken out of a chest and put back. Loads that keep coming back some other way, as through an export bus or a pipe, are counted, and after a few of them the chest and the storage rest from each other, a minute at first and up to an hour.
- Planning hauls reads a digital storage network once, however many request lines ask about it, and keeps the answer for half a second. With thousands of kinds in the network this was most of a server tick before.
- A Wrights chest keeps an item the game cannot read, such as one from a mod that was taken out. The slot shows a question mark, nothing goes into it, and the item is back when its mod is. It follows the chest when the chest is broken and set down. Before, such an item was gone the next time the chest was saved.
- The in-game help has a new page, **Wrights chests**, about the four chests, labels, rules, sorting, Chest Space, Stack Upgrades and moving a chest.
- **Stack Upgrades.** Four new items, **Stack Upgrade I** to **IV**, each with its own project in the Storage slice (Ranger to Apex age). The Dump, Storage, Supply and Request Chests have an upgrade slot on a tab to the right of their rows. With an upgrade in it every slot of that chest holds 2, 4, 8 or 16 stacks of one kind, so a full chest with the last one holds as much as 16 large chests. A slot with more than a stack writes its count short, as 1.0k, and says the exact number when you point at it. A click takes one stack out and a shift-click as much as fits. Hoppers, pipes, other mods' storage networks and wrights fill a slot to what it holds and take a stack at a time. Sorting, the comparator and the wrights' count of free room all use what a slot really holds. The upgrade stays in while any slot holds more than the chest would hold without it, or with the smaller upgrade you swap it for.
- The Vector and Tempest ages have one project more each (Chest Space), which counts toward the goal for the next age.
- Recipes: Stack Upgrade I is a chest with four Iron Plating around it; II, III and IV are the upgrade before with four Gold, Obsidian or Netherite Plating, and III and IV also take a Resonance Crystal.
- The Ranger, Vector, Tempest and Apex ages have one project more each (the Stack Upgrades), which counts toward the goal for the next age.
- Storage filters are checked harder by the server: a picked list sent in one go is refused whole when it names an item tag the game does not have or more than 64 items and tags, a request chest takes no more than 64 lines by any way, and an item or item tag name longer than 256 signs is not read. `/wrights storage tag ... pick` has the same cap of 64 and refuses an item tag that does not exist. A long filter is now read once for each kind of item instead of once for each slot.
  - As with all research, nothing is locked in creative mode, with a Creative Controller, or when research is switched off. The Scout and Ranger ages each ask for one project more before the next age opens; an age you have opened stays open.
- A plain right-click with the controller in hand now opens a chest, barrel or other block that holds items. Before, the controller took the click. With the Storage task on, right-click gives a chest the picked rule or opens one that has the picked rule, and left-click removes the rule.
- In Spectator you can look at your chests' rules and the Storage page, but not change them.
- **A Storage page for your chests with a rule.** Open it with the STORAGE button in a placed wrightport, or under Routines > Storage in the menu.
  - Your chests: one row for each chest with a rule of the net, with its rule, its name, what it takes and how full it is. The bar turns red when a storage chest is nearly full. Show closes the menu and lights the chest up in the world.
  - Click a chest to name it, to set what a storage chest takes (Remember, Pick or Any), to find it, or to remove its rule. With Pick, click items in the grid to add or remove them. For a Keep filled chest, click an item in the grid to keep it there and set how many with minus and plus (Shift for 16).
  - The name you give a chest is also the first line of the text over it in the world.
  - + Add a chest takes up the Storage task. Priority shows each chest's number with minus and plus: wrights fill the highest first.
  - Everything you have: the items of the whole net counted together, with a search box.
  - A red line at the bottom says when something in an Empty it chest has nowhere to go, and the top right says how many wrights are carrying.

### Fixes

- A long name in the bar over an open chest is no longer drawn twice on top of itself.
- **A build far away that lacks blocks no longer slows the server down.** When its chunks were not loaded, a wright was called to it and sent back again every tick. Now it waits for the blocks like any other build.
- **Every letter can be typed in the text fields of the blueprint screens.** Before, with JEI installed and the mouse over an item in its list, some letters did something in JEI instead, such as A for a bookmark or R for recipes.
- **A Dump chest you fill twice is emptied to the last item.** Before, wrights could stop with a few items left when you had taken the same items out of AE2 or Refined Storage in between. They thought the network was sending them back, and let the chest rest for a minute or more. Closing the chest now ends that rest.
- **"Ready" means that a wright can go now.** Before, wrights in a port without power were counted as ready too. Now the pages say for example "3 ready, 1 at work, 1 without power", and the wright itself says "No power".
- **One wright without power no longer stops the whole job.** Before, when one port ran dry, all the wrights on the job flew home and out again, over and over, and nothing was done. Now only that wright goes home to charge. The others do its blocks too, and the job says "1 of 3 wrights is charging". It comes back when its port can pay for eight blocks, or for all that are left.
  - When all the wrights on a job are without power, others that may go and have power take over. If there are none, the job waits and says that it needs power.
- **A job no longer goes to a wright without power when another can go.** The best wright whose port can pay for the blocks takes it. When all of them are without power, the job waits in the queue, says "Apex is without power. Charge its wrightport", and starts by itself when there is power. A job for only the wrights you picked waits for them in the same way. Work that costs nothing, as in Creative or with a running Fusion Core, never waits for power.
- **Nothing is lost when your inventory is full in Creative.** Before, wrights you took out of a port were gone, with their names and modules. Now those with no room stay in the port, and you are told why. The same went for modules, fuel and upgrades taken out of a personal port with Shift, written blueprints and folders, blocks an undo pays back and empty buckets: they now fall at your feet, as in Survival. Shards from a harvest stay with the job until there is room.
- With a full inventory you can swap a wright's module with one from a storage chest. The old module goes into the chest the new one came from.
- The help lines over the hotbar are no longer cut on a small screen: a long line goes on below. "Changed to …" and the Ctrl help no longer run in behind the hotbar.
- With the Storage tool, the names of the rules stand over your hearts, and the box with the chest's name no longer lies on what you aim at.
- In Spectator you can no longer start, pause, stop or undo a job, scan for ores, place or dig with the mirror, change, save, load or delete a blueprint, or put a module in a wright from the module list. You can still look at everything.
- A job you started goes on when you switch to Spectator. Before, the wrights skipped every block that was left. It goes on as in the game mode you came from: still free if you were in Creative, still paid for if you were in Survival. This also holds when the server puts you in Spectator as you log in.
- **A job waits while you are in Adventure mode.** Before, it skipped every block that was left and said it was done. Now the wrights fly home, the job says "You can't build in Adventure mode", and it goes on by itself when you can build again. The same goes for Undo.
  - With a tool in your hand that may break some blocks in Adventure mode, the wrights dig those and wait with the rest.
  - A standing order that waits now says the real reason, for example Adventure mode or which wright it waits for. Before, it said that all wrights were busy.
- The lesson card and the list of controls no longer lie on top of each other.
- A Research Lab, a Basic Research Lab or a Wrightport no longer crashes the game when you open it in Spectator. You can look at the screen there, but not change anything in it. In Spectator you cannot move wrights between jobs either.
- Dedicated servers can start without loading the client configuration. The client no longer forces the game window into focus on startup.
- Flight and recovery keep a higher-tier chassis when its fitted parts are lower-tier. Older wrights with Basic parts migrate to Scout. Partially assembled new wrights stay docked.
- Cable transfers mark the port for saving. High-capacity gauges and large refunds use safe arithmetic.
- Research labs keep the last project in a full queue when you switch tasks.
- Hangar bulk upgrades count the actual rotors needed. Pending digital deliveries preserve names and can be cancelled without interrupting another player's delivery.
- Hangar deliveries use the original storage link and the exact wright variant ordered. Changing the link stops delivery. A duplicate request shows a message and leaves the first order intact.
- The Info page counts all listed items in a single pass through digital storage.
- Job queues keep their order after a restart. Shape crews remember cells finished out of order. Older jobs recheck cells whose progress was never saved.
- Undo and Redo use available crews. Pasting over a matching container leaves its contents intact, and mining skips previously denied blocks.
- Moving or saving a blueprint to the global library keeps the copy in this world when the global file cannot be written.
- A storage link goes offline if its dimension is missing. It can no longer connect to a different network at the same coordinates. Refined Storage deposits use the amount the network accepted, including items routed directly to a crafting task.
- A cancelled placement restores the original block and returns reserved materials and energy. Survival Exchange undo now requires the original item if the old block was harvested. You can retry after restocking.
- The global blueprint library protects the previous backup during recovery. It keeps pending changes in memory when the file is busy and retries on save, reload or server shutdown.
- Global preserves designs that use blocks missing from the current modpack. Independent edits from separate instances are merged when saving.
- Holograms share a single display limit and favor nearby blocks. Large Shape previews no longer hide subsequent path previews. Client session data is cleared when disconnecting.


### Earlier progression changes from the 0.3.1 development build
- **Build tools are researched.** Only **Place** (To me, Bridge, and Stairs) works from the start. The other Build tools are new projects under Controller in the Research Lab:
  - Shape (4 samples) leads to Exchange (6). Blueprints (6) leads to Mirror (10).
  - Locked tools stay in the Shift list and the B menu, marked as needing research, but you cannot pick them or open their pages. The controller switches to Place if the tool it was on is locked.
  - The Blueprints page is locked too, so your library opens again once you research Blueprints. Nothing in it is lost.
  - This applies to worlds that already exist: Shape, Blueprints, Exchange, and Mirror stop working until you research them. Jobs already running carry on.
- **Wrightport upgrades replace tiers.** Wrightports and Personal Wrightports no longer have Mk I–III tiers or upgrade kits. Each one has two upgrade slots instead, for **Energy Upgrades** and **Wright Bay Upgrades**. Upgrades stack in their slot, and research sets how many of each one port takes.
  - With no upgrades, a port holds 4 wrights and a quarter of `portEnergy` (250,000 FE by default). Each Wright Bay Upgrade adds one bay. Each Energy Upgrade adds an eighth of `portEnergy`, so six give the full store.
  - Research: Energy Upgrades I–III and Wright Bay Upgrades I–III let one port take 2, 4 or 6 of each.
  - To fit upgrades, put them in the upgrade slots in the hangar, right-click a placed Wrightport with them, or right-click them onto a Personal Wrightport in your inventory.
  - All three module slots of a Personal Wrightport are open from the start.
  - The server config `personalBaysMk1`–`Mk3`, `personalEnergyMk1`–`Mk3` and `personalModulesMk1`–`Mk3` is gone.
- Old ports, kits and research carry over:
  - A Mk II or Mk III port gets the upgrades its tier stood for.
  - Upgrade Kit Mk II becomes an Energy Upgrade, and Upgrade Kit Mk III becomes a Wright Bay Upgrade.
  - Finished Wrightport Mk II or Mk III research counts as the matching upgrade levels.

## 0.3.0

### Features
- **Mining mode.** The controller has a new main mode beside Build: hold Ctrl+Shift and scroll to Mining, or open the Mining page in the B menu. Wrights mine one block per action and need no pickaxe yet.
  - **Quarry** digs a box into the block face you aim at. Set width, height, and depth on the Mining page, or Ctrl+scroll for depth. A red outline shows the dig before you right-click. Up to 64 blocks on a side and 32,768 blocks per job.
  - **Dig with me** keeps a tunnel open in front of you as you walk. Right-click switches it on and off, and Ctrl+scroll sets how far ahead it clears.
  - Void mined blocks destroys what is dug instead of returning drops.
  - Fluids, unbreakable blocks, and blocks that store items or settings are left alone.
  - Server owners can turn the mode off with `mining` and change the size limit with `maxMineBlocks` in `wrights-server.toml`.
- **Controller modules.** The Wright Controller has three module slots. Right-click a module onto the controller in your inventory to fit it. Right-click the controller with an empty cursor, or click the module in the Modules slots on the Mining page, to take it out. Modules stay on the controller item.
- **Scanning Module** and **Find ores.** With the module fitted, Mining mode gets a third style. Right-click sends a pulse that outlines every ore within 24 blocks through the rock, each ore in its own colour. Right-click again and wrights mine the marked ores.
  - A pulse costs 20,000 FE from the energy items you carry. The marks last five minutes, and each one goes when its ore is mined, so one scan can feed several jobs.
  - Dig a tunnel to each vein (Mining page, or Ctrl+scroll) also clears a path 1 wide and 2 high from where you stand to each vein. It is off by default, so wrights take only the ore.
  - Any block in the `c:ores` tag counts, so modded ores are found too.
  - Server config: `scanning`, `scanRadius`, `scanMarkSeconds`, and `energyScan`.
- **Creative Wright Controller.** A controller with no recipe, from the creative tab or a command. While it is in your inventory, wrights spend no Forge Energy and no blocks in any game mode, and it has every module built in. Hangar purchases still cost items.

- **Personal Wrightport tiers.** A newly crafted Personal Wrightport is Mk I, and two upgrade kits raise it to Mk II and Mk III. Right-click the kit onto the wrightport in your inventory, Mk II first. The wrightport keeps its wrights, parts, charge, and modules.

  | Tier | Bays | Buffer | Module slots |
  | --- | --- | --- | --- |
  | Mk I | 4 | 250,000 FE | 1 |
  | Mk II | 6 | 500,000 FE | 2 |
  | Mk III | 10 | 1,000,000 FE | 3 |

  - The hangar shows a lock on the bays the tier does not have yet, and a panel beside the inventory shows the tier, its bays, buffer, and module slots.
  - Server config: `personalBaysMk1`–`Mk3`, `personalEnergyMk1`–`Mk3`, and `personalModulesMk1`–`Mk3`.
- **Generator modules.** Three modules charge a Personal Wrightport's own buffer while you carry or wear it. They go in the Modules panel beside the inventory in its hangar: drop one on a slot, or Shift-click it in your inventory. A wrightport takes one of each kind.
  - **Solar Module** makes 10 FE per tick in daylight under open sky, and half that in rain.
  - **Fuel Generator Module** makes 40 FE per tick from anything a furnace burns, loaded in the hangar's Fuel slot. It stops burning when the buffer is full, so no fuel is wasted.
  - **Kinetic Charger Module** makes 25 FE for every block you walk, sprint, swim, or glide. Riding and teleporting do not count.
  - Server config: `solarEnergyPerTick`, `fuelEnergyPerTick`, and `kineticEnergyPerBlock`. Placed wrightports take no modules.

- **Research.** Mining mode, controller modules, the Scanning Module, the Personal Wrightport's module slots and generator modules, and its upgrade kits now start locked. A **Research Lab** unlocks them one project at a time.
  - Craft a Research Lab and place it. It works for the player who placed it. Put **Research Samples** in its slot, pick a category, and click a project in its tree. The lab uses up one sample every 15 seconds and counts it towards that project.
  - The lab opens on three picture buttons: Controller, Wrights, and Wrightports. Each one shows how much of it you have researched and how many projects you can start, and opens its own tree. Tabs above a tree lead to the other two, and clicking a project in the queue shows it in its tree. Research Samples are outlined in your inventory there, and other items are faded.
  - One lab works on one project. More labs research faster: they can share a project or take one each. A lab keeps working while its owner is away, as long as its chunk is loaded, and hoppers can feed it.
  - The tree: Mining (4 samples) and Controller Modules (4) lead to Scanning (12). Wrightport Modules (4) leads to Solar Module (6), Kinetic Charger (6), and Fuel Generator (8). Wrightport Mk II (8) leads to Wrightport Mk III (16). A project cannot start before the ones above it are done.
  - A locked item cannot be crafted by a player: the result slot stays empty, and the item's tooltip names the project. A locked feature does nothing, even with an item someone else made. A machine that crafts with no player at it can still make the item.
  - Research is per player. Creative mode and the Creative Wright Controller skip it.
  - Operators can use `/wrights research grant <players> <project|all>` and `/wrights research revoke <players> <project|all>`.
  - Server config: `research` turns it off and unlocks everything, `researchSampleSeconds` sets the time per sample, and `researchCostPercent` scales every project's cost.
- **Job credits.** Every player has a pool of job credits, so one player cannot keep the server busy with giant jobs without a pause.
  - The first 256 blocks of every job are free. After that, each block a job places, mines, or swaps costs one credit.
  - A full pool holds as many credits as the largest job the server allows (`maxBlocks`), so one job of that size costs exactly one pool.
  - An empty pool refills in 24 hours of server time, also while its owner is offline.
  - When the pool is empty, jobs past their free blocks stall and the crew flies home. They carry on by themselves once the pool is one hundredth full. The job card reads "Stalled · no credits".
  - The Jobs page shows how full your pool is. Hover it for the exact numbers.
  - Creative mode, the Creative Wright Controller, and undo cost no credits.
  - Server config: `jobCredits` switches it off, `creditPool` sets a pool size of your own, `creditRefillMinutes`, `creditFreeBlocks`, and `creditCrewPercent`, which adds a surcharge for each extra wright on a job and is 0 by default.
- **Working-job limit.** At most 16 of one player's jobs can have wrights at once (`maxWorkingJobs`). A job started past that waits in the queue until another one finishes, or is refused when queueing is switched off.

### Changes
- **Block picker.** Typing in the search jumps to All (clearing it goes back to the tab you were on), each tab shows how many blocks it holds, a slot beside the search picks the block you are looking at in one click, and the Selected tray says that right-click removes a block. Coordinates in mining texts are written with commas, and clicking the drop-chest line shows the chest in the world.
- **Link is now Link / Bind, and binds chests.** Right-click a chest or other container in Link / Bind mode to bind it, the same as Bind inventory: builds take blocks from it and mining drops go into it. The aimed and bound chest are outlined. Bind on the Info page's Supply chest card now switches the controller straight to Link / Bind.
- **Shorter Shift list.** Shift+scroll shows Build, Blueprint, Exchange, and Mirror, and only the next level under the one you are in: Shape, To me, Bridge, and Stairs, or New template and Use template. Shape forms, Stairs up or down, capture style, Exchange forms, and Mirror Blocks or Blueprints stay on Shift+right-click. Bind inventory stays on the Info page.
- **One Shift menu.** Holding Shift in any mode shows every main mode (Build, Mining, Jobs, Info, Link). The mode you are in opens to show its tools underneath: Build lists Shape & Place, Blueprint, Exchange and Mirror; Mining lists Quarry, Dig with me and Find ores. Shift+scroll walks the whole list: past the last tool of a mode it goes on into the next mode (its first tool going down, its last going up), and Jobs, Info and Link are one step each. Ctrl+Shift+scroll still jumps straight from mode to mode. Build's first group is now called Shape & Place, so it is not confused with the Build mode above it.
- **Mining rebuilt into two groups.** Dig: Quarry, Tunnel (was Dig with me), Stairs down and Stairs up. Ores: Scan and Mine ores (was one Find ores mode). The Ores group needs a Scanning Module and shows why when it is locked.
- **Stairs.** One click digs a staircase from your feet in the direction you face, one block up or down per step. Ctrl+scroll changes the steps; width and headroom are in the quick settings. The preview outlines each step.
- **Scan and Mine ores.** Scan only scans and shows every marked ore. Mine ores shows the vein you look at, and right-click queues wrights for that vein alone (it says to Scan first when nothing is marked). Veins wrights are working on blink, and Shift+right-click → Cancel all ore jobs stops them all. With the tunnel on, the wrights dig the whole tunnel before they start on the vein. Other modes hide the marks. Sneak+right-click no longer scans.
- **Mining quick settings.** Shift+right-click in any Mining mode opens a small menu: pick the mode, its size, Stairs up or down, the Mine ores tunnel, Void, and the drop chest.
- **Drops go to the bound chest.** Mining (and Mirror mining) puts drops in the chest bound with Bind inventory, the same one builds take blocks from. Bind it from the Mining quick settings, or choose Use inventory. The HUD says where drops go.
- **Halts when storage is full.** When the bound chest and your inventory have no free slot (and no digital network is bound), a mining job docks its wrights, shows a "storage full" toast and the Jobs list says Halted. It carries on by itself once there is room.
- **Controls list.** When you take out the controller, a small Controls list shows the hotkeys for what you are doing (Hold Shift, Shift+scroll, Ctrl+Shift+scroll, Hold Ctrl, Shift+right-click, the menu key, …) for 5 seconds, then fades. Using one of those hotkeys brings it back. It makes room when the Shift or Ctrl panel opens, and moves aside or shrinks so it does not cover the mode help. Options → Messages → Controls list turns it off.
- **Look or Anchor.** Look is not its own Build tool. On Shape and Exchange, Shift+right-click chooses Look or Anchor (the same choice is on that tool's page). Look builds where you aim. Anchor builds on the saved world point, or asks you to set one. It stays on Look unless you already had Anchor on.
- **Stairs and bridge.** Stairs places a real staircase ahead of you. Up or Down, on the Place tweak, rises from your feet or steps down. Bridge still has Keep blocks / Replace.
- **Menu rebuild (clean industrial).** Shared steel panels with a title plate, copper accents, and cyan for whatever is selected. Tool pages fold advanced settings away; hover a dotted label for its tip instead of a `?` box. The left menu is grouped (Build / Mine / Crew / More), Use/Build is the primary button, and a first-open Start here card walks through hold controller → pick a tool → Use. Options → Messages can show the card again.
- Research applies to worlds that already exist. Until you research them, Mining mode, fitted modules, and generator modules stop working. A wrightport keeps the tier it has, and nothing is removed from any item.
- Fabricator Heads now draw more energy per block the higher their tier (Scout +10% up to Apex +80%), and no Power Core covers it. A wright with Apex in every slot pays 135 FE to place a block instead of 75. Basic wrights cost the same as before.
- A Personal Wrightport you already own counts as Mk III and loses nothing. Only newly crafted ones start at Mk I.
- Creative, JEI and a plain Personal Wrightport default now hand out Mk I, and JEI lists Mk I, Mk II and Mk III as separate rows. A port with no tier written on it (from before tiers) still reads as Mk III.
- Personal Wrightport upgrades and controller modules can be done in a crafting grid (and show in JEI): Mk I + Upgrade Kit Mk II → Mk II, and the same for Mk III; controller + module fits the module; controller alone takes the last module out. Inventory right-click still works.
- `portEnergy` in the server config now sets the placed wrightport's buffer only. The personal wrightport's buffer comes from `personalEnergyMk1`–`Mk3`.

### Fixes
- **Several stalled Shape/Exchange jobs only the first one resumed.** A job waiting on items kept its docked crew claimed, so later stalled jobs with free blocks never got wrights. Docked waiters are released like blueprint stalls, overlapping FIFO no longer blocks a later job that can pay, and lending works for Shape/Exchange too.
- **Shape and Exchange jobs with a block you did not have flew out and home forever.** The fill mode chose a block without checking stock, the placement failed, the wright flew home, and the job sent it straight back because another of its blocks was in stock, with a "Job stalled" toast each time. Each cell now has its own block, fixed when the job starts, and Materials needed, the ghost and the wrights all use the same plan. Wrights place the cells whose block is in stock and leave the rest in the job. A missing block is not swapped for another one. When only those cells are left, the job stalls until their block arrives and a wright is free, the same rule blueprint builds follow. Priority still moves to the next block in its list when one runs out, since that is what Priority means.
- **Block picker tabs picked a block.** Clicking Recent, Inventory or All also picked the block under it in the top row, and the tab did not change, so Inventory looked empty. Tabs now only switch tabs.
- **Scanned ores did not show through the rock.** The marks only drew through blocks when another outline (such as a mining job) had drawn earlier in the same frame. They now switch off the depth test themselves, so Scan shows every mark and Mine ores shows the aimed vein with no job running.
- **A mining job started while the wrights were busy stalled for "missing items" and never began.** A waiting mining job counted the blocks it was to break as materials it needed. Now it takes free wrights, or ones flying home, like any other job.
- A shape job's hologram shows every cell at 90% size, the same as the aim preview. A 3×3×3 cube no longer loses a face when the job starts.
- Shape jobs with Queue builds on queue again when you start another build while one is already flying — including over the same ground. They start when the first job finishes or a wright is free, instead of saying "Could not start the shape job".
- A wright already on a job stays there. The next build waits in the queue instead of taking that wright, and the "Press B for blueprints" line no longer hides the queued message.
- Place → To me and Bridge now respect Queue builds. A second path waits on the job list instead of being dropped.
- A wright that finishes a job flies straight to the next queued job instead of docking at home first.
- Wrights leave every job the same way. When a job finishes, an undo finishes, or you stop or remove a job, they fly straight to the next queued job they can take, and go home only when there is none. Before, only a finished build did this. Undo always went home first, and stopping or removing a Shape, Exchange, or Place job made its wrights vanish.
- A wright that flies straight on now passes the same checks as one starting from home: its home reaches the build, its supply is ready, and it can pay for the work. It no longer flies to a job it cannot start and then back home.
- A wright that flies on to a job that already has wrights joins them instead of replacing them.
- A wright already flying home turns around when a queued job can use it, instead of docking first and flying out again. This covers a wright sent home after waiting for blocks, after idling on site, or by a job that finished after it had left.
- Mirror Blocks and Mirror mining follow Queue builds like every other tool. Before, Mirror Blocks always queued and Mirror mining never did.
- Quarry, Find ores, and Mirror mining queue only when Queue builds is on, and wait on the list for Forge Energy instead of flying out and straight back. Dig with me always queues its next stretch behind the one before.
- Bridge leaves existing blocks in place. Shift+right-click Bridge and choose Replace to build over them. A path with nothing empty to fill is not queued.
- Shape, Place, Blueprint, Exchange, and Copy keep a world hologram while the job is building, the same block ghosts, yellow outline, and blue pin as the aim preview. A queued job uses the queue outline color. Quarry, Dig with me, and Find ores queue when Queue builds is on and the ground is already busy.
- Ghost blocks are 90% of a block and sit in the middle of the cell. Each cell that will be built shows the block that goes there, including grass and other replaceable blocks. Larger builds no longer leave a hole on every other cell.
- Mirror with 2 copies on an anchored face is a true mirror again. The copy is reflected through the middle of the anchor on the clicked face's axis, with stairs and facing flipped, instead of turned half a circle. 3 or more copies still go evenly around the anchor.
- Mirror keeps Blocks or Blueprints when you scroll back to it or pick up the controller again. Before, it always went back to Blocks.
- Use template no longer builds mirrored copies when Mirror was last set to Blueprints. Only the Mirror tool mirrors a blueprint.
- Mirror Blocks places on grass, snow, and other replaceable blocks, and stacks slabs, the same as a normal place. Replace blocks still only decides whether the copies may overwrite blocks.
- Mirror in Axis mode with X and Z both on also mirrors over the diagonal. A block in line with the anchor gets a copy on all four sides instead of only the opposite one, and a block off the line gets eight, with stairs and facing turned to match.
- Mirror jobs and finished jobs no longer leave blue anchor pins in empty air. A mirror job's anchor was only the corner of the box around its copies, and finished mirror jobs kept their pins along with their block marks. Only a live job with a real anchor shows a pin.
- Info mode names every job anchor pin and every scanned ore mark, the same as ghosts, wrights, and wrightports.
- Mirror set to 1 copy no longer says the copy lands on the build itself.

## 0.2.0

### Upgrading from 0.1.8
- The old Speed and Operations upgrades are replaced by wright parts. Existing upgrade items turn into the matching Rotor Assembly or Fabricator Head.
- Wrightports now run on Forge Energy. A newly placed wrightport starts empty, so charge it before its first job. Server owners can turn energy off in `wrights-server.toml`.
- Manage left the controller's mode scroll. Press B to open it from the menu.

### Features
- **Wright parts.** Every wright has three slots: Rotor Assembly (flight speed), Fabricator Head (actions per tick and reach), and Power Core (energy efficiency). Each comes in five tiers: Scout, Ranger, Vector, Tempest, and Apex. Fitted parts show on the flying wright and its item icon.
- Wright items keep their parts. Right-click a part onto a wright item to fit it, and hover a wright to see its flight speed, actions, and energy per action.
- **Forge Energy.** Every block a wright places, mines, swaps, or voids costs FE from the wrightport that launched it. A placed wrightport holds 1,000,000 FE and takes power from cables on either half. A personal wrightport draws from the batteries you carry, and fills from a wireless charger such as Mekanism’s chargepad.
- Six charge bars on both wrightports and on their items fill and turn red, yellow, then green. Jade shows the stored energy.
- **Hangar.** Right-click a personal wrightport (from your hand, inventory, or Curios) or a placed wrightport to open a textured hangar with ten bays, the three part slots, and your inventory below.
  - Click an empty bay to add 1–10 wrights, or All that fit, from your inventory or a linked network, with an option to craft them.
  - Shift-click or drag wrights and parts in from your inventory. Right-click or Shift-click a wright to take it out.
  - Click an empty part slot to fit the best tier you have. Click a fitted slot to take the part out.
  - Mark several wrights and use Upgrade marked to set a tier per slot, upgrade everything to the best parts on hand (optionally crafting from digital storage), or strip all parts.
  - A tip strip confirms every change: green when a part goes in, orange when one comes out, red for warnings.
  - JEI sits beside the hangar.
- New wrights fly in from the sky and dock through the wrightport’s spiral iris hatch. Watch docking (Options) switches to third-person while they land, then reopens the hangar.
- Placed wrightports get Boundary and Bind Chest buttons: bind a supply chest inside the boundary, with a five-second chest highlight. Personal wrightports get a Boundary toggle that shows how far your wrights reach around you.
- **Stall notices.** When a job runs out of items or energy, a toast says why and how many wrights flew home. The job shows Stalled · missing items or Stalled · no energy until supply returns, then resumes on its own.
- **Jobs History** window: a scrollable event log with size, blocks, duration, anchor, and start and queue details.
- − and + on job cards change how many wrights a job may use.
- Personal crews dock home when you fly out of range, with a toast, and rejoin the job when you come back.
- Manage lists each wrightport’s wrights with their parts and status (Home, In flight, On a job) and has Send home.
- Shape Square and Box get Equal sides. Exchange Circle gets a Floor / Wall mount.
- Options: minimum Job done toast length, and Watch docking.
- Help rewritten for 0.2.0, with new Wrights at work, Wrightports, Hangar, Parts & tiers, and Energy pages.

### Changes
- Every model is rebuilt in a 3D drone-part style. The placed wrightport is now a two-block tower. In-world wrights are a little smaller.
- B opens the menu on the page for your current controller mode, and otherwise on the last page you used.
- The controller remembers its last mode and tool across restarts and hotbar swaps. A new controller starts on New template with Box.
- Round shapes are sized by Diameter instead of radius.
- Place, Mirror, Shape, and Exchange only arm from Build, so browsing their pages no longer changes the controller mode.
- A centered Need setup banner shows when a mode is missing a vital option.
- Wrights from a placed wrightport take blocks from that wrightport’s chest and network instead of your inventory. Shape jobs respect Queue builds and wait for materials.
- Jobs that only “finish” with nothing to change show a short mid-screen tip instead of a toast.
- Wrights GUIs shrink at GUI scale 4 and up. Long item tooltips wrap. FE amounts show in white.

### Optimizations
- Wrights work from a hover point and handle a whole burst of nearby blocks at once, instead of flying to every block. Paste, mine, undo, Shape, Exchange, and Place all use it.
- Small shapes use predefined 3×3×3 stands: a sphere is one hover, a 6×6 floor is four.
- Big jobs split into shares. A wright that finishes moves over to help the busiest share, so crews finish together instead of standing by or building one-block lines.
- Large Shape crews split into strips so wrights stop piling onto one cell.
- Exchange skips launching when every cell already matches.
- Server caches clear between worlds, and wrightport traffic scans are throttled.

### Fixes
- The shared blueprint library is written atomically with a backup, and no longer overwrites blueprints saved by another Minecraft instance.
- Pasted blueprints have a cap on how far they may decompress.
- AE2 / RS craft state resets between worlds.
- A job that runs out of items no longer keeps showing Running with 0 wrights. Every wright is recalled and none freeze mid-build.
- Idle wrights with nothing left to do fly home instead of searching forever.
- Leftover shape cells finish instead of leaving the crew one block short, or stuck trading shares at the end.
- Exchange Wall wire boxes stand upright again. Wall circles no longer start empty jobs, and short beams no longer crawl at the end.
- Hanging sand stays put during blueprint undo, the same as during paste.
- Highlighting a huge job no longer washes out the view, and the guide line shows for five seconds.
- Adding wrights from Manage no longer pulls wrights off running Shape jobs.
- The B menu stays open when Resume re-arms the last build.
- The wrightport is pickaxe-mineable and drops correctly with its wrights, name, and energy.

## 0.1.8

### Features
- Place build mode: Look, To me, and Bridge. Look forms cover Floor, Wall, Pillar, Beam, Circle, and Stairs.
- Place Circle Mount (Floor / Wall), Left/Right rotate for Floor, Wall, Beam, and Circle, and Void on Bridge / Stairs paths.
- Bridge and Stairs path offset, width, and To me width/height (1–12), with a clear ON/OFF banner while a path is armed.
- Exchange tool with Floor / Wall / Pillar / Beam / Circle forms, Match look, Similar blocks, silk touch, and Void that only suppresses returned drops.
- Shape, Exchange, and Mirror Shift+right-click quick tweaks; middle-click picks Shape and Exchange materials.
- Configurable wrights per Shape / Exchange / Place job (shown under Build Mode); unfinished jobs and finished history caps in config.
- Help as its own left-nav page; mode title above the hotbar by default, with timed helper tips for every controller mode.
- Wrights show the block they are carrying under them for place, mine, and exchange.
- Manage closes while new wrights fly in to dock, then reopens when the last one lands.

### Changes
- Shape sits under Exchange in the menu and controller; form presets replace the old 3D Exchange shapes.
- Equal sides defaults on for Floor and Wall; Pillar / Beam default length is 5; plates default to a 3×3 footprint.
- Jobs cards show mode, detail, size, and block count more tightly; finished cards show the job source.
- Shorter HUD tips; Ctrl/Shift mode menus can sit beside the hotbar from Options.
- Mirror gets a Shift+right-click Blocks / Blueprints quick tweak.
- Departing wrights leave from a random height above home; Manage-add dock-ins come in from high up.

### Fixes
- Bind inventory HUD tip no longer shows the pick-blueprint line.
- Shape undo works again for creative and void Shape jobs.
- Shape / Exchange / Mirror anchor wires stay one block and no longer resize when Ctrl+scroll rotates a shape.
- Creative middle-click pick is cancelled while the controller is in the main hand.
- Two-corners New template keeps both pins when you re-click after Cancel.
- Job flight works again; the Manage dock-in path only runs when adding wrights.
- Stuck-block wait tooltips show for every job kind.
- Bottom HUD sits cleanly above the health and hunger bars.

## 0.1.7


### Features
- Shape build mode under Mirror: pick a kind, materials, and hollow option, then place with look aim or an anchor.
- Weighted shape materials with Random, Priority, and Order fills, a batch picker, and a spinning preview that shows mixed fills.
- Shape Anchor section with a Change screen, live nearby-block preview, look-mode snap lock, and Set under me.
- Selectable AABB pivot for look and anchor placement, with frame and pivot drawn in the menu and in the world.
- Square (Width×Height), Box (Width×Depth×Height), equal-Size Cube and Rectangle, Circle by diameter, and rings that can grow into a torus.
- Split shape Plane into Axis and Rotation for every kind; rotate holograms with Ctrl+scroll in the world (relative to facing / around the pin like blueprints).
- Large shape boxes (default max axis 512 / maxBlocks 512³) with streaming placement — no full BlockPos list at launch.
- Configurable shape air-snap offset (Options) so look-at-air previews sit clear of the player.
- −/+ beside each shape dimension slider; hold-drag the track; click the value to type. Shared Ctrl/Shift/Alt step scale on all +/- controls.
- Undo the last finished build with Ctrl+Shift+right-click.
- Rotate build templates with Ctrl+scroll; hold Ctrl for resize and rotate help.
- Drag plain blocks from JEI onto shape Pick blocks.
- Server caps and feature toggles for Shape builds.

### Changes
- Shape menu preview stays fixed on the right; only the options column scrolls. Size and block count sit above the sample (Preview / size / blocks, blue size text).
- Height slider only appears for shapes that use it; slider labels follow the kind and Axis.
- Look-mode shapes pin to the chosen AABB pivot; Void blocks replaces the old Replace / Clear first pair and also clears fluids.
- Line became Box; Cube is a single equal Size again (width/depth/height labels when a prism needs them).
- Remember controller mode and build sub-tool across world rejoin.
- Job time left freezes while paused or stalled and keeps the last estimate.
- Shared copper pivot marker for shape, build, and mirror anchors.
- Fit menus to the window at high GUI scale; short screens scroll place/edit and New blueprint overflow.
- Jobs list nests Working and Finished scrolling; Manage list gets a border and scrollbar.
- Jobs and Manage mutate actions stay disabled without a controller; Add stays off when nothing can be added.
- Restrict shape Pick blocks to plain non-NBT cubes; Confirm renames the old Add action; material weights cap at 999.
- Format block counts with thousand separators; section headers versus field labels are standardized.
- Large shapes and blueprints sample or wire-box preview instead of freezing the client.

### Fixes
- Shape builds no longer OutOfMemory on huge solids; cells stream during the job instead of materializing millions of BlockPos.
- Jobs card buttons no longer ignore clicks on large Waiting builds; the hold-controller warning draws on top of the Jobs card.
- Large jobs stay responsive: settled-cell checks are O(1), and crew scans plus holograms are capped.
- Shape ring thickness stays independent of size; tipped shapes yaw around world up so tips swing N/E/S/W.
- Shape pivot “Middle of shape” no longer overlaps Done; Anchor point layout and live preview are tightened.
- Info stock tooltips no longer cover the rows; Mirror no longer overlaps Close; Materials sits on the Build/Close row when the detail card is short.
- Shape menu no longer crashes on B; preview frame vertical edges and mesh alignment are fixed.
- Nearest-to-player ghosts stay cheap; million-block shape ghosts are no longer rebuilt every frame.

## 0.1.6

### Building
- Wrights stay on site until the job is finished, and available crew counts stay accurate.
- Idle helpers spread across different blocks instead of stacking on one cell.
- Nearby unfinished blocks are preferred once a wright is already on site.
- Falling blocks like sand hang in place during a paste, the same way worldgen can leave them floating.
- Cactus and sand no longer loop forever on impossible plant cells.
- Mirror mine and mirror place only run while the Build mirror tool is selected.

### Crew
- Hovering a wright shows its current block, next block, and why it is waiting.
- Blocks held for later are listed separately from permanent skips.
- Crew progress counts are fixed, and idle wrights keep helping or return home.
- Creative manage can jump straight to any higher tier with only that upgrade.

### Menus
- Placement and blueprint edit share the same tighter layout, with location, size, and anchor side by side.
- Add layer inserts an empty layer in one click.
- Import and export copy to and paste from the clipboard on purpose, show what is being exported, and no longer stack conflict buttons on top of each other.
- Empty load-from-item messages wrap onto separate lines instead of overlapping.
- The block picker stays open while editing a library blueprint even if the controller is not held.

### Performance
- Wright flight is smoother because blueprints are no longer fully scanned every tick.
