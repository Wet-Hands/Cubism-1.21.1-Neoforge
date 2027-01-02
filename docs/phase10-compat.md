# Phase 10: other mods

## All together

The scenes of `-Pedges` ran once with Sodium, Iris with Complementary Unbound, Distant Horizons, Lithium, Chunky,
Lithostitched, Entity Culling, both maps of Xaero, Sound Physics and Simple Voice Chat in one game. The edges looked as with
each mod alone, the teleports of both maps landed on the block, and a voice and the sound rays went over the edge. The game
tests passed with Lithium, Chunky, Lithostitched, Simple Voice Chat, Alternate Current and ServerCore together.

## Sodium

Sodium 0.8.12 to 0.8.15 for 1.21.1 works. The game refuses to start with an older one: 0.6 has other internals.

As upstream, each face of the cube has a Sodium section manager of its own (`SeamFaces`). The one of the camera face is
Sodium's, and the others draw from where the camera would be in their face, turned onto the side of the cube. `TurnedFaces`
then draws only the entities and block entities of the other faces. What differs from upstream:

- The light of the faces comes from the stacked lightmap of `FaceLightmaps`. The vertices of Sodium have no free bits for
  the weights at an edge, so `TerrainShaderPatch` works them out in the shader.
- Sodium draws no ground further below the camera than the view distance, and a planet from space was empty. The distance
  now grows as the fog clears with the height.
- `pack.mcmeta` tells Sodium that `light.glsl` is no problem, or it warned about the mod on the title screen.

### Checked

All runs used a Tiny cube and software rendering. The screenshots were compared with runs without Sodium by eye.

- 0.8.15: the scenes of `-Pedges`, the whole client test, and a tour with a night edge, the Nether, the End and back.
- 0.8.12: the scenes of `-Pedges`, with the jar built for 0.8.15. 0.8.13 and 0.8.14 were only compiled against.
- 0.6.13: the game stops with the message that names the version it needs.

```bash
./gradlew :neoforge:runClientTest -Pedges -Psodium
```

### Not checked

- Frame rate and memory. Each face that loads starts build threads of its own, as upstream.
- A real GPU, a large cube, edges other than up to east, and two players. For shader packs, see Iris.
- Ground of the camera face that still loads does not hide the next face behind it, as it does without Sodium.

## Iris

Iris 1.8.14-beta.1 works. The game refuses to start with an older one, which needs Sodium 0.6. Iris itself does not start
without Sodium.

As upstream, Cubism edits one shader pack while Iris loads it: **Complementary Unbound r5.10.1** (`CubeShaderPatch`). Its sky,
sun, time of day, light, shadows, fog, clouds and aurora then follow the cube. Other packs load without the edits. They get
the sun of the cube, but take the world for flat. What differs from upstream:

- The programs of the pack get the frame of a folded face as loose uniforms (`IrisFaceUniforms`), as 1.21.1 has no uniform
  buffers. `IrisSodiumShaderMixin` does this for the terrain of Sodium and `IrisLodProgramMixin` for Distant Horizons.
- Two edits found nothing in r5.10.1, and are fixed: the shadow of the clouds, and the colored light at a crossing.
- One edit is new: the pack draws no distant water with only sky behind it, so the sea of Distant Horizons was gone near an
  edge.
- The planet draws into the sky buffer of the pack with the shader of Cubism (`IrisLink`), under the clouds of the pack.
- With a pack, the sky of vanilla draws, turned to the sun of the cube. The stacked lightmap is off, as no pack knows it.
- The parts for Voxy are left out. There is no Voxy for 1.21.1 on NeoForge.

### Checked

All runs used a Tiny cube, Sodium 0.8.15 and software rendering. The screenshots were judged by eye beside runs without Iris.

- The scenes of `-Pedges` with the pack: ground, water, glass and entities over an edge, the walk and the ride over it.
- The same scenes with Iris and no pack: they match the run without Iris.
- Rain, evening, night, the Nether, the End and the way back, and the planet from space by day and by night.
- The three cloud styles of the pack: Unbound, Reimagined and the clouds of vanilla.
- Distant Horizons 3.5.0 with the pack: the same scenes, and distant ground and water at full detail near an edge, at day and
  in the evening, and from space. On the software renderer the detail took about four minutes to come. Until then, the ground
  is flat tiles, as without Iris.
- Every edit of the pack finds its place in r5.10.1, but for those that are only for Euphoria Patches.
- 1.8.12: the game stops with the message that names the version it needs.

```bash
./gradlew :neoforge:runClientTest -Pedges -Psodium -Piris -Pshaders
./gradlew :neoforge:runClientTest -Pedges -Psodium -Piris -Pshaders -Pdistanthorizons
```

`-Pshaders` downloads the pack from Modrinth. Without it, Iris runs with no pack.

### Known limits

- The last rows of blocks before an edge, which belong to the next face, are brighter than the ground beside them. From the
  code, their tops count as walls on that face, and the pack gives walls more light. The edits of upstream do the same.
- The clouds of vanilla overlap by a cell or two at the edges, as the program of the pack does not cut them there.
- With a pack that is not edited, every face has the time of day of the camera face.
- From its code, entities on the other faces cast no shadow.
- In orbit there is no glow of air around the planet.
- In two of three runs of `-Pedges`, the hand was black for the first seconds in the world. The cause is not known.
- The log has warnings about `BIOME_PALE_GARDEN` and other names. The pack asks for things that are newer than 1.21.1.

### Not checked

- Frame rate, a real GPU, larger cubes, edges other than up to east, and two players.
- The aurora and the colored light of the pack. No screenshot shows them.
- Upstream on 26.3 with the same pack, side by side.
- Most options of the pack, Complementary Reimagined, Euphoria Patches, and every other pack.

## Lithium

Lithium 0.15.4 works. `neoforge.mods.toml` turns off the seven options that upstream turns off, because they take over the
collisions, hoppers and redstone that Cubism changes at the edges. The port also turns off `mixin.block.fluid.flow`: from
the code, that water looks for the way down in the storage past an edge, not on the next face. Lithium lists the options in
its log. Everything else of Lithium stays on.

### Checked

- All 32 game tests. Without the options, the tests of the border, of redstone and of hoppers failed.
- A client with Lithium, Sodium and Distant Horizons together, see below.

```bash
./gradlew :neoforge:runGameTestServer -Plithium
```

### Not checked

- The speed, other versions, and whether `mixin.block.fluid.flow` breaks water: the game tests did not show it.

## Performance mods

Most performance mods need nothing from Cubism. These did:

- **Entity Culling** 1.12.3: it traces from the camera through storage, where another face lies far away. An entity or a block
  entity of another face is now never culled. Entity Culling also gives an entity that vanilla does not draw only a part of
  its tick, and the mobs that `TurnedFaces` draws walked over the next face without turning their bodies.
- **More Culling** 1.0.11: it compares the camera with the stored place of signs, item frames and beacon beams. These culls are
  off while the other faces draw, and stay on for the face of the camera.
- **BadOptimizations** 3.0.3: `neoforge.mods.toml` turns off its caches of the sky color and of the lightmap. Each face has its
  own time of day, and these caches keep one color and one light.
