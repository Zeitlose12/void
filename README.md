# Demon 😈

**A fork of [Skyblocker](https://github.com/SkyblockerMod/Skyblocker) for Hypixel SkyBlock – Fabric, Minecraft 26.2 and 26.3 – by Grundsteuer.**

Demon keeps everything Skyblocker does and gives it a new frosted-glass look, plus its own features: a Buddy, auras and custom names, a redesigned Bazaar and Auction House, RNG drop cards, a dye tracker, networth and stats on the title screen.

> ⚠️ **Demon is not an official Skyblocker release.** Please **don't report Demon bugs to the Skyblocker team** – report them here.
> Demon is **not affiliated with or endorsed by Hypixel**.

---

## ✨ Demon's own features

**You and your look**
- **Buddy** (`/demon buddy`, off by default) – a small dye in any colour, or a mini version of a player, that follows you in third person, floats small on your screen in first person (can be switched off) and stands next to your inventory in a ring of your own buttons; 12 hats, 27 animations that match what you are doing, your own text lines with live values. One click on a button sends exactly the one command you typed in
- **Cosmetics** – ten free auras with Demon's own 3D models (Koi, Shark Fin, Shadow, Ravens, Black Halo, Sakura, Moon Huntress, Geode, World Tree, Hellgate); only in third person and on other players, can be switched off
- **Custom names** – your own name look (colours, gradient, effects, boxes like Pill, Tag, Ribbon and Outline, small capitals, presets) in chat, Tab list, above your head and on the title screen for other Demon users; badges for a few players
- **Own title screen** with a **stats card**: networth, Mythological kills, slayer XP, Catacombs, class, bank – four styles, pick your lines and size

![The Buddy: mining, combat, fishing, a dye drop, Mini-Me and more](docs/images/buddy.png)

![The ten auras](docs/images/auras.png)

*Pictures of the real models from the mod, rendered outside the game.*

**Drops, dyes and money**
- **RNG drop cards** – own animations with your real item in 3D (Rift, Split, Aurora, Meteor …), dye, trophy fish, Crystal Nucleus and Frozen Corpse designs, per-drop on/off
- **RNG Meter** HUD – Slayer, Catacombs F1–M7, Crystal Nucleus, Frozen Corpse
- **Dyes** – all 42 dyes with drop rates, your progress from the API, a calculator (expected time to drop), a HUD widget that counts your kills live, the current rotation and your dropped count from chat
- **Networth** – worked out from your profile like SkyHelper / SkyCrypt, with a breakdown (storage, wardrobe, accessories, pets …)
- **Sack value HUD** – the value of all your sacks, Sell Offer or Insta-Sell
- **Inferno minion calculator** – profit, fuel costs, drops and your Chili Pepper goal
- **Slayer helpers** – profit tracker (drops, spawn costs, coins per hour; Session / Total, saved per profile) and Re-heated Gummy warning and timer

**Menus**
- **Frosted-glass design** – own menu (`/demon`), accent colours, glass strength, two styles; a toggle back to Skyblocker's look where it makes sense
- **Bazaar & Auction House redesign** – tiles, categories, bigger buttons, Bazaar orders coloured by fill state
- **Item search (Ctrl+K)** – prices, recipes, "used in" and **Quick Supercraft** (Hypixel's recipe menu in the Demon look)

> ℹ️ **Stats card, networth and the dye API data are limited for now:** Demon is waiting for Hypixel to approve its production API key. Until then they only work for a few test accounts – everything else in Demon works for everyone.

---

## 🧱 From Skyblocker

The base of Demon, made by the [Skyblocker team](#-credits). In Demon with the new look:

- **Skyblocker displays redesigned** – status bars, Crystal Hollows map, powder tracker, Glacite cold, slayer boss bar, event toasts, quick nav, crafting table, chest value and more
- **Storage overlay** – all backpacks and Ender Chest pages on one screen, with Demon's own **value panel**: every item, count, price each and total
- **Mining** – Crystal Hollows map and waypoints, Glacite tunnels, commissions, drill fuel, Fetchur and Puzzler
- **Dungeons** – map, secret waypoints, score, splits, chest profit, spirit leap overlay, party finder
- **Slayer** – boss bar, spawn alerts, kill time, Enderman, vampire and blaze helpers
- **Items** – prices in tooltips, item protection, slot texts, rarity backgrounds, item cooldowns, custom item names
- **More** – fancy Tab HUD, quick nav, waypoints, fishing helper, wardrobe, museum overlay, event notifications, the Rift and the End

Features Grundsteuer doesn't use are hidden and switched off – see [`VOID_FEATURES.md`](VOID_FEATURES.md).

---

## 🛡️ Can you trust Demon?

A fair question – SkyBlock mods are a common way to steal accounts ("RATs"). So here is exactly what Demon does and does not do, and how you can check it yourself instead of trusting us.

### What Demon never does
- ❌ **Never touches your login.** No access token, no session ID, no Microsoft/Mojang password is read or sent anywhere. Search this repository for `getAccessToken` or `getSessionId` – you won't find them.
- ❌ **Never sends your files, cookies, Discord token or browser data** anywhere. It doesn't read them at all.
- ❌ **Never downloads or runs code** from the internet.
- ❌ **Never clicks, types or chats for you.** Demon reads chat, menus and the HUD. A command is only sent when you click for it: one click on one of your own Buddy buttons sends the one command you typed in.
- ❌ **No grey-zone features:** no solvers, no auto messages, no glow through walls, no mouse lock, no party commands.

### How you can check it
1. **The whole source code is public** – this repository. Demon's own code lives in [`src/main/java/de/hysky/skyblocker/voidmod`](src/main/java/de/hysky/skyblocker/voidmod) and in comments marked `Demon:` / `Void:`.
2. **Every jar is built by GitHub, not on anyone's PC.** The [Build workflow](.github/workflows/build.yml) compiles this exact code and uploads the release. On every [release](../../releases) you can open the matching [Actions run](../../actions) and see the build log.
3. **Every network connection is listed below.** If you watch your traffic (e.g. with a firewall), these are the only places Demon talks to.

### Every connection Demon makes

| Where | Why | What is sent |
|---|---|---|
| **Skyblocker's services** (`hysky.de`, `api.azureaaron.net`), the item repo on GitHub, Modrinth | Everything Skyblocker does: item prices, item data, update check | Same as Skyblocker – unchanged |
| **Demon Stats Worker** (`demon-stats.grundsteuer.workers.dev`) | Your stats for the title screen card, dyes and networth | Your UUID + a signature from Minecraft's own Mojang key (see below). Nothing else. |
| **Demon Stats Worker** – custom names | Your own custom name look (save), the looks and badges of the players in your lobby (read) | Saving: your UUID + the Mojang signature + the look (colours, effect, style, a box and a symbol from fixed lists) and, only if you have a badge, your own badge text (filtered). Reading: the UUIDs of the players in your lobby. |
| **Demon Stats Worker** – auras | The aura you wear (save), the auras of the players in your lobby (read, in the same request as the names) | Saving: your UUID + the Mojang signature + the aura (one from a fixed list, a colour, amount, speed, size). |
| **Demon Stats Worker** – buddy (switch off: `/demon buddy` → Display) | How your buddy looks (save), the buddies of the players in your lobby (read, in the same request as the names) | Saving: your UUID + the Mojang signature + the look (a colour, clothes from fixed lists, size, side and for a Mini-Me the Minecraft name of the skin). Never your texts or buttons. |
| **Mojang** – Mini-Me skins | Only if a buddy wears a player's skin | The Minecraft name, asked by Minecraft itself like for player heads. |
| **GitHub** – update check (switch off: `/demon` → Settings → About) | Tells you when a newer Demon is out | Once per game start, a minute after you join SkyBlock: asks for the newest release of this repo. Nothing about you is sent. |
| **Demon Stats Worker** – "X online" (switch off: `/demon` → Settings → About) | Shows how many players use Demon right now | Every 5 minutes while you play on Hypixel: your UUID + signature. The worker keeps only a one-way hash of it and the time, for one hour. |
| **Discord app on your PC** (only if you switch on Discord status) | Shows "Playing Demon" on your Discord profile | Only what you pick in the settings (island, SkyBlock level, purse, your own text) – handed to your own Discord app, which shows it on your profile |

That's all. Demon has no analytics, no tracking and no ads.

### How the stats worker knows it's you (without your login)
Minecraft already holds a key pair that Mojang gives every player – the game uses it to sign chat messages. Demon signs a short text (`demon|<your uuid>|<time>`) with it and sends the **public** half plus Mojang's signature of that public half. The worker checks both against Mojang's public keys – the same way Skyblocker signs in to its own API.

- No password, login token or session ID is sent – only your UUID, a public key and two signatures.
- A signature is only valid for 5 minutes and only for your own UUID.
- **You can only ever get your own data**, never someone else's.

---

## 📊 What data Demon reads

**In game (stays on your PC):**
- Chat messages, open menus and the HUD – e.g. your Tracking / Magic Find from the *Stats & Equipment* menu, dye drops from chat, your Visitor's Logbook for the dye calculator.

**From the Hypixel API (through the Demon Stats Worker):**
- Only **your own** SkyBlock profile and museum: skills, slayer, dungeons, collections, bestiary, kills, inventories, wardrobe, pets, sacks, purse, bank, essence.
- Asked **at most once per hour** – when you join SkyBlock, or when you press *Grab from API*. No polling, no live tracking.
- The worker keeps the Hypixel answer for one hour (so Hypixel isn't asked twice), then it is gone.

**Stored on the Demon Stats Worker** (so other Demon players can see it):
- Only if you use them: your custom name look, your aura, how your buddy looks and badges, each with your UUID. Switch an aura or your buddy off and its look is deleted; only your UUID and the time of the change stay.

**Saved on your PC** (in your `config` folder):
- `void.json`, `void/` – Demon's settings (copied once from Skyblocker's; Skyblocker's own files are never changed)
- `demon_stats.json` – the last stats for the title screen card
- `demon_dyes.json` – your dye progress and calculator inputs

---

## 🔑 Hypixel API use

- The Hypixel API key is kept as an encrypted secret on the Cloudflare worker. It is **never** in the mod, this repository or any download.
- The worker only reads the asking player's **own** SkyBlock profile and museum (`/v2/skyblock/profiles`, `/v2/skyblock/museum`), caches every answer for one hour and is not monetized.
- Until Hypixel has approved Demon's application key, the stats features only work for Grundsteuer and a few friends. After that they open for everyone who passes the Mojang check above.

Demon is **not affiliated with or endorsed by Hypixel**.

---

## 🙏 Credits

All the credit for the base of this mod goes to **Skyblocker** and its team:
LifeIsAParadox/wohlhabend, kevinthegreat1, AzureAaron, viciscat, Emirlol, olim88, Alex33856
and all [Skyblocker contributors](https://github.com/SkyblockerMod/Skyblocker/graphs/contributors).

- Skyblocker: <https://github.com/SkyblockerMod/Skyblocker> · [Modrinth](https://modrinth.com/mod/skyblocker-liap) · [Discord](https://discord.com/invite/aNNJHQykck)
- Every Skyblocker feature, the item repo handling, the HUD system and the config are their work.
- The original Skyblocker readme is kept in [`SKYBLOCKER_README.md`](SKYBLOCKER_README.md).
- Thanks to [SkyHanni](https://github.com/SkyHanniStudios/SkyHanni) – Demon's RNG Meter idea was inspired by their mod (no code copied).
- Thanks to [SBO](https://github.com/SkyblockOverhaul/SBO) by SkyblockOverhaul – Demon's custom names were inspired by SBO's Customizer (own code). A name SBO colours keeps SBO's look, unless its owner switches on "Show my Demon name instead of my SBO name".
- Thanks to [Obisasam](https://www.twitch.tv/obisasam) – the idea for Demon's Buddy comes from the companion in Obisasam's streams (own code, own models).
- The in-game credits are in `/demon` → **Settings** → **Credits**.

### Third-party notices
- **Dyes** (`voidmod/DemonDyes*.java`): drop rates, stat lists and progress formulas from [DyeAddons](https://github.com/AlexanderMartens/DyeAddons) by Anlg, licensed under the Apache License 2.0 (`licenses/DyeAddons-Apache-2.0.txt`). Rewritten in Java and changed for Demon (own UI, own data source, no party commands).
- **Tracking / Magic Find from /stats**: the idea of reading them from the *Stats & Equipment* menu comes from [SBO](https://github.com/SkyblockOverhaul/SBO) (Apache License 2.0); Demon's code is its own.
- **Slayer profit tracker**: the idea comes from [SkyHanni](https://github.com/hannibal002/SkyHanni); which items belong to which slayer is SkyHanni-REPO's `SlayerProfitTrackerItems.json` (MIT, `licenses/SkyHanni-REPO-MIT.txt`).
- **Networth**: the places where Hypixel keeps wardrobe, equipment and toolkits follow [SkyHelper-Networth](https://github.com/Altpapier/SkyHelper-Networth); Demon's code is its own.

## 📄 License

Demon is a modified version of Skyblocker and is licensed like Skyblocker under the
**GNU Lesser General Public License v3.0** – see [`LICENSE`](LICENSE).
Changes made for Demon are marked in the source (`voidmod` package and comments starting with `Demon:` / `Void:`).
