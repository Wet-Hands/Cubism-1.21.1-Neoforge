package dev.cubism.neoforge.test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import dev.cubism.compat.sable.ShipSeams;
import dev.cubism.compat.sable.Ships;
import dev.cubism.cube.SeamLayout;
import dev.cubism.neoforge.test.SeamTests.Edge;
import dev.cubism.platform.Platform;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.object.rope.RopeHandle;
import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** Ships of Sable at the edge between the up and east faces of a Tiny cube, as {@link SeamTests} for blocks. */
public final class ShipTestCases {
	private ShipTestCases() {}

	static Collection<TestFunction> all() {
		List<TestFunction> tests = new ArrayList<>(List.of(
			test("shipFallsOverTheEdge", ShipTestCases::shipFallsOverTheEdge),
			test("shipIsPulledToTheCube", ShipTestCases::shipIsPulledToTheCube),
			test("blocksGoOnAShip", ShipTestCases::blocksGoOnAShip),
			test("shipLandsOnTheNextFace", ShipTestCases::shipLandsOnTheNextFace),
			test("riderStaysOnTheShip", ShipTestCases::riderStaysOnTheShip),
			test("ropeCrossesWithItsShips", ShipTestCases::ropeCrossesWithItsShips),
			test("tiedShipStays", ShipTestCases::tiedShipStays),
			test("shipTurnsBackIntoBlocksOverTheEdge", ShipTestCases::shipTurnsBackIntoBlocksOverTheEdge),
			test("rayHitsTheShip", ShipTestCases::rayHitsTheShip)
		));
		if (Platform.INSTANCE.isModLoaded("aeronautics")) {
			tests.add(test("levititeFloatsOverTheEdge", ShipTestCases::levititeFloatsOverTheEdge));
			tests.add(test("levititeStaysInPlace", ShipTestCases::levititeStaysInPlace));
			tests.add(test("balloonLiftsFromTheCube", ShipTestCases::balloonLiftsFromTheCube));
		}
		return tests;
	}

	private static TestFunction test(String name, Consumer<GameTestHelper> body) {
		return new TestFunction("defaultBatch", name.toLowerCase(java.util.Locale.ROOT), "cubism:empty", 1200, 0L, true, body);
	}

	/** The helper's own way enters all ticks at once, which breaks the loop of the test server that this runs in. */
	private static void everyTick(GameTestHelper helper, Runnable task) {
		helper.runAfterDelay(1, () -> {
			task.run();
			everyTick(helper, task);
		});
	}