- **Alternate Current** 1.9.0: its redstone dust ended at an edge. It now goes over the edge.
- **ServerCore** 1.5.19: its activation range, which is off by default, measured in storage, so mobs across an edge stood still.
  It now measures over the edge.
- **C2ME** 0.4.0-alpha.0.124: the game stopped while a world loaded, because Cubism put its terrain into functions that C2ME had
  compiled already.

The game refuses to start with **ScalableLux** and **Moonrise**. ScalableLux brings the light engine Starlight, which reads a
square of chunks in storage. Its light ended at an edge, and the world would have kept that light. Moonrise holds the same
engine and replaces the code of explosions that Cubism changes, so the game stopped while it started.

### Checked

All runs used a Tiny cube, and the clients software rendering. The game tests passed with each of these mods alone:

- With the changes above: Alternate Current and C2ME, with a new test for dust on glass at an edge.
- Before the changes above, without a failure: Lithium (see above), FerriteCore 7.0.3, ModernFix 5.29.2, ServerCore,
  Krypton FNP 0.2.28.1, Noisium Forked 2.7.0, zfastnoise 1.0.13, Clumps 19.0.0.1, AI Improvements 0.5.3, Saturn 0.1.5,
  Ksyxis 1.4.6, Structure Layout Optimizer 1.0.14, Does It Tick 2.0.2, Immersive Optimization 0.3.1, Packet Fixer 3.3.1,
  Let Me Despawn 1.26.11.1, FastEvent 1.1.2 and More Culling.

They also passed with Lithium, FerriteCore, ModernFix, ServerCore, Alternate Current, Krypton FNP, C2ME and Clumps together.

The scenes of `-Pedges` ran with each of these mods, and the screenshots were compared by eye with a run without mods:

- Entity Culling, More Culling, BadOptimizations, ImmediatelyFast 1.6.16, Dynamic FPS 3.11.4, Particle Core 0.3.3,
  Cull Leaves 4.1.1, Gnetum 3.3.8, AsyncParticles 21.1.5.1-alpha.3 and OBE 2.0.0-beta.10
- With Sodium 0.8.15: Sodium Extra 0.9.7, Better Block Entities 1.3.5, Flerovium 1.2.1 and Sodium Leaf Culling 2.0.2
- Together: Sodium, Sodium Extra, Lithium, Entity Culling, More Culling, BadOptimizations, ImmediatelyFast, Dynamic FPS,
  Particle Core, FerriteCore, ModernFix, ServerCore, Alternate Current and Clumps

Three changes were also compared with runs that left them out, by code that is not in the mod:

- Entity Culling: a cow on the east face turned its body with the change, and did not without it.
- More Culling: signs on the south face kept their text with the change, and one in each view lost it without.
- ServerCore with its activation range on: a pig across an edge stayed active with the change, and not without it.

```bash
./gradlew :neoforge:runGameTestServer -Palternatecurrent -Pservercore
./gradlew :neoforge:runClientTest -Pedges -Pentityculling
./gradlew :neoforge:runClientTest -Pedges -Pbadoptimizations
```

### Known limits

- Entity Culling and Better Block Entities save nothing on the other faces: `TurnedFaces` draws what lies there without them.
  From its code, a block entity that Better Block Entities puts into the terrain draws twice there.
- From its code, Immersive Optimization takes the distance to block entities, and in single player what the camera sees, in
  storage. Things across an edge may tick less often.

### Not checked

- The speed. No run measured whether these mods make a cube faster.
- Item frames, maps and beacon beams with More Culling. Only signs were looked at.
- Other versions, a real GPU, two players, a client on a server with these mods, and options other than the defaults, except
  for the activation range of ServerCore.
- What the mods do in a cube world outside the scenes and the tests, such as the particles of Particle Core and AsyncParticles.

## Forgified Fabric API

Its biome module keeps the seed of the world in the climate sampler of a level. A cube had a new sampler without it, and no
cube world started with the mod (`this.seed is null`). `RandomStateMixin` now puts the functions of the cube into the sampler
that is there.

The game tests passed with it and Do a Barrel Roll together:

```bash
./gradlew :neoforge:runGameTestServer -Pfabricapi -Pbarrelroll
```

## Do a Barrel Roll

Do a Barrel Roll 3.7.3 works. It needs Forgified Fabric API. A crossing keeps the roll, as upstream: a driver that is not in
the mod glided over the edge between the top and the east face four times, twice level and twice with a roll that it set, to
the left and to the right. The glide went on at the same speed, the look turned with the face, and the screenshots before and
after the crossing join. Not checked: the other edges, steering with a mouse, and two players.

## Distant Horizons

Distant Horizons 3.5.0 works. The game refuses to start with an older one: the ground search that Cubism changes is new in
3.5.

As upstream, the terrain of each face draws once with the camera turned into that face (`DhFaces`), the detail and the load
order go by the distance on the cube, and the terrain outside the faces is not made. What differs from upstream:

- On 1.21.1 Distant Horizons draws with OpenGL. `GlShaderMixin` patches its shaders as they load, and `GlTerrainShaderMixin`
  sets the values of each face. The mixins of upstream for the renderer of 26.3 have no use here.
- The light of the faces comes from the stacked lightmap of `FaceLightmaps`, with the same shader code as for Sodium.
- The quick first pass uses the ground of the cube (`RoughHeightFinderMixin`). Distant Horizons would build a generator of
  its own for it that knows no cube.
- The spyglass gives no extra detail on the cube: its cone lies in storage.
- Ground of Minecraft with no distant terrain behind it yet stays. Distant Horizons fades it into the sky, and from high up
  the ground was gone until its distant terrain came.

The six faces lie in a row in storage, and Distant Horizons keeps a square around the player. All six show only when the
square holds the row. Its default radius of 256 chunks is enough for cubes of up to 48 chunks. A cube of 80 needs 342, one
of 128 needs 486 and one of 256 needs 870. With less, the faces furthest along the row are missing.

### Checked

All runs used a Tiny cube, 3.5.0 and software rendering. The screenshots were judged by eye.

- The six faces from the ground, over an edge, at dusk and from space, from above and from below, once with only the quick
  first pass and once with chunks. The same with Sodium and Lithium.
- The scenes of `-Pedges`, compared with a run without the mod, and one place each in the Nether and the End.
- A dedicated server starts with it and finds its structures. No client joined that server.
- 3.4.1: the game stops with the message that names the version it needs.

```bash
./gradlew :neoforge:runClientTest -Pedges -Pdistanthorizons
```

### Not checked

- The game tests: Distant Horizons does not start on the server of the game tests.
- Frame rate, a real GPU, larger cubes, two players, and distant terrain sent by a server. For shader packs, see Iris.
- In the End, dark pillars stand far out in the void. From its code, the quick first pass of Distant Horizons repeats the
  obsidian pillars there as if they were trees. Nothing of Cubism runs in the End, but no run without Cubism confirmed it.

## Chunky

Chunky 1.4.23 works. On a cube, `/chunky selection` and the default selection are the rectangle of storage that holds the
six faces, so `/chunky start` makes the whole cube (`CubeBorder`). The Nether has a rectangle of its own:

```
/chunky start
/chunky world minecraft:the_nether
/chunky start
```

Between the faces lie chunks with nothing in them. Chunky makes those too, but they are quick.

### Checked

