# KloberPacks

A client-side Fabric mod for Minecraft Java 26.1 – 26.3 that turns the resource pack into something you can
edit from inside the game: browse every texture target, take an alternative from a bundled preset or an
installed pack, draw your own in a pixel editor, see it on your live player model, and export a standard
resource pack.

Built per Minecraft minor release. Each jar declares an exact version range and is compiled against that
release's mappings.

## Build

```
./gradlew build                              # Minecraft 26.3 (default target)
./gradlew build -Ptarget_minecraft=26.1      # or 26.2 / 26.3
./gradlew test                               # 138 unit tests, no game required
./gradlew runClient                          # dev instance in ./run
```

JDK 25. Output lands in `build/libs/kloberpacks-mc<version>-<mod_version>.jar`.

## Layout

| Path | Contents |
| --- | --- |
| `src/main` | Game-independent model: config, presets, texture references, pack planning, editor pixels |
| `src/client` | Screens, widgets, discovery, live preview, pack writing and activation |
| `src/versions/<v>` | The two per-release adapters (`VersionKeyMapping`, `VersionScreenOpen`) |
| `src/test` | JUnit 5 suite over the common source set |
| `src/client/resources/assets/kloberpacks/presets` | The nine bundled preset archives and their manifest |

`checkPresets` runs with `build` and fails if a bundled archive is missing or unreadable.

## Download

Grab the jar for your game version from the [latest release](https://github.com/qemvix/KloberPacks/releases/latest)
and drop it in `.minecraft/mods` beside Fabric API:

- [Minecraft 26.3](https://github.com/qemvix/KloberPacks/releases/download/v2.2.0/kloberpacks-mc26.3-2.2.0.jar)
- [Minecraft 26.2](https://github.com/qemvix/KloberPacks/releases/download/v2.2.0/kloberpacks-mc26.2-2.2.0.jar)
- [Minecraft 26.1](https://github.com/qemvix/KloberPacks/releases/download/v2.2.0/kloberpacks-mc26.1-2.2.0.jar)

Requires Fabric Loader 0.20.1+, Fabric API for the same Minecraft version, and Java 25. Each jar declares an
exact version range, so installing the wrong one is refused by the loader instead of failing later.
`SHA256SUMS.txt` next to the assets lets you verify them: `sha256sum -c SHA256SUMS.txt`.

## Keys

`K` opens the studio, `J` toggles every override at once. Both are remappable under
*Settings → Controls → KloberPacks*.

## Release

Release notes, checksums and the jars for every published version live in `release/v<version>/` and on the
[releases page](https://github.com/qemvix/KloberPacks/releases).
