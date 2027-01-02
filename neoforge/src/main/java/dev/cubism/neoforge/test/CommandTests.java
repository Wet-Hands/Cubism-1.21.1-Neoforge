package dev.cubism.neoforge.test;

import dev.cubism.cube.SeamLayout;
import dev.cubism.loot.ExtraItemSources;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.time.CubeTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Commands in cube coordinates, the local time of the faces, and the trades and drops of a cube world. */
@GameTestHolder("cubism")
@PrefixGameTestTemplate(false)
public final class CommandTests {
	private static final int Y = 210;

	private static int face(Direction direction) {
		int face = 0;
		while (SeamLayout.FACES[face] != direction) {
			face++;
		}
		return face;
	}

	private static BlockPos cube(SeamLayout layout, BlockPos storage) {
		return BlockPos.containing(layout.storageToCube(Vec3.atCenterOf(storage)));
	}

	private static BlockPos storage(SeamLayout layout, BlockPos cube) {
		return BlockPos.containing(layout.cubeToStorage(cube.getX() + 0.5, cube.getY() + 0.5, cube.getZ() + 0.5));
	}

	private static String text(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	/** Runs a command as an operator who stands at a storage position, and gives its result. */
	private static int run(GameTestHelper helper, Vec3 at, String command) {
		ServerLevel level = helper.getLevel();
		int[] result = {-1};
		CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(at).withSuppressedOutput()
			.withCallback((success, value) -> result[0] = success ? value : -1);
		level.getServer().getCommands().performPrefixedCommand(source, command);
		return result[0];
	}

	/** Loads the chunks of a box of cube coordinates and runs the task when they tick. */
	private static void loaded(GameTestHelper helper, SeamLayout layout, BoundingBox box, Runnable task) {
		ServerLevel level = helper.getLevel();
		List<BlockPos> positions = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			BlockPos stored = storage(layout, pos);
			ChunkPos chunk = new ChunkPos(stored);
			if (positions.stream().noneMatch(other -> new ChunkPos(other).equals(chunk))) {
				positions.add(stored);
				level.setChunkForced(chunk.x, chunk.z, true);
				level.getChunk(chunk.x, chunk.z);
			}
		}
		poll(helper, positions, task);
	}

	private static void poll(GameTestHelper helper, List<BlockPos> positions, Runnable task) {
		helper.runAfterDelay(2, () -> {
			if (positions.stream().allMatch(helper.getLevel()::isPositionEntityTicking)) {
				task.run();
			} else {
				poll(helper, positions, task);
			}
		});
	}