	/** Builds a plate of iron around {@code center} and makes it a ship. */
	public static ServerSubLevel plate(ServerLevel level, BlockPos center, int half) {
		List<BlockPos> blocks = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-half, 0, -half), center.offset(half, 0, half))) {
			level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), 3);
			blocks.add(pos.immutable());
		}
		return SubLevelAssemblyHelper.assembleBlocks(level, center, blocks, BoundingBox3i.from(blocks));
	}

	/** Flies a ship level from the up face to the east face for a tick, square to the pull. */
	public static void fly(ServerLevel level, ServerSubLevel ship, double speed) {
		SeamLayout layout = SeamLayout.of(level);
		PhysicsPipeline pipeline = SubLevelPhysicsSystem.require(level).getPipeline();
		Vector3dc pos = ship.logicalPose().position();
		Vec3 up = ShipSeams.pull(level, pos).reverse();
		int upFace = SeamLayout.indexOf(Direction.UP);
		// Out of the up face is down the east face.
		Vec3 out = ShipSeams.region(layout, pos) == upFace ? new Vec3(1.0, 0.0, 0.0)
			: SeamInteraction.rotate(layout.motion(upFace, SeamLayout.indexOf(Direction.EAST)), new Vec3(0.0, -1.0, 0.0));
		Vec3 way = out.subtract(up.scale(out.dot(up))).normalize().scale(speed);
		Vector3d deck = ship.logicalPose().transformNormal(new Vector3d(0.0, 1.0, 0.0));
		pipeline.resetVelocity(ship);
		// The speed that brings the deck level again by the next tick, and holds the ship against the pull of one tick.
		pipeline.addLinearAndAngularVelocity(ship, JOMLConversion.toJOML(way.add(up.scale(0.3))), deck.cross(new Vector3d(up.x, up.y, up.z)).mul(20.0));
	}

	private static SubLevelPhysicsSystem physics(Edge e) {
		return SubLevelPhysicsSystem.require(e.level());
	}

	private static Vec3 onCube(Edge e, Vector3dc pos) {
		return e.layout().cubeOffset(ShipSeams.region(e.layout(), pos), pos.x(), pos.y(), pos.z());
	}

	private static Vec3 turnedToCube(Edge e, int region, Vec3 v) {
		int[] m = e.layout().rotation(region);
		return new Vec3(m[0] * v.x + m[1] * v.y + m[2] * v.z, m[3] * v.x + m[4] * v.y + m[5] * v.z, m[6] * v.x + m[7] * v.y + m[8] * v.z);
	}

	private static Vec3 center(BlockPos pos) {
		return Vec3.atCenterOf(pos);
	}

	private static void setVelocity(Edge e, ServerSubLevel ship, Vector3dc velocity) {
		PhysicsPipeline pipeline = physics(e).getPipeline();
		pipeline.resetVelocity(ship);
		pipeline.addLinearAndAngularVelocity(ship, velocity, JOMLConversion.ZERO);
	}

	private static int face(Edge e, Direction direction) {
		return SeamLayout.indexOf(direction);
	}

	private static void remove(Edge e, ServerSubLevel ship) {
		SubLevelContainer.getContainer(e.level()).removeSubLevel(ship, dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason.REMOVED);
	}

	/** Thrown over the edge, a ship goes on along one curve on the cube, with its turn and its speed. */
	private static void shipFallsOverTheEdge(GameTestHelper helper) {
		SeamTests.onEdge(helper, 200, e -> {
			ServerSubLevel ship = plate(e.level(), e.at(-3, 3), 1);
			setVelocity(e, ship, new Vector3d(10.0, 6.0, 0.0));
			physics(e).getPipeline().addLinearAndAngularVelocity(ship, JOMLConversion.ZERO, new Vector3d(0.0, 0.0, -1.0));
			Vec3[] last = {onCube(e, ship.logicalPose().position())};
			Vec3[] lastUp = {null};
			Vec3[] lastVelocity = {null};
			boolean[] crossed = {false};
			everyTick(helper, () -> {
				if (crossed[0]) {
					return;
				}
				helper.assertFalse(ship.isRemoved(), "the ship is gone");
				Vector3dc pos = ship.logicalPose().position();
				int region = ShipSeams.region(e.layout(), pos);
				Vec3 now = onCube(e, pos);
				helper.assertTrue(now.distanceTo(last[0]) < 1.5, "the ship jumped " + now.distanceTo(last[0]) + " blocks");
				last[0] = now;
				Vec3 up = turnedToCube(e, region, ship.logicalPose().transformNormal(new Vec3(0.0, 1.0, 0.0)));
				helper.assertTrue(lastUp[0] == null || up.dot(lastUp[0]) > 0.98, "the ship turned at once");
				lastUp[0] = up;
				Vector3d raw = physics(e).getPipeline().getLinearVelocity(ship, new Vector3d());
				Vec3 velocity = turnedToCube(e, region, JOMLConversion.toMojang(raw));
				// The pull changes it by 0.55 in a tick.
				helper.assertTrue(lastVelocity[0] == null || velocity.distanceTo(lastVelocity[0]) < 1.0,
					"the speed changed at once, from " + lastVelocity[0] + " to " + velocity);
				lastVelocity[0] = velocity;
				if (region == face(e, Direction.EAST)) {
					crossed[0] = true;
					remove(e, ship);
					helper.succeed();
				}
			});
		});
	}

	/** On the diagonal the pull is half way between the two faces. */
	private static void shipIsPulledToTheCube(GameTestHelper helper) {
		SeamTests.onEdge(helper, 220, e -> {
			ServerSubLevel ship = plate(e.level(), e.at(0, 0), 0);
			helper.runAfterDelay(8, () -> {
				Vector3d velocity = physics(e).getPipeline().getLinearVelocity(ship, new Vector3d());
				helper.assertTrue(velocity.length() > 2.0 && Math.abs(velocity.x - velocity.y) < 0.1 * velocity.length() && velocity.x < 0.0,
					"the ship falls with " + velocity);
				remove(e, ship);
				helper.succeed();
			});
		});
	}

	/** A player builds on the top and on the side of a ship. Past the strips of the faces, where no ship is, nothing can be placed. */
	private static void blocksGoOnAShip(GameTestHelper helper) {
		SeamTests.onEdge(helper, 270, e -> {
			ServerLevel level = e.level();
			ServerSubLevel ship = plate(level, e.at(-4, 4), 1);
			BlockPos middle = ship.getPlot().getCenterBlock();
			FakePlayer player = FakePlayerFactory.getMinecraft(level);
			player.setPos(center(e.at(-4, 5)));
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_BLOCK, 8));
			place(player, middle, Direction.UP);
			place(player, middle.east(), Direction.EAST);
			helper.assertTrue(level.getBlockState(middle.above()).is(Blocks.GOLD_BLOCK), "no block on top of the ship");
			helper.assertTrue(level.getBlockState(middle.east(2)).is(Blocks.GOLD_BLOCK), "no block at the side of the ship");
			BlockPos nowhere = new BlockPos(middle.getX(), middle.getY(), -middle.getZ());
			helper.assertFalse(Ships.stores(level, nowhere) || e.layout().inRegion(nowhere.getX(), nowhere.getZ()), "something is stored at " + nowhere);
			helper.assertFalse(place(player, nowhere, Direction.UP).consumesAction(), "a block was placed outside of the faces");
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			remove(e, ship);
			helper.succeed();
		});
	}

	private static InteractionResult place(FakePlayer player, BlockPos pos, Direction side) {
		BlockHitResult hit = new BlockHitResult(center(pos).relative(side, 0.5), side, pos, false);
		return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
	}

	/** A ship over the edge lies on the blocks of the next face, and falls when they go. */
	private static void shipLandsOnTheNextFace(GameTestHelper helper) {
		SeamTests.onEdge(helper, -160, e -> {
			List<BlockPos> ground = new ArrayList<>();
			for (int i = 0; i <= 2; i++) {
				for (int k = -1; k <= 1; k++) {
					ground.add(e.at(i, -1).offset(0, 0, k));
				}
			}
			for (BlockPos pos : ground) {
				helper.assertTrue(!e.real(pos).equals(pos), "the ground is not on the next face");
				e.set(pos, Blocks.STONE.defaultBlockState());
			}
			ServerSubLevel ship = plate(e.level(), e.at(0, 3), 0);
			int[] ticks = {0};
			everyTick(helper, () -> {
				if (ticks[0] < 0) {
					return;
				}
				helper.assertFalse(ship.isRemoved(), "the ship is gone");
				setVelocity(e, ship, new Vector3d(0.0, -6.0, 0.0));
				double y = ship.logicalPose().position().y();
				if (++ticks[0] <= 40) {
					helper.assertTrue(y > e.y() + 0.3, "the ship fell through the next face, to " + (y - e.y()));
					if (ticks[0] == 40) {
						helper.assertTrue(y < e.y() + 0.8, "the ship did not come down, it is at " + (y - e.y()));
						ground.forEach(pos -> e.set(pos, Blocks.AIR.defaultBlockState()));
					}
				} else if (y < e.y() - 0.2 || ShipSeams.region(e.layout(), ship.logicalPose().position()) != face(e, Direction.UP)) {
					ticks[0] = -1;
					remove(e, ship);
					helper.succeed();
				} else {
					helper.assertTrue(ticks[0] < 60, "the ship lies on blocks that are gone");
				}
			});
		});
	}

	/** Flies a ship level over the edge with a pig on it. Level is along the curve of the pull. */
	private static void riderStaysOnTheShip(GameTestHelper helper) {
		SeamTests.onEdge(helper, -180, e -> {
			ServerSubLevel ship = plate(e.level(), e.at(-6, 2), 2);
			Pig pig = new Pig(EntityType.PIG, e.level());
			Vec3 start = center(e.at(-6, 2)).add(0.0, 0.5, 0.0);
			pig.setPos(start);
			pig.setNoAi(false);
			pig.goalSelector.removeAllGoals(goal -> true);
			e.level().addFreshEntity(pig);
			Vec3[] local = {null};
			int[] ticks = {0};
			everyTick(helper, () -> {
				if (ticks[0] < 0) {
					return;
				}
				ticks[0]++;
				helper.assertFalse(ship.isRemoved() || pig.isRemoved(), "the ship or the pig is gone");
				Vector3d pos = new Vector3d(ship.logicalPose().position());
				fly(e.level(), ship, ticks[0] <= 20 ? 0.0 : 4.0);
				if (ticks[0] == 20) {
					helper.assertTrue(Sable.HELPER.getTrackingSubLevel(pig) == ship, "the pig does not stand on the ship");
					local[0] = ship.logicalPose().transformPositionInverse(pig.position());
				}
				if (ticks[0] > 20) {
					// The box of the pig stands upright on the leaning deck, so its feet move by up to its width.
					Vec3 now = ship.logicalPose().transformPositionInverse(pig.position());
					helper.assertTrue(now.distanceTo(local[0]) < 1.0, "after " + ticks[0] + " ticks the pig moved on the deck by " + now.subtract(local[0])
						+ ", ship in region " + ShipSeams.region(e.layout(), pos));
				}
				if (ticks[0] == 88) {
					helper.assertTrue(ShipSeams.region(e.layout(), ship.logicalPose().position()) == face(e, Direction.EAST), "the ship did not cross");
					helper.assertTrue(SeamInteraction.regionFace(e.layout(), pig.getX(), pig.getZ()) == face(e, Direction.EAST), "the pig did not cross");
					ticks[0] = -1;
					pig.discard();
					remove(e, ship);
					helper.succeed();
				}
			});
		});
	}

	private static RopePhysicsObject rope(Edge e, Vec3 from, Vec3 to, ServerSubLevel start, ServerSubLevel end) {
		List<Vector3d> points = new ArrayList<>();
		for (int i = 0; i <= 5; i++) {
			points.add(JOMLConversion.toJOML(from.lerp(to, i / 5.0)));
		}
		RopePhysicsObject rope = new RopePhysicsObject(points, 0.125);
		physics(e).addObject(rope);
		Vector3d a = JOMLConversion.toJOML(from);
		Vector3d b = JOMLConversion.toJOML(to);
		rope.setAttachment(RopeHandle.AttachmentPoint.START, start == null ? a : start.logicalPose().transformPositionInverse(a), start);
		rope.setAttachment(RopeHandle.AttachmentPoint.END, end == null ? b : end.logicalPose().transformPositionInverse(b), end);
		return rope;
	}

	private static void ropeCrossesWithItsShips(GameTestHelper helper) {
		SeamTests.onEdge(helper, -200, e -> {
			ServerSubLevel lead = plate(e.level(), e.at(-1, 4), 1);
			ServerSubLevel towed = plate(e.level(), e.at(-7, 4), 0);
			RopePhysicsObject rope = rope(e, center(e.at(-2, 4)), center(e.at(-7, 4)), lead, towed);
			boolean[] done = {false};
			everyTick(helper, () -> {
				if (done[0]) {
					return;
				}
				helper.assertFalse(lead.isRemoved() || towed.isRemoved(), "a ship is gone");
				setVelocity(e, lead, new Vector3d(6.0, 0.0, 0.0));
				if (ShipSeams.region(e.layout(), lead.logicalPose().position()) != face(e, Direction.EAST)) {
					return;
				}
				done[0] = true;
				helper.assertTrue(ShipSeams.region(e.layout(), towed.logicalPose().position()) == face(e, Direction.EAST), "the towed ship stayed behind");
				rope.updatePose();
				Vec3 near = onCube(e, lead.logicalPose().position());
				for (Vector3d point : rope.getPoints()) {
					helper.assertTrue(ShipSeams.region(e.layout(), point) == face(e, Direction.EAST) && onCube(e, point).distanceTo(near) < 12.0,
						"the rope stayed behind, at " + point);
				}
				physics(e).removeObject(rope);
				remove(e, lead);
				remove(e, towed);
				helper.succeed();
			});
		});
	}

	/** A rope to a block of the world holds the ship, which must not take the rope through the void between the regions. */
	private static void tiedShipStays(GameTestHelper helper) {
		SeamTests.onEdge(helper, -220, e -> {
			ServerSubLevel ship = plate(e.level(), e.at(-1, 4), 0);
			RopePhysicsObject rope = rope(e, center(e.at(-1, 4)), center(e.at(-6, 4)), ship, null);
			int[] ticks = {0};
			everyTick(helper, () -> {
				if (ticks[0] < 0) {
					return;
				}
				PhysicsPipeline pipeline = physics(e).getPipeline();
				pipeline.teleport(ship, JOMLConversion.toJOML(center(e.at(4, 1))), new Quaterniond());
				pipeline.resetVelocity(ship);
				helper.assertTrue(ShipSeams.region(e.layout(), ship.logicalPose().position()) == face(e, Direction.UP), "the tied ship crossed");
				if (++ticks[0] == 10) {
					physics(e).removeObject(rope);
				}
				if (ticks[0] == 11) {
					ticks[0] = -1;
					helper.succeedWhen(() -> {
						helper.assertTrue(ShipSeams.region(e.layout(), ship.logicalPose().position()) == face(e, Direction.EAST), "the free ship did not cross");
						remove(e, ship);
					});
				}
			});
		});
	}

	/** The blocks that a ship leaves past the edge stand on the next face, and what cannot lie on its side drops. */
	private static void shipTurnsBackIntoBlocksOverTheEdge(GameTestHelper helper) {
		SeamTests.onEdge(helper, 230, e -> {
			ServerLevel level = e.level();
			BlockPos iron = e.at(-4, 4);
			BlockPos chest = iron.above();
			level.setBlock(iron, Blocks.IRON_BLOCK.defaultBlockState(), 3);
			level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
			((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 3));
			List<BlockPos> blocks = List.of(iron, chest);
			ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, iron, blocks, BoundingBox3i.from(blocks));
			helper.assertTrue(level.getBlockState(iron).isAir(), "the ship left its blocks behind");
			BlockPos inPlot = ship.getPlot().getCenterBlock();
			BlockPos goal = e.at(3, 0);
			SubLevelAssemblyHelper.moveBlocks(level, new SubLevelAssemblyHelper.AssemblyTransform(inPlot, goal, 0, Rotation.NONE, level), List.of(inPlot, inPlot.above()));
			BlockPos real = e.real(goal);
			helper.assertTrue(!real.equals(goal) && level.getBlockState(real).is(Blocks.IRON_BLOCK), "the block is not on the next face");
			BlockState hidden = level.getChunkAt(goal).getBlockState(goal);
			helper.assertTrue(hidden.isAir(), "a block is hidden past the edge: " + hidden);
			int diamonds = 0;
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(e.real(goal.above())).inflate(4.0))) {
				diamonds += item.getItem().is(Items.DIAMOND) ? item.getItem().getCount() : 0;
				item.discard();
			}
			helper.assertTrue(diamonds == 3, "the chest dropped " + diamonds + " of 3 diamonds");
			level.setBlock(real, Blocks.AIR.defaultBlockState(), 3);
			helper.succeed();
		});
	}

	/** The raycast across the seams finds the ship, and the ground in front of a ship. */
	private static void rayHitsTheShip(GameTestHelper helper) {
		SeamTests.onEdge(helper, 210, e -> {
			ServerSubLevel ship = plate(e.level(), e.at(-3, 4), 0);
			// Sable takes the bounds of the ship in its next tick.
			helper.runAfterDelay(1, () -> {
				Vec3 from = center(e.at(-3, 7));
				Vec3 to = center(e.at(-3, 1));
				Pig viewer = new Pig(EntityType.PIG, e.level());
				ClipContext ray = new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer);
				BlockHitResult hit = SeamInteraction.clip(e.level(), e.layout(), ray);
				helper.assertTrue(hit.getBlockPos().equals(ship.getPlot().getCenterBlock()), "the ray hit " + hit.getBlockPos());
				e.set(e.at(-3, 6), Blocks.STONE.defaultBlockState());
				hit = SeamInteraction.clip(e.level(), e.layout(), ray);
				e.set(e.at(-3, 6), Blocks.AIR.defaultBlockState());
				helper.assertTrue(hit.getBlockPos().equals(e.at(-3, 6)), "the ray went through the ground to " + hit.getBlockPos());
				remove(e, ship);
				helper.succeed();
			});
		});
	}

	private static BlockState aeronautics(String name) {
		Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("aeronautics", name));
		if (block == Blocks.AIR) {
			throw new IllegalStateException("Aeronautics has no " + name);
		}
		return block.defaultBlockState();
	}

	/** Holds a ship level on the diagonal for some ticks, lets it go, and gives its velocity 10 ticks later. */
	private static void letGoOnDiagonal(GameTestHelper helper, Edge e, ServerSubLevel ship, int hold, Consumer<Vector3d> then) {
		Vector3d place = JOMLConversion.toJOML(center(e.at(4, 4)));
		Vec3 up = ShipSeams.pull(e.level(), place).reverse();
		int[] ticks = {0};
		everyTick(helper, () -> {
			PhysicsPipeline pipeline = physics(e).getPipeline();
			if (ticks[0]++ < hold) {
				pipeline.teleport(ship, place, new Quaterniond().rotationTo(new Vector3d(0.0, 1.0, 0.0), new Vector3d(up.x, up.y, up.z)));
				pipeline.resetVelocity(ship);
			} else if (ticks[0] == hold + 10) {
				then.accept(pipeline.getLinearVelocity(ship, new Vector3d()));
			}
		});
	}

	private static void levititeFloatsOverTheEdge(GameTestHelper helper) {
		SeamTests.onEdge(helper, 250, e -> {
			BlockPos pos = e.at(-4, 4);
			e.level().setBlock(pos, aeronautics("levitite"), 3);
			ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(e.level(), pos, List.of(pos), BoundingBox3i.from(List.of(pos)));
			letGoOnDiagonal(helper, e, ship, 5, velocity -> {
				// A block of iron falls with 5 here.
				helper.assertTrue(velocity.length() < 1.0, "the levitite moves with " + velocity);
				remove(e, ship);
				helper.succeed();
			});
		});
	}

	/** In near space beside the cube, the engine pulls levitite down in storage, and the cube to its side. It stays where it is. */
	private static void levititeStaysInPlace(GameTestHelper helper) {
		ServerLevel level = helper.getLevel().getServer().overworld();
		SeamLayout layout = SeamLayout.of(level);
		BlockPos pos = new BlockPos(layout.spaceX + layout.spacing / 2 + 100, 200, 20);
		Vector3d place = new Vector3d(pos.getX() + 0.5, layout.centerY + 40.0, pos.getZ() + 0.5);
		helper.assertTrue(layout.inSpace(pos.getX(), pos.getZ()), pos + " is not in space");
		ChunkPos.rangeClosed(new ChunkPos(pos), 2).forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, true));
		ServerSubLevel[] ship = {null};
		Vec3[] start = {null};
		int[] ticks = {0};
		everyTick(helper, () -> {
			if (ship[0] == null) {
				if (level.isPositionEntityTicking(pos)) {
					level.setBlock(pos, aeronautics("levitite"), 3);
					ship[0] = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos), BoundingBox3i.from(List.of(pos)));
				}
				return;
			}
			ticks[0]++;
			if (ticks[0] <= 5) {
				// The middle of the cube is below the blocks of the level, so the ship is built higher up and moved there.
				PhysicsPipeline pipeline = SubLevelPhysicsSystem.require(level).getPipeline();
				pipeline.teleport(ship[0], place, new Quaterniond());
				pipeline.resetVelocity(ship[0]);
			} else if (ticks[0] == 60) {
				start[0] = JOMLConversion.toMojang(ship[0].logicalPose().position());
			} else if (ticks[0] == 160) {
				Vec3 went = JOMLConversion.toMojang(ship[0].logicalPose().position()).subtract(start[0]);
				SubLevelContainer.getContainer(level).removeSubLevel(ship[0], dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason.REMOVED);
				ChunkPos.rangeClosed(new ChunkPos(pos), 2).forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
				helper.assertTrue(went.length() < 0.05, "the levitite went " + went + " in 5 seconds");
				helper.succeed();
			}
		});
	}

	/** Fills a hot air balloon on the diagonal. Its lift is away from the cube, half way between the ups of the two faces. */
	private static void balloonLiftsFromTheCube(GameTestHelper helper) {
		SeamTests.onEdge(helper, 270, e -> {
			ServerLevel level = e.level();
			BlockPos burner = e.at(-5, 4);
			List<BlockPos> blocks = new ArrayList<>(List.of(burner));
			// They light the burner and hold it under the wall. Sable makes a ship of its own from blocks that touch nothing.
			for (int i = 0; i <= 3; i++) {
				blocks.add(burner.offset(i, -1, 0));
				level.setBlock(burner.offset(i, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
			}
			level.setBlock(burner, aeronautics("adjustable_burner"), 3);
			for (BlockPos pos : BlockPos.betweenClosed(burner.offset(-3, 0, -3), burner.offset(3, 6, 3))) {
				boolean wall = Math.abs(pos.getX() - burner.getX()) == 3 || Math.abs(pos.getZ() - burner.getZ()) == 3 || pos.getY() == burner.getY() + 6;
				if (wall) {
					level.setBlock(pos, aeronautics("white_envelope"), 3);
					blocks.add(pos.immutable());
				}
			}
			ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, burner, blocks, BoundingBox3i.from(blocks));
			letGoOnDiagonal(helper, e, ship, 400, velocity -> {
				Vec3 up = ShipSeams.pull(level, ship.logicalPose().position()).reverse();
				double lift = velocity.dot(up.x, up.y, up.z);
				helper.assertTrue(lift > 0.5 && lift > 0.95 * velocity.length(), "the balloon moves with " + velocity + ", up is " + up);
				remove(e, ship);
				helper.succeed();
			});
		});
	}
}
