package dev.cubism.neoforge.test;

import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.Connection;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import dev.cubism.cube.SeamLayout;
import dev.cubism.platform.Platform;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.seam.SeamRails;
import dev.cubism.seam.SeamTrackingView;
import dev.cubism.worldgen.structure.LegLanding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import io.netty.channel.embedded.EmbeddedChannel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Redstone, containers, fluids and light across the edge between the up and east faces of a Tiny cube. The contraptions
 * hang high in the air, so no terrain is in the way. Positions are those of the up face. One step past {@code x = last}
 * lies on the east face, and {@code level.setBlock} and {@code getBlockState} reach it there, turned.
 */
@GameTestHolder("cubism")
@PrefixGameTestTemplate(false)
public final class SeamTests {
	private static final int Y = 200;

	/** One test at its own place along the edge. */
	record Edge(ServerLevel level, SeamLayout layout, int last, int y, int z) {
		/** The position {@code i} blocks toward the east face from the last block of the up face, {@code j} blocks up. */
		BlockPos at(int i, int j) {
			return new BlockPos(this.last + i, this.y + j, this.z);
		}

		/** Where a position of the up frame is stored. */
		BlockPos real(BlockPos pos) {
			return SeamInteraction.owner(this.layout, pos);
		}

		/** A direction of the up face as the east face stores it. */
		Direction east(Direction direction) {
			return SeamInteraction.rotate(this.layout.motionBetween(this.last, this.real(this.at(1, -1)).getX()), direction);
		}

		void set(BlockPos pos, BlockState state) {
			this.level.setBlock(pos, state, 3);
		}
	}

	/** Loads the chunks on both sides of the edge, clears the space, and then runs the test. */
	static void onEdge(GameTestHelper helper, int z, java.util.function.Consumer<Edge> test) {
		onEdge(helper, Y, z, test);
	}

