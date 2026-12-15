### Demon Beta – the remaining Skyblocker displays in the Demon look

- Status bars (health, mana, defense, XP) in glass – switch between Demon and Skyblocker in `/demon` → Settings
- Crystal Hollows map with a glass frame and round waypoint dots, powder mining tracker as a clean list
- Glacite cold: soft frost edge plus a movable Cold widget
- Slayer boss bar, event notifications, quick nav tabs, fancy crafting table and chest value in glass
- Corpse profit, waypoints and speed preset screens with a glass backdrop and glass buttons
- New **RNG Meter** page: Slayer (while slaying / always), Catacombs F1–M7 (pick your floors, in the dungeon / always), Crystal Nucleus (only in the Crystal Hollows), Frozen Corpse (only in a Glacite Mineshaft)
- Credits: thanks to SkyHanni for the RNG Meter idea
- **Dungeons are back** (without solvers, glow through walls and auto messages) – your old Skyblocker dungeon settings are taken over once

- Back (with your old Skyblocker settings, taken over once): essence cost, Jerry timer, Dwarven Mines commissions/Fetchur/Puzzler/carpets, block breaking animation, Rift, End (mute Endermen, protector, Zealot kills)
- Slayer boss bar can be moved and resized (`/demon` → Slayers → Boss bar · Move)
- RNG Meter "Always" for Catacombs also works for a floor you only looked at in the RNG Meter menu
- **Minecraft 26.3:** from now on every release has two jars – `…-mc26.2.jar` and `…-mc26.3.jar`
- **Demon 61:** dungeon map and party finder in glass (switchable in Settings), container value panel next to backpacks/ender chests (worked out by itself), chest profit and Croesus panels, accessories and museum helpers in glass, popups (item value, key I) and the shortcuts / status bar / title settings screens in glass
- **Demon 62:** clean-up – Skyblocker's profile viewer is out (no `/pv`, no download at start), commands of left-out features are gone (tips, calculator, chat rules, egg finder, reparty, dungeon solvers, room preview, garden, fairy souls, Diana, relics); the 26.3 branch now also gets Skyblocker's 26.3 fixes automatically
- **Demon 63:** the Demon menu shows Skyblocker's loose options too (Fancy Party Finder, Croesus Helper, Museum Overlay, Anvil Helper … under "More options"); grey-zone loose options (starred mob glow/boxes, class glow, blood camp helper) are now reliably off; RNG Meter widget no longer runs over its bar; value panel shows counts, updates as soon as items arrive and prices Bazaar items like Brain Food and Daedalus Stick
- **Demon 64:** Slayer RNG Meter counts exactly (T3 100, T4 500, T5 1,500 XP – no "~"), reads Hypixel's meter line before other mods can hide it, and still counts a boss if that line doesn't come
- **Demon 65:** Edit HUD – the HUD is the same on every island, the Tab list is set per island (island picker at the top, "Copy to all islands"); bigger fold button
- **Demon 66:** the island picker is a dark window in the middle, everything behind it dimmed and not clickable
- **Demon 67:** Skyblocker's **storage overlay** is back – all backpacks and Ender Chest pages on one screen, with search (`/demon` → UI & Visuals → Storage Overlay)
- **Demon 68:** value panel shows **every item** (count, price each, together, "no price" if unknown), total in k/M/B, scrollable and movable (drag the top bar, right click = back) – next to backpacks, Ender Chests and in the storage overlay
- **Demon 68:** storage overlay in **Liquid Glass** (switch in `/demon` → Settings → Skyblocker displays; Skyblocker's look stays the default)
- **Demon 68:** `/demon` Settings sorted into sections: Demon look, Skyblocker displays, Title screen, Other, Credits
- **Demon 69:** **stats card** on the title screen (left of the menu): Mythological kills, Slayer XP, Catacombs, class, bank, skills, collections … – 4 looks (List, Tiles, Progress, Highlight), lines and look in `/demon` → Settings → Title screen with live preview. Data from Grundsteuer's own Cloudflare worker (the Hypixel key stays there, never in the mod), refreshed at most every 10 minutes
- **Demon 70:** stats card: **Coop bank**, **Personal bank** and **Bank total** (needs worker v2), **card size** 100–200 % (default 150 %)
- **Demon 71:** **Dyes** page (sidebar → Dyes): all 42 dyes with progress, per dye Stats (type in or *Grab from API* via the stats worker), Guide with drop chances, dropped counter. Fully tracked so far: Mythological, Aquamarine, Matcha, Brick Red, Celeste, Byzantium, Flame, Sangria, Necron, Livid, Secret, Bone – based on DyeAddons by Anlg (Apache-2.0)
- **Demon 73:** stats card sits below your big name on the title screen (no overlap any more)
- **Demon 74 – Dyes complete:** all 42 dyes with stats & progress (incl. legacy fields), **Calculator** tab (time per dye; Diana with DyeAddons' griffin table), **auto update** every 10 min in SkyBlock, **Dyes HUD widget** (right click a dye), **tracker** with progress/h and ETA, **rotation** (Vincent's *Dyes* menu) and **dropped** counts (*Dye Guide*) read automatically, your dye drops counted from chat with a progress line, sound when others find a dye, **luck** rating, data from SkyBlock Profile Viewer / BetterPV too
- **Demon 74:** **Networth** on the title screen card (worked out in game from worker v3 data: items, storage, bags, sacks, pets, coins)
- **Demon 75:** Hypixel API policy: no more automatic 10-minute updates and no ETA tracker (the policy forbids polling and session tracking via the API) – stats come on game start (at most hourly) or with *Grab from API*
- **Demon 76:** new **Calculator** design (result on top, inputs as tiles, choices to click through); **Tracking & Magic Find read from /stats** (like SBO, Apache-2.0) – Golden Fleece / Mythological Tracker as switches, only on burrows; richer **chat line** after your drop (lucky/unlucky, 3rd drop, last one X ago); **Dyes HUD widget** with luck and data age; **Dyes** section in `/demon` → Settings
- **Demon 77:** Dyes fixes: full sidebar (Edit HUD, Discord), **real dye pictures** (cards, detail, widget), **API** marks on stats that Grab fills, **dye buff** filled in (Miracle Chance, Bucket of Dye, Four-leaf Clover, Paint Palette), Wild Strawberry / Brass from the **Visitor's Logbook**, Nyanza from **Commission Milestones**, Bingo Blue from the **Bingo** menu; **networth** now counts pets (also in storage) properly
- **Demon 78:** Dyes list: the hint moved to the bottom (no longer over the switches); luck shows once you have a drop
- **Demon 79:** networth also counts **museum, essence, rift inventory and the backpacks themselves** (needs worker v5) and shows a **breakdown** in `/demon` → Settings → Title screen
- **Demon 80:** stats load **once when you join SkyBlock** (at most hourly); networth fix: one unreadable item no longer zeroes a whole container (wardrobe, armor, storage); inventory / armor / equipment shown apart like SkyHelper; hunting toolkit counted
- **Demon 81:** networth reads the **wardrobe and equipment sets from their new place in the Hypixel API** ("loadout"), like SkyHelper; candy / carnival masks and the hunting and farming toolkits counted. Needs Demon Stats Worker v6.
- **Demon 82:** performance: the networth is worked out in the background (no stutter when your stats load), the value panel re-prices less often.
- **Demon 83:** 26.3 fix: mouse buttons by name instead of number (Minecraft 26.3 numbers them differently), so every Demon window takes clicks again and a left click in a Demon chest is never sent as a right click.
- **Demon 84:** 26.3 fix: typing works again in every Demon text field (search in /demon, Search Features, RNG drops, Dyes, sign input) - Demon screens switch on 26.3's text input; Escape, Backspace, Enter and Tab by name instead of number.
- **Demon 85:** Bazaar item pages opened straight away (/bz <item>, search) get the Demon look too - Demon remembers you are in the Bazaar.
- **Demon 86:** no more "Air" flash when you click a category or button in the Bazaar / Auction House - the clicked button stays visible until Hypixel answers (display only).
- **Demon 87:** stats worker sign-in with your Minecraft key (like Skyblocker: no password, no login token) - prepares Demon stats for other players; new README with a full list of what Demon reads and where it connects.
- **Demon 88:** RNG Meter "bosses left" fixed - the XP per boss is only learned from two exact chat numbers, never from the rounded menu value ("2.1M"); wrongly learned values are reset once.
- **Demon 89:** menu cleaned up (same look): sidebar in groups (Start · Skyblocker features · Demon tools · Settings), new Start page for people new to mods, Settings split into tabs (Look · Title screen · Keybinds · About) with a Keybinds list, keybind category now called "Demon" in Controls, a note that stats / networth / dye data wait for Hypixel's production API key.
- **Demon 90:** Bazaar pages from "Catacombs Misc." (Kismet Feather …) get the Demon look - Skyblocker took any title starting with "Catacombs" for the party finder.
- **Demon 91:** small Auction House pages (BIN view, confirm …) and Bazaar item pages opened via /bz show every button where Hypixel puts it (like the classic menu, in glass); "Buy Item Right Now" left out on your own auction; Escape on an empty price sign closes right away (no "Sending"); Floating Panels is the default menu style; Start page lists what was left out from Skyblocker.

**Next:** the remaining Skyblocker categories (Foraging, Farming, Chat …) one by one.
