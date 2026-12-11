# Void – feature choice

Grundsteuer's pick from Skyblocker (2026-12-11). Everything **not wanted** is hidden from the Void menu and switched off; the code stays, so Skyblocker updates can still be merged.

## ✅ Wanted (76)
- **General:** speed presets, shortcuts (commands, arguments, keys), quiver warning, item list with recipe book, wiki lookup, drop effects (RNG, dungeon, dye, trophy – redesigned per type), custom item names and glint per item
- **Item tooltips:** NPC/George/Motes prices, lowest/avg BIN, bazaar, estimated item value, obtained date, museum info, exotic info, dungeon quality, accessories helper, stacking enchants and evolving items, rarity/Jacob/attribute backgrounds, item protection
- **UI:** fancy tab HUD (redesign), fancy auction house (redesign), fancy crafting table, chest value, item cooldowns, museum overlay, equipment in inventory, true quiver count, slot texts, search overlays bazaar/AH/museum, sign calculator, compact damage, slim health bars, waypoints, smooth AOTE, bars instead of hearts/mana, hide status effects
- **Helpers:** fishing helper, bazaar helper/reorder/order tracker (bazaar redesign), wardrobe, anvil, accessories widget, date calculator, bits tooltip, cakes, builder's wand preview, fairy souls, chocolate factory reminder and sound, carnival, spooky math teacher, century raffle, price lookup
- **Dungeons:** map, secret waypoints, secret sync, leap keys and overlay, door highlight, terminal HUD, chest profit, Croesus, salvage, sellable items, rare room alert
- **Areas:** foraging temples and plants, sweep overlay, Kuudra waypoints, mining (drill fuel, pickobulus, Fetchur, Puzzler, carpets, Crystal Hollows, commissions, Glacite), farming (pests, plots, greenhouse), hunting, barn, rift, end, Spider's Den relics
- **Slayer:** bossbar, spawn alerts, kill time, Enderman, vampire, blaze attunement, mute mob sounds, auto Maddox message ⚠
- **Other:** quick nav, event notifications, cat

## ❌ Not wanted
Tips on load, auto reparty, essence cost, teleport overlays, storage overlay, radial menu, bazaar quick quantities, backpack preview without shift, hide other rods, block wrong clicks (experiments), egg finder through walls, Diana/mythological ritual, Jerry timer, copy underbid price, terminal solvers, Livid finder, score HUD and 270/300 messages, fancy party finder, blood camp helper, Kuudra glow and warnings, auto share corpses, block break prediction, garden visitor helper, mouse lock, slayer HUD, chat filters, SkyBlock XP messages, confirmation prompt helper, Discord rich presence, experiment solvers, device solvers, starred mob glow/boxes, dojo helpers, puzzle solvers, auto messages bat/mimic/prince

⚠ = grey zone in Hypixel's rules, kept by choice and marked in the menu (only the auto Maddox message).

## ⚡ Performance first
Void should run lighter than Skyblocker: features that are off must cost nothing (no tick, render or chat listeners), and the redesigned HUDs draw from cached state instead of rebuilding every frame.
