# Demon 😈

**A personal fork of [Skyblocker](https://github.com/SkyblockerMod/Skyblocker) for Hypixel SkyBlock (Fabric, Minecraft 26.2) – by Grundsteuer.**

> ⚠️ **Demon is not an official Skyblocker release.**
> It is a private fork with its own look and a few own features on top of Skyblocker.
> Please **don't report Demon bugs to the Skyblocker team** – report them to Grundsteuer.

## Credits

All the credit for the base of this mod goes to **Skyblocker** and its team:
LifeIsAParadox/wohlhabend, kevinthegreat1, AzureAaron, viciscat, Emirlol, olim88, Alex33856
and all [Skyblocker contributors](https://github.com/SkyblockerMod/Skyblocker/graphs/contributors).

- Skyblocker: <https://github.com/SkyblockerMod/Skyblocker> · [Modrinth](https://modrinth.com/mod/skyblocker-liap) · [Discord](https://discord.com/invite/aNNJHQykck)
- Every Skyblocker feature, the item repo handling, the HUD system and the config are their work.
- The original Skyblocker readme is kept in [`SKYBLOCKER_README.md`](SKYBLOCKER_README.md).
- Thanks to [SkyHanni](https://github.com/SkyHanniStudios/SkyHanni) – Demon's RNG Meter idea was inspired by their mod (no code copied).
- The in-game credits are in `/demon` → **Settings** → **Credits**.

## What Demon adds

- **Liquid-glass look** – own menu (`/demon`) with two styles, accent colours and glass strength; own title screen
- **Item search (Ctrl+K)** – prices, recipes, "used in" and **Quick Supercraft** (Hypixel's recipe menu in the Demon look)
- **Auction House & Bazaar redesign** – tiles, categories, bigger buttons, Bazaar orders green/orange by fill state
- **RNG drop cards** – own animations (Jackpot, Supernova, Blood Moon …), dye and trophy fish designs, own categories, per-drop on/off
- **Slayer helpers** – Re-heated Gummy warning and timer
- **RNG Meter** HUD widget – Slayer, Catacombs F1–M7 (pick your floors), Crystal Nucleus, Frozen Corpse
- **Skyblocker displays in the Demon look** – status bars (switchable), Crystal Hollows map, powder tracker, Glacite cold, slayer boss bar, event toasts, quick nav tabs, crafting table, chest value, corpse profit / waypoints / speed preset screens
- Features Grundsteuer doesn't use are hidden and switched off (see [`VOID_FEATURES.md`](VOID_FEATURES.md))

Demon only shows information and changes how menus look. It sends nothing on its own and never clicks for you.

## License

Demon is a modified version of Skyblocker and is licensed like Skyblocker under the
**GNU Lesser General Public License v3.0** – see [`LICENSE`](LICENSE).
Changes made for Demon are marked in the source (`voidmod` package and comments starting with `Demon:` / `Void:`).


## Third-party notices

- **Dyes** (`voidmod/DemonDyes*.java`): drop rates, stat lists and progress formulas from [DyeAddons](https://github.com/AlexanderMartens/DyeAddons) by Anlg, licensed under the Apache License 2.0 (`licenses/DyeAddons-Apache-2.0.txt`). Rewritten in Java and changed for Demon (own UI, own data source, no party commands).
- **Tracking / Magic Find from /stats**: the idea of reading them from the *Stats & Equipment* menu comes from [SBO](https://github.com/SkyblockOverhaul/SBO) (Apache License 2.0); Demon's code is its own.

## Hypixel API use

Demon is a **personal, non-monetized** mod used only by Grundsteuer and a few friends.

- A personal Hypixel API key is kept as an encrypted secret in a private Cloudflare Worker. It is **never** in the mod, this repository or any download.
- The worker only answers for a fixed list of the friends' own Minecraft accounts and only reads their own SkyBlock profile (`/v2/skyblock/profiles`).
- Answers are cached for one hour; the mod asks at most once per hour (title screen stats) or when you press *Grab from API*.
- No polling, no live/session tracking through the API, no data about other players, no public proxy.
- Everything in game only reads chat, menus and the HUD; nothing clicks, sends messages or gives an unfair advantage.

Demon is **not affiliated with or endorsed by Hypixel**.