- A dedicated server with a Tiny cube: the overworld (20,591 chunks) and the Nether (4,239 chunks) ran to 100%.

### Not checked

- Larger cubes, other shapes and patterns of Chunky, and the screens of Chunky's map add-ons.

## Terrain mods

A cube has noise settings of its own, `cubism:seam` and `cubism:seam_nether`. They used to hold a copy of the terrain of
vanilla, so a terrain mod did nothing on a cube. Now they take everything but the height from the settings of vanilla that
the mods and data packs change (`CubeTerrain`). When a data pack replaces the whole overworld or Nether, the cube stays and
takes the biomes and the terrain of the pack. Without a terrain mod, the terrain stays as it was.

Terrain on a cube reads its noise by the place on the cube, not in storage, or it would end at the edges. Cubism knows the
functions of vanilla. For the functions of other mods, a compat mixin implements `PlacedFunction`:

- **Lithostitched** 1.8.1: its noises, cells, shifts and axes, the biomes that it injects, and its structure pools.
- **Tectonic** 3.0.28: its noise.
- **TerraBlender** 4.1.0.8: the regions, which are flat, become cells of a 3D pattern that the cube cuts (`CubeRegions`).

A mod with a function of its own that reads the position, and that is not in this list, has a break in its terrain at the
edges.

The Nether can be up to 256 high, as with Amplified Nether. A Nether that does not start at Y 0 or that is higher keeps the
terrain of vanilla, and the log says so.

### Checked

All on a dedicated server with a Tiny cube and one seed. For each set, up to 2,000 points on the edges were computed from
both faces, and every terrain function gave the same value on both.

- Tectonic with Terralith
- Tectonic alone, with its options "alternate continents scaling" and "alternate erosion scaling" on, which use
  `ConfigNoiseMixin`, and with both off
- Biomes O' Plenty with Regions Unexplored
- Oh The Biomes We've Gone with Continents and Amplified Nether
- Terralith with Continents, Geophilic, Incendium and Nullscape
- Nothing but Lithostitched, and no mod at all: the same surface and terrain functions as before this change, compared at
  each column

Whole worlds, the overworld and the Nether, were made with two sets, without an error:

- Terralith, Tectonic, Towns and Towers, Moog's Voyager Structures and four of YUNG's mods. A client joined this world, and
  the floating islands of Terralith went on over an edge.
- Biomes O' Plenty, Amplified Nether and When Dungeons Arise. The ground meets at the edges as in vanilla.

A world with Terralith and YUNG's strongholds and fortresses was still a cube after a restart.

### Not checked

- Every other option of these mods.
- Other sizes of the cube, except for the starts of structures below, the frame rate, and the time to make a world.
- A data pack that replaces a whole dimension, in a world of its own. A game test covers how the cube takes it.
- The End. It is not a cube, so Nullscape and other mods for the End need nothing from Cubism.
- The biome sizes on the Customize screen: they know only the biomes that the screen lists.
- Generators that replace the chunk generator of vanilla. They make no cube.

## Structure mods

Structures of data packs use the types of vanilla and need nothing. Many mods have a jigsaw structure type of their own.
`StructureKinds` knows one by its fields: it holds the template pool that it starts from. Such a structure now stands on the
ground, folds over an edge and keeps its rooms whole, like a village. The placers of YUNG's API and Moog's Structure Lib take
the same rule as the one of vanilla by a compat mixin.

Some mods replace strongholds or Nether fortresses, and turn those of vanilla off. They spread them over an endless world,
and a small cube had none, so there was no way to the End. A cube now puts them where it guarantees those of vanilla. This
holds for every structure that an eye of ender leads to, and for every Nether structure in which blazes spawn. A stronghold
on a cube also generates in biomes that the mod leaves out.

### Checked

The starts of every structure set were made on cubes of 24 to 64 chunks, without an error, with these mods:

- YUNG's Better Dungeons, Mineshafts, Nether Fortresses and Strongholds
- Moog's Voyager Structures and When Dungeons Arise
- ChoiceTheorem's Overhauled Village and Dungeons and Taverns
- Towns and Towers, Explorify, Structory and Structory: Towers

YUNG's Better Strongholds had a stronghold with its portal room for each of 40 seeds on a Tiny cube, and `/locate` found it,
also with Terralith and after a restart. `/locate` found YUNG's fortress in the Nether.

```bash
./gradlew :neoforge:runGameTestServer -Plithostitched
```

### Known limits

- YUNG's Better Nether Fortresses writes its legs past Cubism. A leg that stands past the edge of the ground ends in the air
  at the edge of its face, and does not go on to the next face as those of vanilla do.

### Not checked

- The buildings by eye. The runs count pieces and cut pieces, not how a building looks at an edge.
- Large structures that are not made from template pools. They must fit on one face, so they are rare on a small cube.

## Sable and Create Aeronautics

Sable 2.0.7 works, with Create 6.0.10 and Create Aeronautics 1.3.3. Sable moves the ships of Aeronautics, and all
of the support is for Sable: Aeronautics asks it for the pull and the air at a place. Only its ropes have mixins.

Before this, the game crashed at the start. Sable replaces some methods that Cubism changes too. `CoreMixinPlugin` leaves
out two mixins of Cubism when Sable is there, and the integration does their work in the code of Sable.

- A ship keeps its blocks in a plot far out in storage and has a pose in the world. `ShipCrossing` moves that pose to the
  next face when the center of the ship is past the diagonal, with its speed. All that hangs on the ship goes in the same
  step: ships that it touches or is tied to, ropes, and all who stand or sit on it.
- The pull goes to the cube at each place, and the air gets thin with the distance from it. Balloons, propellers and
  levitite follow.
- The engine pulls in many small steps, and Cubism turns that pull to the cube before and after each step. So a ship that floats stays
  in its place over every side, as in a world without a cube.
- The physics engine gets the blocks of the next face past an edge, so a ship lands on them (`ShipTerrain`).
- The client holds every ship in the region of the local player (`ShipView`), as the renderer and the collision of Sable
  know one frame only. A ship of another face can be seen and clicked.
- The space region is stored close beside the faces: its middle is 2,272 blocks from the origin for a Tiny cube, and under 5,000 up
  to Giant. The physics engine rounds positions to 32-bit numbers. At 10 million blocks out, where the region was, a ship moved in
  steps of a whole block. The region ends 1,000 blocks past the exosphere on the side of the faces, with a wall, and goes on for 1.5
  million blocks on the others. A player who logged out in the old region comes back at the same place beside the planet, with
  what they ride. Blocks and ships that were left in the old region stay there, out of reach.
- A rope of Aeronautics between two blocks goes over an edge. It lies in the frame of the face that it starts on, with the far
  end held where that shows there. A player who slides along it goes over the edge too.
- Players build on ships over a cube. Else blocks can only be placed where a face stores them. Across an edge from the ship, a block
  that looks at the player, such as a furnace, can face another way.
- A ship that turns back into blocks over an edge puts them on the face that owns the place. A block that cannot lie on its
  side, such as a chest, drops with what is in it.

### Checked

