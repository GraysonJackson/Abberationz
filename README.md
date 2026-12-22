# Abberationz

Abberationz is a Fabric mod for Minecraft roleplay servers. It gives specific characters their own powers, including animal charms, mermaid transformations, mob and player orders, and fire abilities. Other players can play normally, interact with these characters, and use Fairy Wings.

## First-time setup

1. Set up Minecraft 1.21.1, Fabric Loader 0.20.1 and Java 21 on the server and each player's game instance.
2. Extract the playtest kit on your computer. Run `py -3 download-dependencies.py` on Windows or `python3 download-dependencies.py` on Linux/macOS (Python 3.8+). The kit includes exact manual download links if Python is unavailable.
3. Upload all eleven JARs from the kit's `mods/` folder to the stopped Fabric server's `mods/` directory. Install the same JARs in each client's Fabric instance. Replace conflicting older versions before starting.
4. Start the server and have each role player join. From the server console, run the commands below, replacing the example names with their actual Minecraft usernames.

```text
abberationz role add tado TadoPlayer
abberationz role add ghosty GhostyPlayer
abberationz role add baaashi BaaashiPlayer
abberationz role list
```

Roles take effect immediately and are saved across restarts. Operators with permission level 2 or higher can use the same commands in chat with a leading `/`. Use Tab to complete roles and connected usernames.

## Requirements

Use Minecraft **1.21.1**, Fabric Loader **0.20.1** and Java **21** for the game. The same Abberationz JAR and dependency versions must be installed on the dedicated server and every connecting client.

| Required Fabric mod | Version |
| --- | --- |
| Fabric API | 0.116.18+1.21.1 |
| Icarus | 4.8.1 |
| Sparkweave | 0.510.0 |
| Common Networking | 1.0.21-1.21.1 |
| Resourceful Config | 3.0.11 |
| Trinkets | 3.10.0 |
| Cardinal Components API (Base) | 6.1.1 |
| Cardinal Components API (Entity) | 6.1.1 |
| Mermod | 3.3.2 |
| Architectury API | 13.0.12 |

Use the Fabric 1.21.1 versions of all ten dependencies. Mermod includes Forge Config API Port 21.1.3, and Sparkweave includes its RenderDoc loader and appdirs dependencies.

## Installing from source or upgrading

1. Install Fabric Loader 0.20.1 for Minecraft 1.21.1 on the server and each player's game instance. Select Java 21.
2. Obtain Abberationz's remapped runtime JAR, `abberationz-1.4.0.jar`, and the dependency JARs listed above. If building from source, the runtime JAR is in `build/libs/`. The file ending in `-sources.jar` is for reading the source code, so leave it out of your mods folder.
3. With the server stopped, copy the runtime JAR and all ten dependency JARs into its `mods/` folder. Copy the same files into the `mods/` folder of each player's Fabric instance. Replace any older Abberationz JAR when upgrading.
4. Start the server and assign roles as described above. Back up the world and keep your existing server configuration when upgrading.

## Assigning character roles

To remove a role, have the player join and run `abberationz role remove ghosty GhostyPlayer` (or use `tado`/`baaashi`). Run `abberationz role list` to see current assignments, including offline UUIDs. Removing Ghosty releases their active orders; removing the last Mermaid role ends the transformation and its associated effects.

The commands save the connected player's account UUID in `config/abberationz.json`. They preserve existing settings and role bindings. If the configuration is invalid or changed on disk, correct it and restart the server before running role commands.

### Manual UUID configuration

As a fallback, edit `config/abberationz.json` while the server is stopped, or copy [the example configuration](abberationz.example.json) into that location for a fresh installation.

Tado, Ghosty and Baaashi are assigned using Minecraft account UUIDs. Replace the placeholders below with the players' actual hyphenated account UUIDs. Use an empty array for any role you do not want to assign.

```json
{
  "configVersion": 1,
  "enabled": true,
  "roles": {
    "tado": ["<TADO_UUID>"],
    "ghosty": ["<GHOSTY_UUID>"],
    "baaashi": ["<BAAASHI_UUID>"]
  }
}
```

