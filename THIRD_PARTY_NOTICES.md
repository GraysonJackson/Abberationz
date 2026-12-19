# Third-Party Notices

This project references or bundles/depends on the following third-party components. Each component remains subject to its respective license terms.

## Mermod `3.3.2` (external runtime dependency, Modrinth `ORiydwz3` / `l0PIcrlD`)
- **Artifact**: `mermod-fabric-3.3.2+1.21.1.jar`
- **SHA-256**: `a4106a65ff3dfd31322dd9053a8f91e239b9c73ca688aadb6b9630a957f11b1d`
- **License**: MPL-2.0
- **Source**: https://github.com/ThatPreston/Mermod
- **Usage**: External Fabric mod integrated via version-gated adapter mixins (`abberationz.mermod.mixins.json`). Upstream Mermod code is not modified or redistributed in this repository.

## ForgeConfigAPIPort `21.1.3` (nested inside Mermod JAR)
- **Artifact**: `META-INF/jars/forgeconfigapiport-fabric-21.1.3.jar` (auto-loaded by Fabric Loader from Mermod `3.3.2`)
- **SHA-256**: `d819da19f9fe6fa6e100c92f867fdc219a8dd103446df4e6aa66ccf05245f8a8`
- **License**: MPL-2.0
- **Source**: https://github.com/Fuzss/forgeconfigapiport
- **Usage**: Transitive configuration library bundled inside upstream Mermod `3.3.2`.

## Architectury API `13.0.12+fabric` (external runtime dependency, Modrinth `lhGA9TYQ` / `WklfM1A0`)
- **Artifact**: `architectury-13.0.12-fabric.jar`
- **SHA-256**: `6caac47b3cdae0bcc6ccfbe31dbecc87dab5f43ac461a87f21c63498e8e90ca5`
- **License**: LGPL-3.0-only
- **Source**: https://github.com/architectury/architectury-api
- **Usage**: External runtime library required by Mermod `3.3.2`.

## Sparkweave RenderDoc Loader JAR (external local library — Phase 0 audit note)
- **Artifact**: `libs/Sparkweave-Common-0.510.0-renderdoc-loader.jar`
- **License**: See upstream license
- **Source**: https://github.com/Up-Mods/Sparkweave/blob/HEAD/LICENSE.md
- **Usage**: Carried over from the existing repository setup for Sparkweave runtime compatibility; review upstream license terms before redistributing.