- The game tests of `ShipTestCases` on a Tiny cube, at the edge from up to east: a ship falls over the edge with no step in
  its place, turn and speed; it is pulled to the cube; it lands on the next face and falls when that ground goes; a pig rides
  over the edge; a towed ship and its rope come along; a ship tied to the world stays; blocks go to the next face; a raycast
  hits the ship. With Aeronautics, levitite floats and a hot air balloon lifts away from the cube on the diagonal.
- The game tests of `RopeTestCases`: a rope over the edge by clicks, its cost, saving and loading of both ends, breaking one end,
  and a winch that pulls it in. They fail without the mixins.
- A client with software rendering: a rope from both faces and from the corner, one hung by the keys of the player with its
  preview, and a slide along a rope over the edge and back.
- A client with software rendering: a player stands on a ship that flies over the edge, then goes back to the up face, looks at the ship
  on the other face and breaks a block of it. Run with Sable, with Create and Aeronautics too, and with Sodium. The
  screenshots were looked at by eye.

```bash
./gradlew :neoforge:runGameTestServer -Psable -Pcreatemod -Paeronautics
./gradlew :neoforge:runClientTest -Pships -Psable -Pcreatemod -Paeronautics
./gradlew :neoforge:runClientTest -Paddons -Psable -Pcreatemod -Paeronautics -Paerocables
```

One older test fails with all three mods, because of the test and not of the cube: `everymixinapplies` loads the mixins of
all mods on the server, and those for the client cannot load there. All tests pass without the mods.

### Known limits

Most of these are known from the code, not from a run.

- Blocks become a ship on one face only. What lies past the diagonal stays behind.
- A ship that is tied to the world by a rope or a bearing does not cross. It hangs over the edge until it is free.
- Mobs and items on one face do not touch a ship that hangs over from the next. The local player does.
- Raycasts of the server, such as those of arrows and mobs, do not hit a ship of another face.
- Ropes sag straight down in the frame of their face, also over an edge.
- A rope of Aeronautics on a ship shows in the wrong place to a player on another face than its ship.
- A rope cannot go from a ship to a block or a ship of another face.
- A redstone link on a ship measures its range in storage, so it does not reach over an edge.

### Not checked

- A real GPU, shader packs, other edges, corners, large cubes, and ships of more than about 200 blocks.
- Ships in space and in the Nether, two players, a dedicated server with a client, and a restart with a ship over an edge.
- Building and steering a ship by hand: the tests make their ships and move them with code.
- The other blocks of Aeronautics, such as propellers, gyroscopes and wheels, and other versions of the mods.

## Create

Create 6.0.10 works over the edges. Its machines look at the blocks beside them, and past an edge those are stored on the
next face, turned. The server already maps a block there to its owner, but not a block entity, which is where most of
Create lives. The code is in `dev/cubism/neoforge/compat/create`, in the `neoforge` module, as Create needs NeoForge.

- **Any mod:** a lookup of a capability past an edge finds the block of the next face, with the side turned
  (`transfermixin`). Item and fluid transfer of other mods that use it work the same way.
- **Shafts and cogs** turn each other over an edge, and a gearbox in the corner turns the edge.
- **Pipes and pumps** go on over an edge. A pipe that turns the edge goes in the corner.
- **Funnels, chutes, basins, frogports, packagers and other machines** find their neighbor across an edge.
- **Belts, drains and saws** hand an item that comes to the end at an edge around the corner to the machine there.
- **One belt** also bends over an edge (`EdgeBelt`). Place a shaft on each face, both along the edge and in line, and click
  them with a belt connector, or make a belt longer over the edge with connectors. Each cell is stored with its own face and
  has the direction of that. The cell on the diagonal is where the belt turns, and has its own models. The place of an item
  on the belt is a distance from its start, as in Create, and only what looks for the cell or draws it follows the bend.
- **Chain conveyors** connect over an edge (`EdgeChain`), and packages and players go over with the chain. The length and
  the cost are those on the cube. A player who hangs on the chain comes to the next face on the way, and hangs down there.
  The slope limit of Create does not count over an edge, as the wheels of two faces stand across each other.
- **What is linked by two clicks** can have the edge between the two: a display link and its target, a station, signal or
  observer and its track, a frogport and its chain. The stored offset is the plain one, and only the range is measured on the
  cube.
- **Ejectors** throw over an edge, and **mechanical arms** reach over it. A **redstone link** measures its range on the cube.
- **Contraptions**, such as those of a piston, put their blocks on the face that owns the place, with what is in them. A
  block that cannot lie on its side, such as a depot, drops with its items.
- **Tracks** join at an edge: lay them straight at it on both faces, up to the last block of the ground. The two ends are one
  point of the cube, so no block goes in the corner. In the graph of the tracks they get a link without a length, as at a
  portal, and stations are found over it (`CubeTracks`).
- **Curved tracks** bend over an edge in place of that sharp corner (`EdgeCurve`). Lay one as any curve of Create: click a
  track of one face that runs straight at the edge, then a track or the ground of the next face in line with it. The curve
  is a quarter of a circle, as wide as it fits between the two, from 3 blocks up to the longest curve that Create allows.
  It costs what a curve of its length costs, and it breaks and drops as one. It goes below the corner, by about 0.4 of its
  radius, and a train goes through blocks: dig the corner away, as for any curve of Create through a hill. Each end is stored
  with its own face, and only the shape between them is turned into one frame.
- **Trains** drive over as one entity. A carriage hangs in the frame of the face where it lies flatter, and goes into that of
  the next one on the way (`CarriageMixin`, `CarriageTurn`). Riders come along. Near an edge the body of a carriage and its
  riders are placed along the up of the carriage. Create places them straight up, which is another way on the next face, and
  they jumped by up to a block there.
- **Flywheel**, the renderer of Create, draws machines only where they are stored. On the other faces the renderers of Create
  draw them. It also read the stacked lightmap of `FaceLightmaps` as one map, and all machines on a cube were black.

### Checked

- The game tests of `CreateTestCases` on a Tiny cube, at the edge from up to east: a shaft, a gearbox and cogs over the
  edge; a pump that pushes and one that pulls; a chute and a funnel; a belt on each face and a depot; an ejector; an arm; a
  redstone link; a piston that puts a barrel with items over the edge; tracks that join, and part when either end is broken;
  a train of two carriages with a pig on it that goes over, and one that also comes back, without a jump in place or
  heading; a train that finds its way to a station over the edge and stops there. With the mixins for Create left out, all of
  these fail but the arm: it only aimed at the wrong place, which the test does not see.
- Game tests of the curved track: a player without creative mode lays one by clicks from each of the two faces, pays for it,
  breaks it from the other face and gets the tracks back; it goes when a track at its end is broken; it is the same after
  saving and in a packet; a place beside the line is refused. It fits at all edges of the cube, from both sides. The train
  goes over it and back, and finds a station behind it.
- How even the ride is, at 0.4 blocks per tick, by the middle of the body of a carriage: over a curve of 7 blocks it moves
  0.38 to 0.70 blocks in a tick, over the sharp corner 0.18 to 1.19.
- Game tests of the links (`CreateLinkTestCases`), at the same edge: a player without creative mode lays a belt over it by two
  clicks and pays one connector; items go over it to a depot, in both directions, and into a funnel on the next face; items
  come on from the side there; a pig rides over it; it grows over the edge cell by cell with connectors, and shrinks back
  with a wrench. A belt fits at all edges of the cube, from both sides, and breaks as one from either face. Two conveyors are
  connected, turn at one speed, cost what their distance costs, bring a package to a frogport on the next face, and give the
  chain back. A display link writes the speed of a speedometer on a sign over the edge. A station gets a track over the edge.
  With the mixins for these left out, all of them fail.