Use the UUIDs recognized by your server, rather than player display names. The example file contains empty role arrays and the default settings for cooldowns, durations, damage and ranges. Mermaid water speed boost is controlled by `mermaid.waterSpeedBoost` (default `true`). Mermaid styles can be set per UUID in `mermaid.styles`; the available tail names are `default`, `ariel`, `h2o` and `siren`. Unknown tail names fall back to the default. Authorized Mermaid players can also save their own tail shape, solid color or two-color gradient in-game with `K` (**Mermaid Appearance**) or `/mermaidstyle`; personal choices are stored in `config/abberationz-mermaid-styles.json` and override only tail shape/color/gradient while preserving admin-configured bra, glint and permanent flags.

Poe (`PoeBeauPng`), K0so (`K0so`) and Haunts (`HauntsTheRabbit`) use their original Minecraft usernames. Their abilities remain available when the configurable role system is disabled. Set `enabled` to false to disable Tado, Ghosty and Baaashi's abilities; malformed configuration also disables those abilities on startup.

An ordinary player receives no character-specific powers or order menu and retains normal movement and combat unless affected by a valid ability. Fairy Wings are available to all players. Equipping a Mermod Sea Necklace does not grant the Mermaid role.

## Abilities and controls

The controls below are the defaults. The G, K, J, R and B bindings can be changed in **Options > Controls**. On a fresh import of the ARPMP playtest pack, `overrides/config/yosbr/options.txt` moves conflicting pack defaults away from those keys (Iris shader keys unbound; Voice Chat Group → Numpad `/`; Essential Menu Access → `=`; Essential Emote Wheel → `;`; Axiom Replace Mode unbound; Traveler's Backpack → `'`; Xaero New Waypoint → `,`; Essential Cosmetic Studio → `.`). Existing players keep their saved bindings.

| Character or item | How to use | What it does |
| --- | --- | --- |
| Poe — Double Jump | Jump, release Space in the air, then press Space again | One extra upward boost per jump. A confirmed double jump reduces the fall damage caused by that boost. Ordinary falls and combat still deal damage. Swimming, climbing, riding and flight have their normal restrictions. |
| Poe — Animal Lure | Walk near animals | Animals with a temptation goal follow Poe from up to 15 blocks away, even with empty hands. |
| K0so — Raw Food | Eat permitted raw meat, fish or other foods in the [allowed food list](src/main/generated/data/abberationz/tags/item/allowed_raw_foods.json) | Permitted foods add four extra food points (two hunger icons) and extra saturation. Other food and placed cake are blocked. K0so also has custom health hearts. |
| K0so — Zombie Neutrality | Automatic | Zombies normally ignore K0so until he attacks them. |
| Haunts — Animal Commands | Aim at an animal within 20 blocks and press G, then 1–3 | Move Away, Follow or Protect. Move Away sends the animal 15–20 blocks from Haunts with a 20-second limit; Follow and Protect last up to 60 seconds. Orders cost a small amount of hunger. |
| Fairy Wings | Equip in the Trinkets cape slot, then press Space while falling to glide | A custom set of Icarus wings available to any player. Find them in the creative Tools tab or have an operator give you `abberationz:fairy_wings`. Steer using normal flight controls. |
| Tado and Ghosty — Mermaid | Enter water; press `K` or run `/mermaidstyle` to customize | Transform into a mermaid without a necklace and gain water breathing, night vision, continuous Dolphin's Grace I while directly in water or a bubble column, and underwater mining. Rain is disabled by default; Dolphin's Grace renewal stops on dry land or role loss without clearing naturally granted effects. Use the **Mermaid Appearance** screen to choose `Default`, `Ariel`, `H2O` or `Siren`, pick a base color or stock tint, optionally enable a base-to-fin gradient, and Apply, Cancel or Reset to Default. |
| Ghosty — Orders | Aim at a living mob or player within six blocks, press G and select 1–5 | Command movement or combat using the menu below. There is one active order by default, and new orders share a two-second cooldown. |
| Ghosty — Shriek | Aim and press J | A Warden-style sonic beam reaches ten blocks, penetrates walls and hits the nearest eligible target in its path. Deals eight HP (four hearts) on Normal difficulty, five HP on Easy, and bypasses armor. Eight-second cooldown on hit or miss. |
| Baaashi — Fireball | Aim and press R | Launches a projectile that deals four HP (two hearts) on a successful eligible impact and ignites the target for four seconds. Lasts up to five seconds in flight, stops at a wall or first entity impact, and leaves terrain intact. Eight-second cooldown. |
| Baaashi — Ignition Burst | Press B | Ignites eligible targets within four blocks and line of sight for four seconds. No direct impact damage or added knockback by default. Ten-second cooldown, independent of the fireball. |

Fire abilities leave terrain intact and do not start block fires. Fire-immune or wet targets cannot be ignited, and a longer existing burn is preserved.

### Ghosty's G menu

| Key | Order | Result |
| --- | --- | --- |
| 1 | Move Away | Sends the commanded target 15–20 blocks away from Ghosty, up to 20 seconds. |
| 2 | Follow Me | Makes the target follow Ghosty for up to 60 seconds. |
| 3 | Protect Me | Makes the target follow and defend Ghosty against a recent eligible attacker or combat target for up to 60 seconds. |
| 4 | Attack | Makes the commanded target attack the nearest eligible opponent within five blocks of Ghosty when the order is issued, for up to 60 seconds. The opponent stays selected until it becomes invalid; an unreachable opponent ends the order after five seconds without progress. |
| 5 | Release | Ends the active order immediately. |

Open G while looking at the intended target with a clear line of sight. Selections expire after ten seconds. Aim again and reopen the menu if the target moves out of range or the selection expires. Release works during cooldown and even when looking away from the commanded target.

A compelled player retains camera, chat and inventory controls while their movement or attacks are directed. Compelled attacks use the player's held weapon, including bows and crossbows, with normal ammunition and durability requirements. Ghosty and applicable protected allies cannot be hit by those compelled projectiles. Nearby eligible hostile mobs within six blocks of Ghosty avoid targeting them while an order is active, unless Ghosty attacks them directly.

Player Attack orders require server PvP to be enabled. Directed damage from Ghosty's orders, shriek and Baaashi's fire moves respects server PvP and team friendly-fire rules. Server operators can check role and order state with `/abberationz status [player]` and release an order with `/abberationz release <player>`.

## Group playtest

Test with matching clients in a disposable server world before using a live world.

- Poe should test a real second jump, a safe landing, normal fall damage and animal lure. K0so and Haunts should test their food, zombie and animal abilities.
- Tado and Ghosty should enter water and compare swimming, tails and dry-land appearance from another player's view. Ghosty should test each G order, the shriek and releasing a compelled player. Have a third player check that a compelled ranged attack hits its intended target while Ghosty remains unharmed.
- Baaashi should test both R and B on nearby eligible targets, with a wall and a protected teammate. Have an ordinary player test Fairy Wings and confirm their normal controls.

Report unexpected behavior with the character, ability/key, positions or setup, what happened, what you expected, and a screenshot or relevant client/server log if available. Include the JAR version or hash and the modpack used.

The repaired release passed essential local multiplayer regression checks. Physical controls, sound and observer visuals still benefit from hands-on playtesting. Compatibility with the actual server/client modpack, claims and region protection, and upgrading a legacy world remain unverified until the server's staging inputs are available.

## Build from source

Use JDK 25 and the included Gradle 9.8.2 wrapper. The runtime mod targets Java 21.

Windows:

```powershell
.\gradlew.bat clean build
```

Linux/macOS:

```sh
./gradlew clean build
```

The installable remapped JAR is `build/libs/abberationz-1.4.0.jar`.

## License and credits

Abberationz is available under [CC0 1.0](LICENSE). The original mod is by Xansidev. See [third-party notices](THIRD_PARTY_NOTICES.md) for dependencies, upstream sources and applicable licenses.
