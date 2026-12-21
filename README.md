# Abberationz

A Fabric mod for scripted roleplay characters with their own abilities and items.

## Setup

Use Minecraft 1.21.1, Java 21, and Fabric Loader 0.20.1. Install the same mod and dependency versions on the server and clients.

- Fabric API 0.116.18+1.21.1
- Icarus 4.8.1 and Sparkweave 0.510.0
- Common Networking 1.0.21 and Resourceful Config 3.0.11
- Trinkets 3.10.0 and Cardinal Components Base and Entity 6.1.1
- Mermod 3.3.2 and Architectury API 13.0.12

## Character abilities

| Character | Ability | Default controls |
| --- | --- | --- |
| Poe | Attracts nearby animals with empty hands and can double jump | Space again in the air |
| Haunts | Gives animals orders | G, then 1–3 |
| K0so | Zombies ignore him until provoked, raw food diet and custom hearts | Automatic |
| Tado | Mermaid transformation | Enter water |
| Ghosty | Mermaid transformation, orders and a sonic shriek | Enter water, G then 1–5, J |
| Baaashi | Fireball and proximity ignition | R and B |

Ghosty's orders are Move Away, Follow, Protect, Attack and Release. Aim at the creature or player before opening the menu. Release is available while an order is active, even if the target is out of view. The Haunts menu supports the first three orders on animals. Keys can be changed in Options > Controls.

By default, Baaashi's fireball deals four health points of impact damage, the ignition burst reaches four blocks within line of sight, and both ignite targets for four seconds. They have separate cooldowns and leave terrain intact.

Fairy Wings can be equipped in the Trinkets cape slot. The item ID is `abberationz:fairy_wings`.

## Server configuration

The server creates `config/abberationz.json` on its first start. Add the Minecraft account UUIDs for Tado, Ghosty and Baaashi in their respective role arrays. An empty role list grants no new abilities.

```json
{
  "configVersion": 1,
  "enabled": true,
  "roles": {
    "tado": [],
    "ghosty": [],
    "baaashi": []
  }
}
```

The generated configuration also contains cooldowns, ranges, damage, mermaid styles and order durations. Set `enabled` to false to disable the new role abilities. Unknown mermaid tail names use the default tail. Other malformed configuration fields disable the new abilities on startup. Poe, Haunts and K0so retain their original username-based abilities.

Ghosty's menu holds a selection for up to ten seconds. Aim and reopen G if the target moves out of reach or the selection expires. An Attack order ends if it makes no progress for `orders.attackNoProgressGraceTicks` (100 ticks by default).

The server commands `/abberationz status` and `/abberationz release <player>` require operator permissions.

## Building

Use JDK 25 for the Gradle 9.8.2 build. The mod itself targets Java 21.

```powershell
.\gradlew.bat clean build test
```

On Linux or macOS, run `./gradlew clean build test`. The installable JAR is `build/libs/abberationz-1.4.0.jar`.

Keep character-specific code named around the character and its purpose, such as `K0soHeartMixin.java`. Keep comments short and explain anything that is difficult to follow.

## License

This project is available under [CC0 1.0](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) for dependencies and their respective licenses.