	/** At another height the edge is elsewhere, so the tests of more mods have room there. */
	static void onEdge(GameTestHelper helper, int y, int z, java.util.function.Consumer<Edge> test) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		helper.assertTrue(layout != null, "the test world is not a cube");
		int up = 0;
		while (SeamLayout.FACES[up] != Direction.UP) {
			up++;
		}
		int last = layout.offsetX(up) + (y - layout.centerY);
		Edge edge = new Edge(level, layout, last, y, z);
		helper.assertTrue(!edge.real(edge.at(0, 0)).equals(edge.at(1, 0)) && edge.real(edge.at(0, 0)).equals(edge.at(0, 0))
			&& !edge.real(edge.at(1, -1)).equals(edge.at(1, -1)), "the edge is not where the test expects it");
		List<BlockPos> used = new ArrayList<>();
		for (int i = -8; i <= 8; i++) {
			for (int k = -2; k <= 2; k++) {
				used.add(new BlockPos(last + i, y, z + k));
				used.add(edge.real(new BlockPos(last + i, y - 3, z + k)));
				used.add(edge.real(new BlockPos(last + i, y + 3, z + k)));
			}
		}
		whenTicking(helper, used, () -> test.accept(edge));
	}

	/**
	 * Forces the chunks of the positions and runs the task once they all tick. The test server does not wait between
	 * ticks, so a fixed number of ticks says nothing about how far the generation of the cube got.
	 */
	static void whenTicking(GameTestHelper helper, List<BlockPos> positions, Runnable task) {
		ServerLevel level = helper.getLevel();
		for (BlockPos pos : positions) {
			level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
			level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
		}
		poll(helper, positions, task);
	}

	static void poll(GameTestHelper helper, List<BlockPos> positions, Runnable task) {
		helper.runAfterDelay(2, () -> {
			if (positions.stream().allMatch(helper.getLevel()::isPositionEntityTicking)) {
				helper.runAfterDelay(10, task);
			} else {
				poll(helper, positions, task);
			}
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void redstoneDust(GameTestHelper helper) {
		onEdge(helper, -100, e -> {
			// The dust goes over the edge as down a step: two blocks on the up face, then two on the side of the east face.
			BlockPos[] path = {e.at(-1, 0), e.at(0, 0), e.at(1, -1), e.at(1, -2)};
			for (BlockPos pos : new BlockPos[] {e.at(-2, -1), e.at(-1, -1), e.at(0, -1), e.at(0, -2)}) {
				e.set(pos, Blocks.STONE.defaultBlockState());
			}
			for (BlockPos pos : path) {
				e.level.setBlock(e.real(pos), Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
			}
			e.set(e.at(-2, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
			helper.runAfterDelay(10, () -> {
				int far = e.level.getBlockState(e.real(path[3])).getValue(RedStoneWireBlock.POWER);
				helper.assertTrue(far == 12, "dust on the east face has power " + far + ", not 12");
				e.set(e.at(-2, 0), Blocks.AIR.defaultBlockState());
				helper.runAfterDelay(10, () -> {
					int off = e.level.getBlockState(e.real(path[3])).getValue(RedStoneWireBlock.POWER);
					helper.assertTrue(off == 0, "dust on the east face kept power " + off);
					// And back: a source on the east face, read on the up face.
					e.set(e.at(1, -3), Blocks.REDSTONE_BLOCK.defaultBlockState());
					e.level.setBlock(e.real(path[3]), e.level.getBlockState(e.real(path[3])), 3);
					helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(path[0]).getValue(RedStoneWireBlock.POWER) > 0,
						"dust on the up face has no power from the east face"));
				});
			});
		});
	}

	/** Glass does not conduct: down a step in vanilla, dust gives no power over it. */
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void redstoneDustOnGlass(GameTestHelper helper) {
		onEdge(helper, -120, e -> {
			BlockPos up = e.at(0, 0), east = e.real(e.at(1, -1));
			e.set(e.at(0, -1), Blocks.GLASS.defaultBlockState());
			e.level.setBlock(up, Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
			e.level.setBlock(east, Blocks.REDSTONE_WIRE.defaultBlockState(), 3);
			e.set(e.at(-1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
			helper.runAfterDelay(10, () -> {
				int on = e.level.getBlockState(east).getValue(RedStoneWireBlock.POWER);
				helper.assertTrue(on == 14, "dust on the east face has power " + on + ", not 14");
				e.set(e.at(-1, 0), Blocks.AIR.defaultBlockState());
				helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(east).getValue(RedStoneWireBlock.POWER) == 0,
					"dust on the east face kept its power"));
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void repeater(GameTestHelper helper) {
		onEdge(helper, -80, e -> {
			e.set(e.at(0, -1), Blocks.STONE.defaultBlockState());
			e.set(e.at(1, 0), Blocks.REDSTONE_LAMP.defaultBlockState());
			e.set(e.at(0, 0), Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, Direction.WEST));
			e.set(e.at(-1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
			helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(e.real(e.at(1, 0)))
				.getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT), "the lamp across the edge is dark"));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void comparator(GameTestHelper helper) {
		onEdge(helper, -60, e -> {
			BlockPos chest = e.real(e.at(1, 0));
			e.set(e.at(0, -1), Blocks.STONE.defaultBlockState());
			e.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
			e.set(e.at(0, 0), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.EAST));
			helper.runAfterDelay(10, () -> {
				helper.assertTrue(!e.level.getBlockState(e.at(0, 0)).getValue(ComparatorBlock.POWERED), "powered by an empty chest");
				((ChestBlockEntity) e.level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.STONE, 64));
				helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(e.at(0, 0)).getValue(ComparatorBlock.POWERED),
					"the comparator does not measure the chest across the edge"));
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void observer(GameTestHelper helper) {
		onEdge(helper, -40, e -> {
			e.set(e.at(0, 0), Blocks.OBSERVER.defaultBlockState().setValue(ObserverBlock.FACING, Direction.EAST));
			helper.runAfterDelay(20, () -> {
				helper.assertTrue(!e.level.getBlockState(e.at(0, 0)).getValue(ObserverBlock.POWERED), "the observer is still powered");
				e.level.setBlock(e.real(e.at(1, 0)), Blocks.STONE.defaultBlockState(), 3);
				helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(e.at(0, 0)).getValue(ObserverBlock.POWERED),
					"the observer missed the change across the edge"));
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void hopper(GameTestHelper helper) {
		onEdge(helper, -20, e -> {
			BlockPos chest = e.real(e.at(1, 0));
			e.level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
			e.set(e.at(0, 0), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
			((HopperBlockEntity) e.level.getBlockEntity(e.at(0, 0))).setItem(0, new ItemStack(Items.DIAMOND));
			helper.succeedWhen(() -> helper.assertTrue(((ChestBlockEntity) e.level.getBlockEntity(chest)).countItem(Items.DIAMOND) == 1,
				"the hopper did not fill the chest across the edge"));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void poweredRail(GameTestHelper helper) {
		onEdge(helper, 0, e -> {
			BlockPos far = e.real(e.at(1, -1));
			e.set(e.at(-1, -1), Blocks.STONE.defaultBlockState());
			e.set(e.at(0, -1), Blocks.STONE.defaultBlockState());
			Direction toEdge = SeamRails.towardEdge(e.layout, e.at(0, 0), far);
			RailShape shape = toEdge.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
			e.level.setBlock(far, Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, shape), 3);
			for (int i = -1; i <= 0; i++) {
				e.set(e.at(i, 0), Blocks.POWERED_RAIL.defaultBlockState().setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST));
			}
			e.set(e.at(-1, 0).north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(far).getValue(PoweredRailBlock.POWERED),
				"the rail across the edge has no power"));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void piston(GameTestHelper helper) {
		onEdge(helper, 20, e -> {
			e.set(e.at(0, 0), Blocks.STONE.defaultBlockState());
			e.set(e.at(-1, 0), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
			e.set(e.at(-2, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
			helper.succeedWhen(() -> {
				helper.assertTrue(e.level.getBlockState(e.real(e.at(1, 0))).is(Blocks.STONE), "the stone did not move to the east face");
				helper.assertTrue(e.level.getBlockState(e.at(-1, 0)).getValue(PistonBaseBlock.EXTENDED), "the piston is not extended");
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void sculkSensor(GameTestHelper helper) {
		onEdge(helper, 40, e -> {
			BlockPos sensor = e.real(e.at(1, -3));
			e.level.setBlock(sensor, Blocks.SCULK_SENSOR.defaultBlockState(), 3);
			helper.runAfterDelay(40, () -> {
				e.level.gameEvent(null, GameEvent.EXPLODE, e.at(-2, -1).getCenter());
				helper.succeedWhen(() -> helper.assertTrue(e.level.getBlockState(sensor).getValue(SculkSensorBlock.PHASE) != SculkSensorPhase.INACTIVE,
					"the sensor on the east face heard nothing"));
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void water(GameTestHelper helper) {
		onEdge(helper, 60, e -> {
			// A walled channel. The floor of the up face ends on the block under last - 1, and the east face goes down from there.
			for (BlockPos pos : new BlockPos[] {e.at(-2, -1), e.at(-1, -1), e.at(-1, -2), e.at(-1, -3)}) {
				e.set(pos, Blocks.STONE.defaultBlockState());
			}
			for (BlockPos pos : new BlockPos[] {e.at(-2, 0), e.at(-1, 0), e.at(0, 0), e.at(0, -1), e.at(0, -2)}) {
				e.set(pos.north(), Blocks.STONE.defaultBlockState());
				e.set(pos.south(), Blocks.STONE.defaultBlockState());
			}
			e.set(e.at(-3, 0), Blocks.STONE.defaultBlockState());
			e.set(e.at(-2, 0), Blocks.WATER.defaultBlockState());
			helper.succeedWhen(() -> helper.assertTrue(!e.level.getFluidState(e.real(e.at(0, -2))).isEmpty(),
				"no water on the east face"));
		});
	}

	/**
	 * Generation marks water before the space outside the wedge is cleared. The update of such a mark set the cleared air
	 * again, on the face that owns the position, and cut holes in its sea.
	 */
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void clearedMarksSpareTheNextFace(GameTestHelper helper) {
		onEdge(helper, -180, e -> {
			BlockPos outside = e.at(1, -3);
			e.set(outside, Blocks.STONE.defaultBlockState());
			LevelChunk chunk = e.level.getChunkAt(outside);
			ChunkAccess.getOrCreateOffsetList(chunk.getPostProcessing(), chunk.getSectionIndex(outside.getY()))
				.add(ProtoChunk.packOffsetCoordinates(outside));
			chunk.postProcessGeneration();
			helper.assertTrue(e.level.getBlockState(e.real(outside)).is(Blocks.STONE), "the block on the east face is gone");
			helper.succeed();
		});
	}

	/**
	 * Generated water comes to rest on its own. A fluid tick of every block changes nothing then, and water that hangs over
	 * a cave flows. The test world always has the same seed, and this chunk has sea over caves next to an edge.
	 */
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void seaAtAnEdgeSettles(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		ChunkPos sea = new ChunkPos(47, 10);
		List<BlockPos> used = new ArrayList<>();
		ChunkPos.rangeClosed(sea, 1).forEach(near -> {
			used.add(near.getMiddleBlockPosition(50));
			used.add(SeamInteraction.owner(layout, near.getMiddleBlockPosition(50)));
		});
		whenTicking(helper, used, () -> helper.runAfterDelay(400, () -> atRest(helper, level, sea)));
	}

	private static void atRest(GameTestHelper helper, ServerLevel level, ChunkPos sea) {
		Map<BlockPos, BlockState> rest = blocks(level, sea);
		int wet = 0;
		for (var block : rest.entrySet()) {
			if (!block.getValue().getFluidState().isEmpty()) {
				level.scheduleTick(block.getKey(), block.getValue().getFluidState().getType(), 1);
				wet++;
			}
		}
		helper.assertTrue(wet > 500, "only " + wet + " blocks of water in the chunk");
		helper.runAfterDelay(6, () -> {
			Map<BlockPos, BlockState> now = blocks(level, sea);
			long moved = rest.keySet().stream().filter(pos -> now.get(pos) != rest.get(pos)).count();
			helper.assertTrue(moved == 0, moved + " blocks were not at rest");
			helper.succeed();
		});
	}

	/** The blocks of a chunk around the depth of the sea, without those outside the wedge, which are of the next face. */
	private static Map<BlockPos, BlockState> blocks(ServerLevel level, ChunkPos chunk) {
		Map<BlockPos, BlockState> blocks = new HashMap<>();
		SeamLayout layout = SeamLayout.of(level);
		int sea = level.getSeaLevel();
		for (BlockPos pos : BlockPos.betweenClosed(chunk.getMinBlockX(), sea - 40, chunk.getMinBlockZ(), chunk.getMaxBlockX(), sea, chunk.getMaxBlockZ())) {
			if (layout.insideWedge(pos.getX(), pos.getY(), pos.getZ())) {
				blocks.put(pos.immutable(), level.getBlockState(pos));
			}
		}
		return blocks;
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void blockLight(GameTestHelper helper) {
		onEdge(helper, 80, e -> {
			// Light is stored only near blocks, and this puts one on the east face.
			e.set(e.at(0, -1), Blocks.STONE.defaultBlockState());
			e.set(e.at(0, 0), Blocks.GLOWSTONE.defaultBlockState());
			helper.succeedWhen(() -> {
				int light = e.level.getBrightness(LightLayer.BLOCK, e.real(e.at(2, 0)));
				helper.assertTrue(light == 13, "block light two steps across the edge is " + light + ", not 13");
			});
		});
	}

	/** Sky light is stored per face, so the bottom face has the same as the top one. */
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void skyLightOnEveryFace(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		int faces = SeamLayout.FACES.length;
		List<BlockPos> used = new ArrayList<>();
		for (int face = 0; face < faces; face++) {
			used.add(new BlockPos(layout.offsetX(face) + 3, Y, 3));
		}
		whenTicking(helper, used, () -> {
			for (int face = 0; face < faces; face++) {
				int x = layout.offsetX(face) + 3;
				BlockPos surface = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, 3), 3);
				int light = level.getBrightness(LightLayer.SKY, surface);
				helper.assertTrue(light == 15, "sky light on the " + SeamLayout.FACES[face] + " face is " + light);
			}
			helper.succeed();
		});
	}

	/** A structure leg that stands past the edge of the ground goes on into the next face. */
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void structureLeg(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		int up = 0;
		while (SeamLayout.FACES[up] != Direction.UP) {
			up++;
		}
		BlockPos top = new BlockPos(layout.offsetX(up) + 250, 140, 120);
		BlockPos landed = SeamInteraction.owner(layout, top.atY(100));
		helper.assertTrue(!landed.equals(top.atY(100)), "the leg does not leave its face");
		List<BlockPos> used = new ArrayList<>();
		used.add(top);
		for (int y = 140; y >= 56; y -= 4) {
			used.add(SeamInteraction.owner(layout, top.atY(y)));
		}
		for (int x = 250; x >= 180; x -= 4) {
			used.add(SeamInteraction.owner(layout, new BlockPos(layout.offsetX(up) + x, 56, 120)));
		}
		whenTicking(helper, used, () -> {
			BoundingBox box = new BoundingBox(top.getX(), -64, top.getZ(), top.getX(), 319, top.getZ());
			helper.assertTrue(LegLanding.place(level, Blocks.NETHER_BRICKS.defaultBlockState(), top, box, box),
				"the leg was left to vanilla");
			helper.succeedWhen(() -> helper.assertTrue(level.getBlockState(landed).is(Blocks.NETHER_BRICKS),
				"the leg did not reach the next face"));
		});
	}

	/** A structure that reaches past an edge asks for the ground there, which is the ground of the next face. */
	@GameTest(template = "empty")
	public static void structureGroundPastTheEdge(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		var generator = level.getChunkSource().getGenerator();
		var random = level.getChunkSource().randomState();
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			for (int past : new int[] {4, 24, 40}) {
				for (int along = -96; along <= 96; along += 64) {
					int x = layout.offsetX(face) + layout.radius + past;
					var fold = layout.foldOfColumn(x, along);
					helper.assertTrue(fold != null && layout.faceIndexAt(fold.x(x, along)) != face, "the column past the edge is on no other face");
					int ground = generator.getFirstFreeHeight(x, along, Heightmap.Types.WORLD_SURFACE_WG, level, random);
					int real = generator.getFirstFreeHeight(fold.x(x, along), fold.z(x, along), Heightmap.Types.WORLD_SURFACE_WG, level, random);
					helper.assertTrue(ground == real && ground > level.getMinBuildHeight(), "ground " + past + " past the edge of "
						+ SeamLayout.FACES[face] + " at " + along + " is " + ground + ", the next face has " + real);
				}
			}
		}
		helper.succeed();
	}

	/** The noise nodes keep their last value. A value must not depend on the point that was read before it. */
	@GameTest(template = "empty")
	public static void terrainNoiseHasNoMemory(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		var router = level.getChunkSource().randomState().router();
		var functions = List.of(router.temperature(), router.vegetation(), router.continents(), router.erosion(), router.depth(), router.ridges(),
			router.initialDensityWithoutJaggedness(), router.finalDensity());
		var elsewhere = new DensityFunction.SinglePointContext(layout.offsetX(3) + 21, 90, -37);
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			// In the middle, at the edge, and past it, where the surface point of a column changes with the height.
			for (int out : new int[] {0, layout.radius - 6, layout.radius + 20}) {
				for (int f = 0; f < functions.size(); f++) {
					var function = functions.get(f);
					for (int y = -48; y < 160; y += 16) {
						var point = new DensityFunction.SinglePointContext(layout.offsetX(face) + out, y, 11);
						double afterColumn = function.compute(point);
						function.compute(elsewhere);
						double afterElsewhere = function.compute(point);
						helper.assertTrue(afterColumn == afterElsewhere, "function " + f + " at " + point + " is " + afterColumn
							+ " after the column under it and " + afterElsewhere + " after another place");
					}
				}
			}
		}
		helper.succeed();
	}

	/** A floor on the up face that ends at the edge, and a wall under it that is the ground of the east face. */
	private static void corner(Edge e) {
		for (int k = -1; k <= 1; k++) {
			for (int i = -4; i <= 0; i++) {
				e.set(e.at(i, -1).north(k), Blocks.STONE.defaultBlockState());
			}
			for (int j = 2; j <= 8; j++) {
				e.set(e.at(0, -j).north(k), Blocks.STONE.defaultBlockState());
			}
		}
	}

	/** Walks the pig toward the edge until it leaves the up face. */
	private static void push(GameTestHelper helper, Edge e, Pig pig) {
		helper.runAfterDelay(1, () -> {
			if (SeamInteraction.regionFace(e.layout, pig.getX(), pig.getZ()) == e.layout.faceIndexAt(e.last)) {
				if (pig.onGround()) {
					pig.setDeltaMovement(0.35, pig.getDeltaMovement().y, 0.0);
				}
				push(helper, e, pig);
			}
		});
	}

	private static void crosses(GameTestHelper helper, Edge e, Entity entity) {
		int east = e.layout.faceIndexAt(e.real(e.at(1, -3)).getX());
		helper.succeedWhen(() -> {
			int face = SeamInteraction.regionFace(e.layout, entity.getX(), entity.getZ());
			helper.assertTrue(entity.isAlive() && face == east, "still on face " + face + " at " + entity.position());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void itemCrosses(GameTestHelper helper) {
		onEdge(helper, 120, e -> {
			corner(e);
			ItemEntity item = new ItemEntity(e.level, e.last - 0.5, e.y + 0.5, e.z + 0.5, new ItemStack(Items.DIAMOND), 0.6, 0.1, 0.0);
			e.level.addFreshEntity(item);
			crosses(helper, e, item);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void mobCrosses(GameTestHelper helper) {
		onEdge(helper, 140, e -> {
			corner(e);
			Pig pig = EntityType.PIG.create(e.level);
			pig.setNoAi(false);
			pig.removeFreeWill();
			pig.moveTo(e.last - 1.5, e.y, e.z + 0.5, -90.0F, 0.0F);
			e.level.addFreshEntity(pig);
			push(helper, e, pig);
			crosses(helper, e, pig);
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void arrowCrosses(GameTestHelper helper) {
		onEdge(helper, 160, e -> {
			corner(e);
			Arrow arrow = new Arrow(e.level, e.last - 3.5, e.y + 2.5, e.z + 0.5, new ItemStack(Items.ARROW), null);
			arrow.shoot(1.0, 0.1, 0.0, 1.0F, 0.0F);
			e.level.addFreshEntity(arrow);
			crosses(helper, e, arrow);
		});
	}

	/**
	 * A client flies an arrow by the velocity that it gets. The turned velocity without the new place flew it off from the
	 * old face for up to a second, away from where the server had it.
	 */
	// The mock player, see chunksAcrossTheEdge.
	@SuppressWarnings("removal")
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void clientsGetThePlaceOfACrossing(GameTestHelper helper) {
		// That mod wraps the packets of entities in one of its own, which this test does not read.
		if (Platform.INSTANCE.isModLoaded("imm_ptl")) {
			helper.succeed();
			return;
		}
		onEdge(helper, -140, e -> {
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			player.teleportTo(e.level, e.last - 5.5, e.y, e.z + 0.5, 0.0F, 0.0F);
			helper.runAfterDelay(1, () -> answerChunks(helper, player));
			helper.runAfterDelay(40, () -> {
				Arrow arrow = new Arrow(e.level, e.last - 3.5, e.y + 2.5, e.z + 0.5, new ItemStack(Items.ARROW), null);
				arrow.shoot(1.0, 0.1, 0.0, 1.0F, 0.0F);
				e.level.addFreshEntity(arrow);
				placed(helper, e, player, arrow, 0);
			});
		});
	}

	/** The mock client answers no chunk batch, and the server sends it no more chunks, or entities in them, without that. */
	private static void answerChunks(GameTestHelper helper, ServerPlayer player) {
		player.connection.chunkSender.onChunkBatchReceivedByClient(64.0F);
		if (!player.isRemoved()) {
			helper.runAfterDelay(1, () -> answerChunks(helper, player));
		}
	}

	/** Waits for the packet with the place of the arrow on the next face, which goes out in the tick after the crossing. */
	private static void placed(GameTestHelper helper, Edge e, ServerPlayer player, Arrow arrow, int ticksAcross) {
		var sent = ((EmbeddedChannel) player.connection.getConnection().channel()).outboundMessages();
		int up = e.layout.faceIndexAt(e.last);
		boolean placed = sent.stream().anyMatch(message -> message instanceof ClientboundTeleportEntityPacket teleport
			&& teleport.getId() == arrow.getId() && SeamInteraction.regionFace(e.layout, teleport.getX(), teleport.getZ()) != up);
		if (placed || ticksAcross > 2) {
			e.level.getServer().getPlayerList().remove(player);
			helper.assertTrue(placed, "the client did not get the place of the arrow on the next face");
			helper.succeed();
			return;
		}
		boolean across = SeamInteraction.regionFace(e.layout, arrow.getX(), arrow.getZ()) != up;
		helper.runAfterDelay(1, () -> placed(helper, e, player, arrow, across ? ticksAcross + 1 : 0));
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void minecartCrosses(GameTestHelper helper) {
		onEdge(helper, 180, e -> {
			corner(e);
			for (int i = -4; i <= -1; i++) {
				e.set(e.at(i, 0), Blocks.RAIL.defaultBlockState().setValue(net.minecraft.world.level.block.RailBlock.SHAPE, RailShape.EAST_WEST));
			}
			BlockPos far = e.real(e.at(1, -2));
			Direction toEdge = SeamRails.towardEdge(e.layout, e.at(0, 0), far);
			RailShape shape = toEdge.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
			for (int i = 0; i < 4; i++) {
				e.level.setBlock(far.relative(toEdge.getOpposite(), i), Blocks.RAIL.defaultBlockState()
					.setValue(net.minecraft.world.level.block.RailBlock.SHAPE, shape), 3);
			}
			Minecart cart = new Minecart(e.level, e.last - 3.5, e.y, e.z + 0.5);
			e.level.addFreshEntity(cart);
			cart.setDeltaMovement(0.4, 0.0, 0.0);
			crosses(helper, e, cart);
		});
	}

	/** A player near an edge gets the chunks that it sees on the next face. */
	// The only mock player in 1.21.1 that the chunk map tracks. Its replacement comes with the test framework of NeoForge.
	@SuppressWarnings("removal")
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void chunksAcrossTheEdge(GameTestHelper helper) {
		// That mod tracks the chunks itself, see CompatTests.portalsKeepBothFaces.
		if (Platform.INSTANCE.isModLoaded("imm_ptl")) {
			helper.succeed();
			return;
		}
		onEdge(helper, 100, e -> {
			ServerPlayer player = helper.makeMockServerPlayerInLevel();
			player.teleportTo(e.level, e.last - 1.5, e.y, e.z + 0.5, 0.0F, 0.0F);
			ChunkPos across = new ChunkPos(e.real(e.at(1, -3)));
			helper.runAfterDelay(40, () -> {
				helper.assertTrue(player.getChunkTrackingView() instanceof SeamTrackingView, "the player has the vanilla chunk view");
				helper.assertTrue(player.getChunkTrackingView().contains(across.x, across.z), "the chunk across the edge is not tracked");
				e.level.getServer().getPlayerList().remove(player);
				helper.succeed();
			});
		});
	}

	/** A survival player floats in space for 20 seconds and comes back, on a server without allow-flight. Over a face that is a kick. */
	// The mock player, see chunksAcrossTheEdge.
	@SuppressWarnings("removal")
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void noKickInSpace(GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().overworld();
		SeamLayout layout = SeamLayout.of(level);
		helper.assertFalse(level.getServer().isFlightAllowed(), "the server allows flight, so the test shows nothing");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		double out = layout.gravity.exosphereRadius() + 200.0;
		boolean space = moves(player, new Vec3(layout.spaceX + out, layout.centerY, 0.5), Vec3.ZERO, 400);
		boolean back = moves(player, new Vec3(0.5, 300.0, 0.5), Vec3.ZERO, 40);
		boolean face = moves(player, new Vec3(0.5, 300.0, 0.5), Vec3.ZERO, 100);
		level.getServer().getPlayerList().remove(player);
		helper.assertTrue(space, "kicked in space");
		helper.assertTrue(back, "kicked after the way back");
		helper.assertFalse(face, "not kicked over a face, so the test shows nothing");
		helper.succeed();
	}

	/** Who logged out in the space region of an older version, in a boat, is at the same place of the region of today. */
	@GameTest(template = "empty")
	public static void movesWithTheSpaceRegion(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel level = server.overworld();
		SeamLayout layout = SeamLayout.of(level);
		GameProfile profile = new GameProfile(UUID.randomUUID(), "test-older-player");
		ServerPlayer before = join(server, profile);
		Vec3 old = new Vec3(-10_000_000.0 + 300.5, 700.0, -900.5);
		Boat boat = EntityType.BOAT.create(level);
		boat.setPos(old);
		before.setPos(old);
		before.startRiding(boat, true);
		server.getPlayerList().remove(before);
		ServerPlayer after = join(server, profile);
		Vec3 there = new Vec3(layout.spaceX + 300.5, 700.0, -900.5);
		String found = "the player is at " + after.position() + " in " + after.getVehicle() + ", not at " + there;
		boolean right = after.position().distanceTo(there) < 2.0 && after.getVehicle() instanceof Boat
			&& after.getVehicle().position().distanceTo(there) < 2.0;
		if (after.getVehicle() != null) {
			after.getVehicle().discard();
		}
		server.getPlayerList().remove(after);
		helper.assertTrue(right, found);
		helper.succeed();
	}

	private static ServerPlayer join(MinecraftServer server, GameProfile profile) {
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
		ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		NetworkRegistry.configureMockConnection(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		return player;
	}

	/** A fall of 200 ticks is no kick on a server without allow-flight, and a rise of as long is one. */
	// The mock player, see chunksAcrossTheEdge.
	@SuppressWarnings("removal")
	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void noKickForALongFall(GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().overworld();
		helper.assertFalse(level.getServer().isFlightAllowed(), "the server allows flight, so the test shows nothing");
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		boolean falls = moves(player, new Vec3(0.5, 310.0, 0.5), new Vec3(0.0, -1.0, 0.0), 200);
		double end = player.getY();
		boolean rises = moves(player, new Vec3(0.5, 120.0, 0.5), new Vec3(0.0, 0.5, 0.0), 200);
		level.getServer().getPlayerList().remove(player);
		helper.assertTrue(falls, "kicked in a fall");
		helper.assertTrue(Math.abs(end - 110.0) < 0.01, "the player did not fall 200 blocks, but to Y " + end);
		helper.assertFalse(rises, "not kicked for rising, so the test shows nothing");
		helper.succeed();
	}

	/** Teleports a player and moves it by a step in each tick as its client would, and returns whether it is still on the server. */
	private static boolean moves(ServerPlayer player, Vec3 from, Vec3 step, int ticks) {
		var sent = ((EmbeddedChannel) player.connection.getConnection().channel()).outboundMessages();
		sent.clear();
		player.teleportTo(player.serverLevel(), from.x, from.y, from.z, 0.0F, 0.0F);
		for (Object message : List.copyOf(sent)) {
			if (message instanceof ClientboundPlayerPositionPacket position) {
				player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.getId()));
			}
		}
		Vec3 at = from;
		for (int i = 0; i < ticks && !player.hasDisconnected(); i++) {
			at = at.add(step);
			player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(at.x, at.y, at.z, false));
			player.connection.tick();
		}
		return !player.hasDisconnected();
	}
}
