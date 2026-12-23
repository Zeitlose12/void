# 😈 Demon

**Skyblocker in a frosted-glass look – plus a Buddy, auras, custom names, a Bazaar and Auction House redesign, a dye tracker and RNG tools for Hypixel SkyBlock.**

Demon keeps everything Skyblocker does and gives it a new home: one clean menu, floating glass panels and a few own tools on top.

> 🧊 Client-side Fabric mod for **Minecraft 26.2 and 26.3** · by **Grundsteuer**
> A fork of **[Skyblocker](https://modrinth.com/mod/skyblocker-liap)** – every Skyblocker feature is the work of the Skyblocker team

---

## ✨ At a glance

- 🐾 **Buddy** – a small companion that follows you, with your own buttons next to the inventory
- 🌸 **Cosmetics** – ten free auras with their own 3D models
- 🧊 **Frosted-glass menu** – floating panels, accent colours, a Start page for people new to mods
- 🏪 **Bazaar & Auction House redesign** – categories, search, orders coloured by fill state
- 🎨 **Dye tracker** – all 42 dyes with drop rates, a calculator and a HUD
- 🎰 **RNG drop cards** and an **RNG Meter** for Slayer, Catacombs and mining
- 🔎 **Item search** (Ctrl + K) with prices, recipes and Quick Supercraft
- 📦 **Storage overlay** with the value of every backpack
- 🖥️ **Own title screen** with your stats and networth
- ✏️ **Custom names** – your own name look for other Demon users, with badges
- 💰 **Sack value HUD** – what all your sacks are worth
- 🔥 **Inferno minion calculator** – profit per day and your Chili Pepper goal

Everything in one menu: **`/demon`**

---

## 🐾 Buddy, auras & names

- **Buddy** (`/demon buddy`, off by default) – a dye in any colour or a mini version of a player, with hats and 27 animations
  - follows you in F5, floats small on your screen in first person and flies to what you mine or hit
  - stands next to your inventory in a ring of **your own buttons**: one click sends the one command you typed in
  - your own text lines with live values, everything can be switched off

![The Buddy](https://raw.githubusercontent.com/Zeitlose12/void/main/docs/images/buddy.png)

- **Auras** – Koi, Shark Fin, Shadow, Ravens, Black Halo, Sakura, Moon Huntress, Geode, World Tree, Hellgate – only seen in F5 and on other players

![The ten auras](https://raw.githubusercontent.com/Zeitlose12/void/main/docs/images/auras.png)

- **Custom names** – gradients, effects, boxes and small capitals in chat, Tab and above your head
- All free. Other **Demon users** see them too

---

## 🧊 The menu

- **Start** – what Demon is, where things are, the keys that matter
- **Skyblocker features** – all of Skyblocker's options, sorted like you know them
- **Demon tools** – Edit HUD, RNG Meter, RNG Drops, Dyes
- **Settings** – Look, Title screen, Keybinds, About, Custom name

Pick **Floating Panels** (default) or **Glass Sidebar**, your accent colour and how strong the glass is.

---

## 🏪 Bazaar & Auction House

- Categories on the left, items as clean tiles, a search on top
- Small pages (item page, BIN view, confirm) keep Hypixel's own button layout – in glass
- Your Bazaar orders turn **green** when filled and **orange** when partly filled
- **"⇄ Classic"** switches back to Hypixel's menu at any time

---

## 🎨 Dyes & RNG

- **Dyes** – all 42 dyes, your progress, a time-to-drop calculator, the current rotation and your dropped count
- **RNG drop cards** – own animations for rare drops (Rift, Split, Aurora, Meteor …), switchable per drop
- **RNG Meter** – how many bosses or runs until your RNG drop
- **Re-heated Gummy** warning and timer

---

## 📥 Installation

1. Install **[Fabric Loader](https://fabricmc.net/use/installer/)** for Minecraft **26.2** or **26.3**
2. Put **Demon**, **[Fabric API](https://modrinth.com/mod/fabric-api)** and **[Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin)** into your `mods` folder
3. *Optional:* **[Mod Menu](https://modrinth.com/mod/modmenu)**

> ⚠️ **Don't use Demon together with Skyblocker** – Demon replaces it and copies your Skyblocker settings once.

---

## ⚠️ Good to know

- **Stats card, networth and dye API data are limited for now** – they need Hypixel's production API key, which is still being reviewed. Everything else works for everyone.
- Some Skyblocker features are switched off on purpose: solvers and other grey-zone helpers, Foraging, Crimson Isle, Farming, chat filters. The Start page shows the full list.
- Please report Demon bugs on [GitHub](https://github.com/Zeitlose12/void/issues), not to the Skyblocker team.

---

<details>
<summary><b>🛡️ Can I trust it? Is it allowed on Hypixel?</b></summary>

<br>

Demon is **client-side only**. It never clicks, types or chats by itself (a Buddy button sends one command per click), has no solvers, no glow through walls and no auto messages. It only shows information you already get.

- **Your login is never touched** – no access token, no session ID, no password
- **Full source on [GitHub](https://github.com/Zeitlose12/void)** – every release is built from it by GitHub Actions, with a SHA-256 checksum
- No analytics, no tracking, never downloads or runs code

**What goes online:**

| What | Asks | When |
|---|---|---|
| Everything Skyblocker does | Skyblocker's services, the item repo on GitHub | like Skyblocker |
| Your stats, networth, dyes | Demon's own server (Cloudflare), which reads **your own** SkyBlock profile from Hypixel – the key is never in the mod; you sign in with Minecraft's own profile key, your login never leaves your PC | at most once an hour |
| Your custom name, aura and buddy look | Demon's own server – stored with your UUID so other Demon players see it; never your buddy's texts or buttons | when you save them |
| The looks of the players in your lobby | Demon's own server, with their UUIDs | while you play |
| Player skin for a Mini-Me buddy | Mojang, by name | when it is shown |
| "X online" (can be switched off) | Demon's own server – only a one-way hash of your UUID, kept for an hour | every 5 minutes |
| Update check (can be switched off) | GitHub | once per game start |
| Discord status (optional) | the Discord app on your PC | while it's on |

*No mod is officially approved by Hypixel – use any mod at your own risk.*
</details>

<details>
<summary><b>🤖 AI disclosure</b></summary>

<br>

Demon started as a fork of Skyblocker. The new look and all Demon features were built by Grundsteuer with the help of AI.
</details>

---

## ❤️ Credits

- **Skyblocker** team and contributors – the whole base of this mod (LGPL-3.0)
- **DyeAddons** by **Anlg** – dye data and formulas (Apache-2.0)
- **SBO** – the idea of reading Tracking from /stats (Apache-2.0)
- **SkyHanni** – the idea for the RNG Meter
- **[Obisasam](https://www.twitch.tv/obisasam)** – the idea for the Buddy (own code, own models)
- **SBO** – custom names were inspired by SBO's Customizer; a name SBO colours keeps SBO's look unless its owner picks the Demon look
- Full credits in game: `/demon` → **Settings → About**

## 📄 License

**LGPL-3.0-or-later**, like Skyblocker. *Not affiliated with Hypixel, Mojang or the Skyblocker team.*