	/** A box over the edge between the up and the east face, in cube coordinates. */
	private static BoundingBox overEdge(SeamLayout layout, int z) {
		BlockPos last = cube(layout, new BlockPos(layout.offsetX(face(Direction.UP)) + Y - layout.centerY, Y, z));
		return new BoundingBox(last.getX() - 2, last.getY() - 2, last.getZ(), last.getX() + 2, last.getY(), last.getZ() + 1);
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void fillAndCloneOverEdge(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		BoundingBox box = overEdge(layout, 90);
		BoundingBox all = new BoundingBox(box.minX() - 12, box.minY(), box.minZ(), box.maxX(), box.maxY() + 4, box.maxZ());
		loaded(helper, layout, all, () -> {
			Vec3 at = Vec3.atCenterOf(storage(layout, new BlockPos(box.minX(), box.maxY(), box.minZ())));
			String corners = box.minX() + " " + box.minY() + " " + box.minZ() + " " + box.maxX() + " " + box.maxY() + " " + box.maxZ();
			run(helper, at, "fill " + corners + " minecraft:air");
			int filled = run(helper, at, "fill " + corners + " minecraft:gold_block");
			int regions = 0;
			for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
				BlockPos stored = storage(layout, pos);
				regions |= 1 << layout.regionAt(stored.getX(), stored.getZ());
				helper.assertTrue(level.getBlockState(stored).is(Blocks.GOLD_BLOCK), "/fill left out " + pos);
			}
			helper.assertTrue(Integer.bitCount(regions) == 2, "the box does not lie over the edge");
			helper.assertTrue(filled == 30, "/fill reports " + filled + " blocks, not 30");

			// A log that stands on the up face stands on the east face too, where the cube has it along x.
			BlockPos from = new BlockPos(box.minX() - 10, box.maxY(), box.minZ());
			BlockPos to = new BlockPos(box.maxX(), box.minY(), box.minZ());
			BlockPos toStorage = storage(layout, to);
			helper.assertTrue(layout.regionAt(toStorage.getX(), toStorage.getZ()) == face(Direction.EAST), "the copy does not land on the east face");
			level.setBlock(storage(layout, from), Blocks.OAK_LOG.defaultBlockState(), 3);
			String clone = "clone " + text(from) + " " + text(from) + " " + text(to);
			run(helper, at, clone);
			helper.assertTrue(level.getBlockState(toStorage).is(Blocks.OAK_LOG)
				&& level.getBlockState(toStorage).getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y, "/clone does not stand the log on the east face");
			run(helper, at, clone + " replace force unrotated");
			helper.assertTrue(level.getBlockState(toStorage).getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y, "/clone unrotated turned the log");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void relativePositions(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		// One up along y is sideways on the east face.
		BlockPos stands = new BlockPos(layout.offsetX(face(Direction.EAST)), Y, 40);
		BlockPos above = cube(layout, stands).above();
		loaded(helper, layout, new BoundingBox(above), () -> {
			run(helper, Vec3.atCenterOf(stands), "setblock ~ ~1 ~ minecraft:emerald_block");
			helper.assertTrue(level.getBlockState(storage(layout, above)).is(Blocks.EMERALD_BLOCK), "~ ~1 ~ is not one up along y on the east face");
			int spread = run(helper, Vec3.atCenterOf(stands), "forceload query");
			helper.assertTrue(spread != 0, "/forceload query found no chunks");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void biomeOverEdge(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		BoundingBox box = overEdge(layout, 60);
		loaded(helper, layout, box, () -> {
			run(helper, Vec3.atCenterOf(storage(layout, new BlockPos(box.minX(), box.maxY(), box.minZ()))), "fillbiome "
				+ box.minX() + " " + box.minY() + " " + box.minZ() + " " + box.maxX() + " " + box.maxY() + " " + box.maxZ() + " minecraft:cherry_grove");
			for (BlockPos pos : List.of(new BlockPos(box.minX(), box.maxY(), box.minZ()), new BlockPos(box.maxX(), box.minY(), box.minZ()))) {
				BlockPos stored = storage(layout, pos);
				helper.assertTrue(level.getNoiseBiome(stored.getX() >> 2, stored.getY() >> 2, stored.getZ() >> 2).is(net.minecraft.world.level.biome.Biomes.CHERRY_GROVE),
					"/fillbiome left out " + pos);
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 100000)
	public static void eyeOfEnderFliesToEdge(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		int up = layout.offsetX(face(Direction.UP));
		EyeOfEnder eye = new EyeOfEnder(level, up + 0.5, Y, 0.5);
		eye.signalTo(new BlockPos(layout.offsetX(face(Direction.EAST)), Y, 0));
		eye.tick();
		Vec3 way = eye.getDeltaMovement();
		int[] motion = layout.motion(face(Direction.EAST), face(Direction.UP));
		Vec3 shown = SeamInteraction.move(motion, new Vec3(layout.offsetX(face(Direction.EAST)) + 0.5, Y, 0.5));
		helper.assertTrue(way.x * Math.signum(shown.x - up) > 0.0 && Math.abs(way.z) < Math.abs(way.x), "the eye flies along " + way + " and not to the edge of the east face");
		helper.succeed();
	}

	/** The opposite faces are half a day apart, and code on a face reads its own time. */
	@GameTest(template = "empty")
	public static void localTime(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		float clock = level.getTimeOfDay(1.0F);
		float[] times = new float[2];
		int radius = layout.radius;
		for (int i = 0; i < 2; i++) {
			int at = i;
			int face = face(i == 0 ? Direction.UP : Direction.DOWN);
			CubeTime.at(level, layout.offsetX(face) + 0.5, layout.centerY + radius, 0.5, () -> times[at] = level.getTimeOfDay(1.0F));
		}
		// The day fraction of vanilla is not even over the day, so half a day is checked in ticks and the reading by its function.
		long dayTime = level.getDayTime();
		int[] offsets = new int[2];
		for (int i = 0; i < 2; i++) {
			offsets[i] = CubeTime.offsetTicks(layout, dayTime, layout.offsetX(face(i == 0 ? Direction.UP : Direction.DOWN)) + 0.5, layout.centerY + radius, 0.5);
			float expected = level.dimensionType().timeOfDay(dayTime + offsets[i]);
			helper.assertTrue(Math.abs(times[i] - expected) < 1.0E-3F, "face " + i + " reads " + times[i] + ", not " + expected);
		}
		int apart = Math.floorMod(offsets[1] - offsets[0], CubeTime.DAY_TICKS);
		helper.assertTrue(Math.abs(apart - 12000) <= 1, "the up and the down face are " + apart + " ticks apart, not half a day");
		helper.assertTrue(level.getTimeOfDay(1.0F) == clock, "the time of the level did not come back");
		helper.succeed();
	}

	/** Whatever can be built on a face has the light of its local time, and far over it the sun always shines. */
	@GameTest(template = "empty")
	public static void sunlightOverTheAir(GameTestHelper helper) {
		SeamLayout layout = SeamLayout.of(helper.getLevel());
		double top = layout.centerY + layout.stratosphereTop();
		for (Direction direction : Direction.values()) {
			int face = face(direction);
			double x = layout.offsetX(face) + 0.5;
			for (double y = layout.centerY + layout.radius; y < top; y += 16.0) {
				float share = CubeTime.sunlight(layout, x, y, 0.5);
				helper.assertTrue(share == 0.0F, "on " + direction + " at " + y + " the light is " + share + " sunlight");
			}
			float last = 0.0F;
			for (double out = layout.stratosphereTop(); out < layout.stratosphereTop() + 400.0; out += 4.0) {
				Vec3 at = new Vec3(layout.spaceX + 0.5, layout.centerY, 0.5)
					.add(new Vec3(direction.getStepX(), direction.getStepY(), direction.getStepZ()).scale(out));
				float share = CubeTime.sunlight(layout, at.x, at.y, at.z);
				helper.assertTrue(share >= last && share - last < 0.03F, "over " + direction + " at " + out + " the sunlight goes from " + last + " to " + share);
				last = share;
			}
			helper.assertTrue(last == 1.0F, "over " + direction + " there is only " + last + " sunlight far out");
		}
		helper.succeed();
	}

	/** The setting is off in the test world, so a merchant adds only the heavy upgrade, and the loot tables read. */
	@GameTest(template = "empty")
	public static void tradesAndLoot(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var villager = helper.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 1));
		villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.ARMORER).setLevel(2));
		villager.getOffers();
		boolean upgrade = villager.getOffers().stream().anyMatch(offer -> offer.getResult().is(dev.cubism.gravity.GravityLock.HEAVY_UPGRADE_TEMPLATE));
		helper.assertTrue(upgrade, "an armorer of level 2 has no heavy upgrade template");
		int before = villager.getOffers().size();
		ExtraItemSources.addTradeSet(villager, "armorer/level_2");
		helper.assertTrue(villager.getOffers().size() == before + (ExtraItemSources.enabled(level) ? 1 : 0), "the trades do not follow the setting");
		villager.discard();
		for (String table : List.of("entities/creeper", "gameplay/hero_of_the_village/mason_gift", "gameplay/hero_of_the_village/weaponsmith_gift")) {
			LootTable loot = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace(table)));
			helper.assertTrue(loot != LootTable.EMPTY, "the loot table " + table + " did not load");
		}
		helper.assertTrue(dev.cubism.gravity.GravityLock.HEAVY_BOOTS.isValidRepairItem(
				dev.cubism.gravity.GravityLock.HEAVY_BOOTS.getDefaultInstance(), Items.IRON_INGOT.getDefaultInstance()), "iron does not repair the heavy boots");
		helper.succeed();
	}
}