- The same tests with Sable and Aeronautics too.
- A client with software rendering: the machines and the train seen from both faces and from the corner, and a player that
  rides the train over the edge. Run with Create alone, and with Sable, Aeronautics and Sodium too. Flywheel used its
  indirect backend. The screenshots were looked at by eye.
- In both of these clients a curve is also shown before it is laid, laid, pointed at and broken from the face of its far
  end, by the keys of the player. On the ride over the curve at 0.25 blocks per tick, neither the player nor a carriage
  moves more than 0.73 blocks in a tick, and the look turns by at most 11 degrees.
- A client for the links: belts in both directions with items on them and a station, seen from both faces and from the
  corner; by the keys of the player, a belt is previewed, laid and broken, and a chain is previewed and laid from face to
  face, then pointed at with a wrench and ridden over the edge, around the wheel there and back. The middle of the player
  moves at most 0.66 blocks in a tick. Run with Create alone, with Flywheel on its instancing backend and with Flywheel off,
  and with Sable, Aeronautics and Sodium too, on the instancing and the indirect backend.
- In these clients some belts and shafts are missing from some views with the indirect backend. This comes from the software renderer (llvmpipe): in the
  culling shader of Flywheel, `textureSize` gives the size of a wrong mip level when the first machine of a group is out of
  view, as those stored for another face are. With the size computed in the shader instead, all of them draw. Not seen on a
  real GPU, as none was used.

```bash
./gradlew :neoforge:runGameTestServer -Pcreatemod
./gradlew :neoforge:runClientTest -Pmachines -Pcreatemod
./gradlew :neoforge:runClientTest -Plinks -Pcreatemod
```

### Known limits

Most of these are known from the code, not from a run.

- Tracks cross an edge only in a straight line. A turn, a slope or a diagonal track at an edge ends there, and so does a
  track beside a corner of the cube. A curved track over an edge cannot turn to the side as well.
- Blocks in the off hand are laid under the straight tracks up to a curve over an edge, but not under the curve, and the
  rollers of a train leave it out. Mobs do not keep off it.
- A train is put together and taken apart on one face only.
- One tank or vault, or one contraption cannot span an edge.
- A belt goes over an edge only flat on both faces and straight at it, and over one edge. A slope can not follow on the same
  belt, and a belt around a corner of the cube is refused.
- The blow of a fan stops at an edge.
- Factory gauges connect only on one flat wall in Create, so they do not connect over an edge.
- With Flywheel, the mark of a signal or observer on a track of the next face shows only from that face.
- A block that cannot lie on its side, such as a depot, must stand on the ground of its own face.
- An ejector throws in the frame of its face. A player or mob that it throws falls by the pull of the cube, so it can land
  elsewhere than an item.
- A player who walks on the roof of a train does not stay on it while it goes over. Riders on a seat do.
- Machines that Flywheel draws near an edge have the light of the camera, without the blend to the next face.

### Not checked

- A real GPU, Iris and shader packs, other edges, large cubes and other versions of Create.
- A dedicated server with a client, two players, and a restart with a train over an edge.
- Signals, observers and tunnels, presses and other machines at a belt over an edge: they use the code of what was checked, but
  no test places them. The clicks that aim a frogport, and a restart with a belt or chain over an edge.
- Signals and stations on a curve over an edge, and one with girders.
- Building by hand, but for the curved tracks, belts and chains: the tests place their blocks with code. The aim of ejectors and arms over an edge is set in client code
  that no test clicks.
- Signals, schedules, trains that meet at an edge, and cargo on a train that goes over.
- Basins, frogports, packagers, drains, saws and gantries at an edge, and what a contraption hits as it hangs over one.

## Create: Power Grid

The wires of Create: Power Grid 0.6.2 go over the edges. The electricity did not mind them: it goes from one end of a wire to the
other wherever these are. But a wire was too long as soon as its ends were on two faces, and what shows of it is an entity
with a place. A wire now lives in the frame of one face, with its far end past the wedge of that (`EdgeWires`).

- **Hanging wires** hang from a terminal of one face to one of the next. The length, the cost and the sag are those on the cube.
- **Wires along blocks** follow the ground around an edge, with more clicks on either face. They can be cut past the edge, and
  each part is then stored with the face that it starts on.
- **Cords** go from socket to socket over an edge, and their strands to terminals past it. **String lights** light the blocks
  of both faces.
- **Bare wires** shock who touches them on either face.
- **The player** sees the preview of a wire over the edge, and can point at a wire, cut it and go on with it from both faces.
- **A click** on a block: Power Grid looks again for what the player looks at, and did nothing when that was another block. On a
  server that look does not know of the camera that leans near an edge. On a cube it now takes the block that was clicked.

### Checked

- The game tests of `PowerGridTestCases` on a Tiny cube, at the edge from up to east, by clicks of a player without creative
  mode: wires hang over the edge, a voltage gauge there reads the source, the wires cost what their length costs and come back
  when an end is broken; wires follow the ground over the edge, are cut there, and lose their start; a cord and its strands;
  string lights with their light on both faces; a pig that is shocked on the next face. A wire hangs over all edges of the cube,
  from both sides. With the mixins for Power Grid left out, all eight of these tests fail. The other game tests pass with
  Power Grid, and without it.
- The same wire tests with Sable, and with Sable and Aeronautics. In those runs `everyMixinApplies` fails, as it does with Sable
  and Create but without Power Grid and this change: it loads a class of the client on the server.
- The way that a wire along blocks takes over the edge is the one it takes over the same ledge on one face. 18 pairs of places
  were compared. Some of these ways go through the ground, on the ledge as well.
- A client with software rendering: wires of all kinds from both faces and from the corner; by the keys of the player, a wire is
  previewed and hung, one is previewed and laid along the ground, and that is cut past the edge. The player points at the
  hanging wire from both faces. Run with only the mods that Power Grid needs, and with Sodium, Sable and Aeronautics too. The
  screenshots were looked at by eye.

```bash
./gradlew :neoforge:runGameTestServer -Pcreatemod -Parchitectury -Ppowergrid
./gradlew :neoforge:runClientTest -Pwires -Pcreatemod -Parchitectury -Ppowergrid
```

### Known limits

- A wire between a ship of Sable and a block of another face is not handled.

### Not checked

- A real GPU, Iris and shader packs with Power Grid, large cubes, and other versions of Power Grid.
- A dedicated server with a client, and two players.
- A restart with a wire over an edge: the tests save and load the wires one by one.
- A wire at a corner of the cube, where three faces meet.
- The other blocks of Power Grid at an edge, such as its generators and transformers, and its add-ons.

## Add-ons of Create

Other add-ons of Create also have things that reach from one block to another, and these now go over the edges. For most of
them the distance was the problem: on two faces that are stored far apart, a wire was too long, or it was drawn into space.
The far end is now taken where it shows on the face of the first one (`AcrossEdges`). The lines and boxes that Create and its
add-ons draw around blocks (the `Outliner`) show on the face that they are on.

