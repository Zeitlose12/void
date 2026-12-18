# Void – feature choice

Grundsteuer's pick from Skyblocker (2026-12-11). Everything **not wanted** is hidden from the Void menu and switched off; the code stays, so Skyblocker updates can still be merged.

## ✅ Wanted
- **General:** speed presets, shortcuts (commands, arguments, keys), quiver warning, item list with recipe book, wiki lookup, drop effects (RNG, dye, trophy – redesigned, own look per type), custom item names and glint per item
- **Item tooltips:** NPC/George/Motes prices, lowest/avg BIN, bazaar, estimated item value, obtained date, museum info, exotic info, dungeon quality, accessories helper, stacking enchants and evolving items, rarity/Jacob/attribute backgrounds, item protection
- **UI:** fancy tab HUD (redesign), fancy auction house (redesign), fancy crafting table, chest value, item cooldowns, museum overlay, equipment in inventory, true quiver count, slot texts, search overlays bazaar/AH/museum, compact damage, slim health bars, waypoints, smooth AOTE, bars instead of hearts/mana, hide status effects
- **Helpers:** fishing helper, bazaar helper/reorder/order tracker (bazaar redesign), wardrobe, anvil, accessories widget, date calculator, bits tooltip, cakes, carnival, century raffle, price lookup
- **Mining:** drill fuel, pickobulus, Crystal Hollows (HUD, waypoints, compass), Glacite (cold, fossils, corpses)
- **Other areas:** hunting (box, mob highlights), barn solvers (Trevor, Hiker)
- **Slayer:** bossbar, spawn alerts, kill time, Enderman, vampire, blaze attunement, mute mob sounds, Maddox call button (a clickable message only you see – Void sends nothing)
- **Other:** quick nav, event notifications, cat
- **Back since Demon 57:** essence cost in tooltips, Jerry timer, Dwarven Mines (commission waypoints and highlight, Fetchur/Puzzler, carpets), client side block breaking animation, the Rift (without Blobbercyst glow), the End (mute Enderman sounds, protector location, Zealot kills – without the Ender Node helper)
- **Back since Demon 67:** storage overlay (all backpacks and Ender Chest pages on one screen, with search)
- **Dungeons (back since Demon 56):** map, secret waypoints and sync, score, splits, chest profit / Croesus, spirit leap overlay, door highlight, terminal HUD, Goldor waypoints, party finder … – with your old Skyblocker dungeon settings taken over once

## ❌ Not wanted
Tips on load, auto reparty, essence cost, teleport overlays, radial menu, bazaar quick quantities, backpack preview without shift, hide other rods, block wrong clicks (experiments), egg finder through walls, Diana/demonological ritual, Jerry timer, copy underbid price, terminal solvers, Livid finder, score HUD and 270/300 messages, fancy party finder, blood camp helper, Kuudra glow and warnings, auto share corpses, block break prediction, garden visitor helper, mouse lock, slayer HUD, chat filters, SkyBlock XP messages, confirmation prompt helper, Discord rich presence, experiment solvers, device solvers, starred mob glow/boxes, dojo helpers, puzzle solvers, auto messages bat/mimic/prince, dungeon grey-zone parts (puzzle/terminal/device solvers, starred mob and class glow/boxes, Livid finder, bat/mimic/prince auto messages, blood camp helper), chocolate factory, fairy souls, builder's wand preview, spooky math teacher, foraging temples and plants, sweep overlay, Kuudra waypoints, Fetchur/Puzzler/carpets, commission waypoints, farming (pests, plots, greenhouse), rift, end, Spider's Den relics, sign calculator

No grey-zone features left: solvers, auto messages, glow through walls and mouse lock are off. The left-out categories (Foraging, Crimson Isle with Kuudra, Farming, Chat) are switched off at every start.

## 💾 Config
Void uses its own `config/void.json` and `config/void/`, copied once from Skyblocker's on the first start (settings, protected items, waypoints, HUD layout). Skyblocker's files are never changed.

## ⚡ Performance first
Void should run lighter than Skyblocker: features that are off must cost nothing (no tick, render or chat listeners), and the redesigned HUDs draw from cached state instead of rebuilding every frame.
