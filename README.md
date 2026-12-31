# Just Belts

Conveyor belts for Minecraft that move items and fluids between chests, furnaces, tanks and other blocks with an
inventory. For NeoForge and Fabric.

![The four belts and the other blocks of Just Belts](.github/overview.png)

- **Belts** in four tiers move 75 to 600 packages per minute. A package holds up to one item stack
  or 64,000 mB of a fluid.
- **Two clicks** place a route, with curves, ramps and bridges over other belts.
- **Cargo Ports** connect belts to any block with an item inventory or a tank.
- **Cargo Lifts** move packages up or down.
- **Cargo Junctions** split, sort, join, balance and cross belts. Lay the belts, and the block knows what is in and what
  is out.
- **Cargo Warehouses** hold 1,024 stacks each. With On Demand, a Cargo Port orders from them what its machine needs.
- **Cargo Sensors** are belts with redstone dust. A comparator reads each package, redstone stops the belt there.
- **Cargo Voids** destroy what is too much. Redstone stops them.
- Belts keep moving in unloaded chunks.

Jade, JEI, REI, Sodium and Iris are supported and optional. With Mekanism on Minecraft 26.4.1, belts carry its gases too.
The Fabric version needs Fabric API and Forge Config API Port.

## Issues

Please report bugs and suggestions in the [issues](../../issues), with the Minecraft version, the loader and the version
of the mod.

## Branches

| Minecraft | Branch |
|---|---|
| 26.1.2 | `main` |
| 26.2 | `mc/26.2` |
| 26.3 | `mc/26.3` |
| 26.4.1 | `mc/26.4` |

## Building

Needs Java 25.

```
./gradlew build                 # jars in neoforge/build/libs and fabric/build/libs, and the unit tests
./gradlew runGameTestServer     # GameTests
./gradlew runTest               # NeoForge client in the test world
./gradlew :fabric:runClient     # Fabric client
```

- `common/`: code and assets shared by both loaders
- `neoforge/`, `fabric/`: loader-specific code
- `linecore/`: the belt simulation, without any Minecraft dependency

## License

All Rights Reserved. The source code is public for transparency: you may read it and build it for your own use, but not
reuse it or publish modified versions. Modpacks, videos and streams are allowed. See [LICENSE](LICENSE) for details.