- **Create Crafts & Additions 1.7.2**: a wire between connectors has the length and the cost that it has on the cube, carries
  energy, and hangs to where the other connector shows.
- **Create: New Age 1.2.0**: the same for its wires.
- **Create: The Factory Must Grow 1.2.0**: the same for its cables, with the length of the spool that they take. It replaces a
  method of the pipes of Create that Cubism also changes. The mixin of Cubism (`FluidPropagatorMixin`) is now applied after that,
  as it failed beside it.
- **Create Electro Energetics 1.1.5**: the wires are a network of the whole level, and not part of the blocks. Each lives in the
  frame of its first end (`WireFrame`). A copy turned to the other face (`TurnedWires`) lets what stands there touch it, so a bare
  wire hurts on both faces, and a pantograph finds it. The server also sends the wires that come over an edge to who stands
  beyond it. Flywheel does not draw these wires on a cube, as each is turned to its face.
- **Create Optical 0.4.2**: a beam goes straight on over an edge, which is upward on the next face. Sensors, receptors, mirrors and
  splitters there get it in the direction that they see, and who stands in the beam stops it. It ends at the block where it does.
- **Drive-By-Wire with Sable 0.3.0**: the links hold positions and have no limit, so they work without a change. The lines of
  them are drawn over the edge.
- **Create: Vertical Chain Conveyors 1.3.1**: a chain over an edge can also join wheels that stand upright or hang. Two such
  wheels with the same way in storage lie different ways on two faces, so the math of the mod gets both in one frame
  (`EdgeWheels`), and what comes out is turned into the frame of each wheel. Chains between flat wheels worked before.
- **Create: More Conveyor 1.0.1**: it replaces the check of a chain by its own, for chains of other items. A chain over an edge
  has the length and the cost that it has on the cube there too. Before, even a chain of Create took no items over an edge.
- **Create: Hypertubes 0.6.1**: a curve is kept in the frame of its first tube, with the far end where it shows there
  (`EdgeTubes`). Both ends join, the blocks that make it solid stand on both faces, and a straight row of tubes goes on over an
  edge too. The path of a ride has each point on the face that it goes over. The player crosses an edge on its own client by the
  same rule as on foot, and the look and the camera of the mod turn with it.
- **Create: Bits 'n' Bobs 2.3.5**: a chain between cogwheels has the places and the axes of all its cogwheels in the frame of
  the first one, and each cogwheel has the way to the first one in its own frame (`EdgeCogs`). The speed changes its sign where
  an axis points the other way on the next face. When the first cogwheel breaks, the rest of the chain starts at the next one,
  also when that is on another face. A player who hangs on a chain crosses the edge as on foot.
- **Create: Ropeways 1.1.0**: the way of a rope is worked out from all its wheels at once, so a circuit has them in the frame of
  the first one (`EdgeRopes`). On which side of a sheave the rope lies, and the front of a cabin, are told on the face that they
  are on (`CubeRope`). A cabin hangs toward the face that its rope goes over, so it swings about its grip by a quarter turn when
  it comes over an edge, and who sits in it turns with it. Two bullwheels that lie flat on two faces can share a rope, with a
  sheave at the edge. Printers and observers find a rope on either face.
- **Coasters Simulated 0.1.6 with Sable**: each anchor keeps its tracks in the frame of its own face, with the other
  anchor where it shows past the edge (`EdgeCoasters`, `ShownAnchor`). The carts find their way in a network of all tracks, and
  this has the tracks near an edge in the frames of both faces. A cart is a ship, tied to the place of the track where it is.
  At the edge this tie is let go for the step in which the cart, or all of a train, moves to the next region (`ShipCrossing`).
- **Create: Aero Cables 0.4.0**: a cable lies on a rope of Aeronautics, so it goes where that goes. The connectors hold positions
  and work without a change. The cable is drawn to where the other connector shows.
- **Create: Pantographs & Wires 0.2.3**: a wire hangs in the frame of its first end, with the other end where it shows there
  (`EdgeWires`). The blocks that it goes through are kept where they are stored, so who is on either face gets the wire, a
  block that is put into it breaks it, and a pantograph finds it from both faces. The mod draws the wires as a part of the
  terrain, so each part is in a section of the face that it is over (`WireSections`), also where that has no block. The
  crosshair finds the wires and the cantilevers of the next face.

### Checked

- A game test for each of them, at the edge from up to east of a Tiny cube, by clicks of a player without creative mode where
  there is something to click:
  - Crafts & Additions, New Age and The Factory Must Grow: the wire, its cost, energy or voltage at the far end, saving and
    loading of both ends, and breaking one end. For the first two, also that a wire that is too long does not hold.
  - Electro Energetics: the wire, its cost and length, the voltage at the far end, breaking one end, the limit of a wire, and a cow
    on each face that a bare wire hurts.
  - Optical: a beam through a sensor to a receptor over the edge, which stops with a cow in the way and with its source.
  - Drive-By-Wire: a lever lights a lamp on the next face.
  - Vertical Chain Conveyors: a chain between two upright wheels, and between a flat and an upright one, each way. The chain meets
    both rims and moves with them, the far wheel turns, and a package comes to it where the chain ends.
  - More Conveyor: the tests of the chains of Create, as it changes these.
  - Hypertubes: a curve, its cost, its solid blocks on both faces, saving and loading of both ends, breaking one end, and a curve
    that is too long. A cow rides through a curve over the edge each way, and through a straight row, stays in the tube and
    flies out the right way.
  - Bits 'n' Bobs: a chain with its cost and its speed, saving and loading of both ends, breaking either end, a third cogwheel put
    into a chain on the next face, and a carriage that hangs on the part of a chain that is over the next face.
  - Ropeways: a loop around a flat bullwheel on each face, its cost, its length, the speed of the other wheel, saving and loading,
    and breaking a sheave. A cabin with a pig goes over the edge, around the other wheel and back, without a jump and with its
    front ahead. A cable observer on the next face sees a cabin.
  - Coasters Simulated: three tracks, of which one goes over the edge. Both of its ends have the same curve, which stays outside
    of the cube. It is still there after saving and loading, and breaking an anchor takes it away. A cart, and a train of three,
    roll over the edge to the last anchor, stay on the track and keep their top up.
  - Aero Cables: a cable for energy on a rope, saving and loading of both connectors, the energy at the far end, and the cable
    that goes with its rope.
  - Pantographs & Wires: a wire for power and a catenary, their cost and the sag, saving and loading, a block put into the wire
    on the next face, breaking one end, and a wire that is too long. An insulator is hung on the part over the next face, and
    the shears cut the wire there. A wire is also started at a cantilever of the next face, by its arm.
- With the mixins for a mod left out, its test fails. Those of the limits pass then, as no wire holds, and so does that of
  Drive-By-Wire, which has no mixins.
- The first three together, and the next three together with Crafts & Additions and Sable. Hypertubes alone with Create, and
  with Sable. Vertical Chain Conveyors, More Conveyor, Bits 'n' Bobs, Ropeways and Pantographs & Wires each alone with Create.
  Coasters Simulated with Sable, and with Aeronautics too. Aero Cables with both. `everyMixinApplies` fails with Sable, as it
  does without this work. It does so with More Conveyor too, because that mod loads a class of the client on a server. With
  Bits 'n' Bobs it fails because of a mixin of Azimuth, for the same reason.
- A client with software rendering: the scene of each from both faces and from the corner. By the keys of the player, a wire of
  each is started on the up face and ended from the east face. The screenshots were looked at by eye.
- In that client the player also rode a hypertube from the up to the east face, with the camera of the mod, a chain of Bits 'n'
  Bobs, a cabin of Ropeways and a cart of Coasters Simulated, from the first person and with the camera behind it.

- Pantographs & Wires in the client too: with Sodium, the shears on a wire of the next face, and where a pantograph finds the
  wires along the way over the edge, from either face.

```bash
./gradlew :neoforge:runGameTestServer -Pcreatemod -Pcreateaddition -Pcreatenewage -Ptfmg
./gradlew :neoforge:runGameTestServer -Pcreatemod -Pelectroenergetics -Poptical -Pdrivebywire -Psable
./gradlew :neoforge:runGameTestServer -Pcreatemod -Pverticalconveyors
./gradlew :neoforge:runGameTestServer -Pcreatemod -Pmoreconveyor
./gradlew :neoforge:runGameTestServer -Pcreatemod -Phypertube
./gradlew :neoforge:runGameTestServer -Pcreatemod -Pbitsnbobs -Pazimuth -Pstruts
./gradlew :neoforge:runGameTestServer -Pcreatemod -Propeways
./gradlew :neoforge:runGameTestServer -Pcreatemod -Psable -Pcoasters
./gradlew :neoforge:runGameTestServer -Pcreatemod -Psable -Paeronautics -Paerocables
./gradlew :neoforge:runGameTestServer -Pcreatemod -Ppantographs -Pdragonlib -Pgeckolib
./gradlew :neoforge:runClientTest -Paddons -Pcreatemod -Pcreateaddition -Pcreatenewage -Ptfmg
```

### Known limits

- Bits 'n' Bobs: a carriage does not go over an edge, as the mod stops it where a chain goes up or down. The girder struts of the
  mod do not join over an edge.
- Hypertubes: the camera behind the rider swings around as the rider comes to the next face.
- Ropeways: a curve of sheaves lies flat, so it cannot go over an edge, and a girder cannot hold a sheave from the next face.
- Coasters Simulated: a track over an edge cuts the corner. Its anchors must stand about five blocks high there, or the carts hit
  the ground.
- Pantographs & Wires: a wire over an edge cuts the corner too, so its ends must stand high or close to the edge. The wires of
  a headspan take their heights from the face of its first mast, so a headspan does not fit over an edge. The crosshair finds a
  turned mast only in its own block, and the text over the hotbar gives the place of the first end as it is stored.
- Electro Energetics: two wires that touch over an edge do not meet, when one of them is only on the other face.

### Not checked

- The pantographs and the catenary of Electro Energetics at an edge, and trains that take current from them.
- A train with a pantograph of Pantographs & Wires on its way over an edge, and the support wires and headspans of that mod.
- The splitters, mirrors and condensers of Optical past an edge.
- Riding a chain between upright wheels over an edge, and these wheels with Flywheel, which needs a real GPU.
- The junctions and accelerators of Hypertubes at an edge, its view from inside the tube, and other players who watch a rider.
- Cabins of Ropeways that are ships of Sable, its printer at an edge, and a cabin on two ropes there.
- The chain lifts of Coasters Simulated, its handles for the curves and its tracks on ships, all at an edge.
- The cables of Aero Cables for items and data of other mods: only the one for energy was tried.
- The other machines of these mods at an edge.
- A real GPU, Iris and shader packs, large cubes, other versions of these mods, and a dedicated server with a client.
- A wire or a beam at a corner of the cube, where three faces meet.

## Maps

Xaero's Minimap 26.6.0 and Xaero's World Map 1.47.0 work, alone and together. They read the world as it is stored: the six
faces lie in a row along X, each seen from above. As upstream:

- The marker of a waypoint on another face shows in the world where that place shows, with the distance to there.
- A teleport to a waypoint gives the command the cube coordinates that it reads.
- In space, which is stored beside the faces, the maps put the player beside the row of faces.

What differs from upstream:

- "Teleport here" of the world map also gives cube coordinates (`MapTeleporterMixin`). It went to the wrong place.
- A teleport to another dimension uses the cube of that dimension. The cube of the Nether is smaller.

### Checked

All on a Tiny cube with software rendering, with both maps together and with each alone. "Without" is a run without
the mixins of this section. The place looked at was past the edge between the up and the east face.

| | With | Without |
|---|---|---|
| Marker of a waypoint on the east face, seen from the up face | at the block | 277 blocks beside it |
| Teleport to that waypoint, and to that place on the world map | at the block | in space |
| Teleport to a place on the east face of the Nether on the world map | at the block | 313 blocks above it |
| Place of a player in space on the maps | beside the faces | 10 million blocks away, where space was stored then |

```bash
./gradlew :neoforge:runClientTest -Pedges -Pxaerominimap -Pxaeroworldmap
```

### Known limits

- From their code, the maps show no neighbor across an edge. The minimap is empty past the edge of a face, its radar shows no mob of the next
  face, and a waypoint there points along the row of faces.
- The maps show and keep the stored coordinates, not the cube coordinates of the F3 screen. A waypoint typed in with
  coordinates from F3 is right only on the up face.
- One of the five runs with the minimap stopped while it joined the world. The minimap asks for the folder of a single player world while the server
  does the same, and vanilla does not allow that at the same time. No code of Cubism was part of it.

### Not checked

- Teleports to a waypoint in another dimension, a death point, shared waypoints, cave maps, and other edges and sizes.
- A client on a server, and the options of the maps other than the defaults.

## Sound mods

Sound Physics Remastered 1.5.5 and Simple Voice Chat 2.6.28 work, as upstream. Cubism already plays the sounds of the next face
from where that face shows.

- **Sound Physics Remastered**: its rays now go on over an edge, so walls and ground there muffle and echo. This holds for the
  copy of the level that it reads and for its option "unsafe level access".
- **Simple Voice Chat**: the server measures the range of a voice over the edge, and the client plays the voice from where the
  speaker shows. The server needs Cubism for the first and the client for the second.

### Checked

- Game test: a player past an edge hears a voice 24 blocks away, and not one with a range of 15 blocks. It fails without the
  change. The other game tests pass with the mod.
- Client, up face, with sounds from the east face: the rays of Sound Physics meet the ground of the east face, and air without
  the change. A sound that it traces again starts where the place shows. A voice packet with a place on the east face plays
  from where that shows.
- The scenes of `-Pedges` with Sound Physics alone, and with it, Simple Voice Chat and both maps together.

```bash
./gradlew :neoforge:runGameTestServer -Pvoicechat
ALSOFT_DRIVERS=null ./gradlew :neoforge:runClientTest -Pedges -Psoundphysics -Pvoicechat
```

`ALSOFT_DRIVERS=null` is for a computer without a sound card, where the sound engine does not start.

### Known limits

- From its code, a recording of Simple Voice Chat takes the stored place of a voice that has a fixed place, such as one of an
  add-on. It takes the right place for the voices of players.

### Not checked

- By ear: there was no sound card and no microphone. The checks read positions and blocks, not sound.
- Two real players who talk. The client check hands a packet to the part that plays it, and it was a packet with a place, not
  one of a player.
- Groups, whispering, add-ons of Simple Voice Chat, and options of both mods other than the defaults and those above.

## The Lost Cities

The Lost Cities 8.4.12 works, on a server too. Upstream has no support for it. Without the change it builds on the flat storage of
the cube: cities ran past the edges, and hundreds of thousands of blocks lay outside the faces.

- **Cities** end one chunk before an edge, as they end at the sea. So do railways, which then end in the ground, and single
  buildings outside the cities. The ground at the edge stays natural and meets that of the next face.
- **Highways** join only cities of one face. The mod builds none shorter than 64 chunks, so small cubes have none.
- **Ground**: the mod pulls the ground around a city to the height of the city. That now fades out toward an edge.
- **Blocks**: the mod writes its blocks past the rule that keeps a face inside its wedge. Now it leaves out those outside. It also
  adds no layer of bedrock, as the core has its own.
- **Spawn**: a profile that chooses the spawn, such as one that starts in a building, searches the spawn face first and then
  the other faces. If there is no such place, the spawn is the normal one. Before, the search left the face.

### Checked

All on cubes with 14 chunks for each face, if not said otherwise.

- All chunks of a cube with the profile `default`: no block outside the wedges. Without the change there were 363,225 on the up
  face, 651,791 on the east face, 1,193,007 on the down face and 258,120 on the west face, and then the watchdog stopped
  the server. The steps of the ground at the 12 edges are about those of the same cube without the mod.
- The same with the profiles `onlycities` and `biosphere`.
- Spawn on the west face with `onlycities`, with a profile that starts in a building, and with one that has no city and so no place.
- Highways of a cube with 512 chunks: 61, each on one face, with the road in the two chunks that were loaded.
- Game tests: a city stands in the chunk before the last one, not at the edge, and has no block outside the wedge. No highway
  joins two faces. Both fail without the change. The other game tests pass with the mod.
- Client: cities from above, beside an edge, and from over an edge, by eye. A new world with a profile that was set as the
  screen of the mod sets it.

```bash
./gradlew :neoforge:runGameTestServer -Plostcities
./gradlew :neoforge:runVerifyWorld -Plostcities
```

The second needs a profile in `neoforge/run-verify/defaultconfigs/lostcities-server.toml`, and `max-tick-time=-1` in the
`server.properties` there:

```toml
[profiles]
	selectedProfile = "default"
```

### Known limits

- No city, street, railway or highway goes over an edge.
- From its code, the mod places its glass spheres without a look at the edges, so an edge can cut one.
- The preview in the screen of the mod shows a flat world.
- The mod logs `Invalid block entity minecraft:mob_spawner` for some spawners. It does so in a world without a cube too.

### Not checked

- The profiles `floating`, `space`, `cavern` and `biosphere_caves`, which are for other kinds of worlds, and cities in the Nether.
- The older kinds of streets and highways, the option `optimizedHeightmap`, and cities at fixed places from a data pack.
- The dimension of the mod that players reach by sleeping. It is no cube, so Cubism should leave it alone.
- The screen of the mod with the mouse, other mods that add to the cities, and worlds from before this change.

## Immersive Portals

Immersive Portals for NeoForge 6.0.7 and its fork Immersive Portals Revamped 2.4.10 (`ip_aeronautics`, for Create Aeronautics)
run with the cube. Upstream has no support for them. The mod replaces the chunk tracking of vanilla with its own, which loads a
square around the stored position of the player. So the faces across the edges were empty, and each crossing, which moves that
position into another region, dropped every chunk, sent the chunks of the next face and built all of their sections: a stutter.

- The mod now loads the chunks that Cubism shows, see `SeamTrackingView`. Both faces stay loaded when a player crosses, and the
  distance of a chunk, which the mod takes for the order of loading and for the range of entities, counts across the edge.
- Light changes at an edge go to every player who has the chunk, as without the mod. They went only to players with the chunk at
  the rim of their view, and the ground at an edge could stay dark.
- Cubism reads the chunks of the client from the store of the mod. Without that it drew no other face without Sodium.
- A view through a portal can show another level, and the mod draws it inside of the frame of the level around it. Cubism kept
  the layout, the sky and the light of the faces once for the whole client, so a cube behind a portal changed how the level
  before it was drawn, and the other way round: blocks in a level without a cube changed between bright and dark. Now these go by
  the level that is drawn, and the view around a portal gets its own state back after it. The threads that build sections, and the
  support for Sodium, go by the level of each section.
- The sky was put on black with a clear, which does not keep to the opening of a portal and blacked out the world around it. It
  draws the black now.
- The mod draws the body of the player through a portal, but not when the camera is in it, and it went by the eye of vanilla for
  that. On the side of a cube the screen showed the inside of the own head for a frame at a crossing.
- While a world was joined, the mod logged thousands of lines "Null RenderChunk", as Cubism asked its view area for sections
  before the first frame.
- The mod replaces the methods that send sounds and entities to the players in range, and Cubism failed to start a world on
  that: with 6.0.7 always, with Revamped when Sable was not there. Those changes of Cubism are now left out if the mod is there.

### Checked

- The same flight over an edge, six times, with a view distance of 8 chunks, Sodium and Revamped. Chunks that came and went around
  each of the last five crossings: 208 to 301 and 182 to 234 without the change, 2 to 25 and 2 to 14 with it. About the same with
  Distant Horizons, Lithium, Entity Culling, Create, Sable, Create Aeronautics, Ad Astra and Cubes Without Borders too and a view
  distance of 16. While the cube was still generated, more chunks came.
- A game test: the chunks across the edge are loaded, those behind the player stay after a crossing, and light changes at the
  edge are sent. All game tests pass with 6.0.7. With Revamped, Lithium, Create, Sable and Aeronautics only `everymixinapplies`
  fails, as it does without Revamped.
- The scenes of `-Pedges` with 6.0.7, with Revamped and Sodium, and with Revamped and all of the mods above, by eye.

```bash
./gradlew :neoforge:runGameTestServer -Pimmersiveportals -Pclothconfig
./gradlew :neoforge:runClientTest -Pcrossing -Pimmersiveportals -Pclothconfig
```

Immersive Portals 6.0.7 does not start with the version of Sodium that this port uses, as one of its own mixins
fails. Revamped is only on CurseForge, so Gradle has no name for it. Its jar goes into `neoforge/run-clienttest/mods` by hand.

### Known limits

- From its code, the mod loads a plain square around the other end of a portal. Near an edge, the next face is empty there.
- Through a portal a cube shows only the face that the portal leads to, and the space region. The faces across the edges are drawn
  only for the level that the player is in. With Sodium, the same holds for the turned sections of a second cube.

### Not checked

- Portals on the faces of a cube, and over an edge. Portals in the space region, to a level without a cube and back, work with
  an add-on and Revamped 2.10.8: nothing flickers, and the sky and the light stay those of each side.
- The length of the stutter. Software rendering here takes longer for a frame than the work of a crossing, and the longest
  frames were the same with and without the change. The count of the chunks shows the cause.
- A dedicated server with a client, and other versions of the mods.
