package dev.cubism.cube;

import dev.cubism.worldgen.structure.SeamFold;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Runs the cube math over a fixed set of inputs and writes one line for each result. This file uses only calls that
 * exist both in upstream on Minecraft 26.3 and in the backport, so {@code golden.txt.gz} is its output on upstream.
 * See {@code tools/golden.sh}.
 */
public final class GoldenValues {
	private final List<String> lines = new ArrayList<>();
	private String scope = "";

	public static List<String> generate() {
		GoldenValues values = new GoldenValues();
		values.planetMath();
		int[][] cubes = {{7, 16, 64, 128}, {12, 2, 64, 128}, {24, 16, 64, 128}, {48, 96, 200, 512}, {4096, 16, 64, 128}, {62500, 16, 64, 128}};
		for (int[] c : cubes) {
			SeamLayout overworld = new SeamLayout(c[0], c[1], c[2], c[3]);
			values.layout("cube" + c[0], overworld, 1000L + c[0]);
			values.layout("nether" + c[0], SeamLayout.nether(overworld), 2000L + c[0]);
		}
		return values.lines;
	}

	private void add(String name, Object... results) {
		StringBuilder line = new StringBuilder(this.scope).append(name);
		for (Object result : results) {
			line.append(' ').append(text(result));
		}
		this.lines.add(line.toString());
	}

	private static String text(Object o) {
		if (o == null) {
			return "null";
		}
		if (o instanceof Vec3 v) {
			return v.x + " " + v.y + " " + v.z;
		}
		if (o instanceof BlockPos p) {
			return p.getX() + " " + p.getY() + " " + p.getZ();
		}
		if (o instanceof BoundingBox b) {
			return b.minX() + " " + b.minY() + " " + b.minZ() + " " + b.maxX() + " " + b.maxY() + " " + b.maxZ();
		}
		if (o instanceof int[] a) {
			return Arrays.toString(a).replaceAll("[\\[\\],]", "");
		}
		if (o instanceof double[] a) {
			return Arrays.toString(a).replaceAll("[\\[\\],]", "");
		}
		return String.valueOf(o);
	}

	private void planetMath() {
		this.scope = "math ";
		for (int diameter : new int[] {1, 7, 12, 24, 80, 512, 62500}) {
			this.add("size", CubePlanetMath.getRadiusBlocks(diameter), CubePlanetMath.getCenterY(diameter),
				CubePlanetMath.getInnerBedrockRadius(diameter, 128), CubePlanetMath.getInnerBedrockRadius(diameter, 512));
		}
		for (int depth : new int[] {1, 64, 128, 129, 192, 193, 512}) {
			this.add("column", CubePlanetMath.columnMinY(depth));
		}
		for (int[] layers : new int[][] {{64, 128}, {10, 40}, {200, 512}}) {
			for (float d = -4.0F; d <= 600.0F; d += 7.25F) {
				this.add("depth", CubePlanetMath.vanillaDepth(d, layers[0], layers[1]), CubePlanetMath.crustDepth(d, layers[0], layers[1]));
			}
		}
		SplittableRandom random = new SplittableRandom(1L);
		for (int i = 0; i < 300; i++) {
			double x = random.nextDouble(-150, 150);
			double y = random.nextDouble(-150, 150);
			double z = random.nextDouble(-150, 150);
			double[] point = new double[3];
			CubePlanetMath.roundedCubeSurfacePoint(x, y, z, 100, 16, point);
			this.add("round", CubePlanetMath.roundedCubeDistance(x, y, z, 100, 16), point);
		}
	}

	private void layout(String name, SeamLayout layout, long seed) {
		this.scope = name + " ";
		this.add("fields", layout.radius, layout.centerY, layout.surfaceY, layout.openHeight, layout.nether, layout.innerBedrockRadius,
			layout.deepslateDepth, layout.coreDepth, layout.spacing, layout.overworldRadius(), layout.edgeRounding(), layout.hasSpace(),
			layout.stratosphereTop(), layout.sideSpaceLevel(), layout.gravity.turnRadius(), layout.gravity.exosphereRadius());
		int regions = SeamLayout.FACES.length + 1;
		for (int from = 0; from < regions; from++) {
			this.add("region", from, layout.offsetX(from), layout.rotation(from), layout.faceDown(from));
			for (int to = 0; to < regions; to++) {
				var group = layout.blockRotation(from, to);
				this.add("motion", from, to, layout.motion(from, to), layout.sharesSeam(from, to),
					group.rotate(Direction.EAST), group.rotate(Direction.UP), group.rotate(Direction.SOUTH));
			}
		}
		this.folds(layout);
		SplittableRandom random = new SplittableRandom(seed);
		for (int i = 0; i < 200; i++) {
			this.point(layout, random, i);
		}
		for (int i = 0; i < 12; i++) {
			int face = random.nextInt(SeamLayout.FACES.length);
			int x = layout.offsetX(face) + random.nextInt(-layout.radius, layout.radius + 1);
			int z = random.nextInt(-layout.radius, layout.radius + 1);
			LongOpenHashSet chunks = new LongOpenHashSet();
			layout.collectNeighborChunks(x, layout.surfaceY + 2, z, 6, chunks);
			long[] sorted = chunks.toLongArray();
			Arrays.sort(sorted);
			this.add("chunks", sorted.length, Arrays.hashCode(sorted));
		}
	}

	private void folds(SeamLayout layout) {
		int r = layout.radius;
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			for (int edge = 0; edge < SeamFold.EDGES; edge++) {
				SeamFold.Fold fold = layout.fold.get(face, edge);
				BlockPos pos = new BlockPos(layout.offsetX(face) + r + 5, 70, 3);
				BlockPos moved = fold.apply(pos);
				SeamFold.Fold deep = fold.atDepth(10);
				this.add("fold", face, edge, fold.to, fold.rotation(), moved, fold.inverse(moved), deep.apply(pos),
					fold.apply(new BoundingBox(pos.getX(), 60, -4, pos.getX() + 7, 80, 9)), fold.strip(0, 100));
			}
		}
	}

	/** A position of a face region, near an edge or a diagonal in most cases, or a position of space. */
	private void point(SeamLayout layout, SplittableRandom random, int i) {
		int r = layout.radius;
		int region = random.nextInt(SeamLayout.FACES.length);
		double x = layout.offsetX(region) + spread(random, r);
		double z = spread(random, r);
		double reach = Math.max(Math.abs(x - layout.offsetX(region)), Math.abs(z));
		double y = switch (i % 4) {
			case 0 -> layout.surfaceY + random.nextDouble(-20, 40);
			case 1 -> layout.centerY + reach + random.nextDouble(-6, 6);
			case 2 -> random.nextDouble(layout.centerY, layout.surfaceY + layout.openHeight + 60);
			default -> layout.surfaceY + layout.openHeight + random.nextDouble(-30, 60);
		};
		if (i % 10 == 9 && layout.hasSpace()) {
			region = SeamLayout.SPACE;
			double far = r + 700;
			x = layout.offsetX(SeamLayout.SPACE) + random.nextDouble(-far, far);
			y = layout.centerY + random.nextDouble(-far, far);
			z = random.nextDouble(-far, far);
		}
		int bx = (int) Math.floor(x);
		int by = (int) Math.floor(y);
		int bz = (int) Math.floor(z);
		Vec3 p = new Vec3(x, y, z);
		this.add("at", i, p, layout.faceIndexAt(bx), layout.inRegion(bx, bz), layout.inSpace(bx, bz), layout.regionAt(bx, bz), layout.regionOfX(bx));
		Vec3 cube = layout.storageToCube(region, x, y, z);
		this.add("cube", cube, layout.cubeOffset(region, x, y, z), layout.cubeToStorage(cube.x, cube.y, cube.z), layout.storageToCube(p), layout.ownerStorage(p));
		int[] out = new int[3];
		layout.toCube(region, bx, by, bz, out);
		this.add("block", out, layout.ownerFace(out[0], out[1], out[2]), layout.insideWedge(bx, by, bz), layout.drawsBlock(bx, by, bz));
		layout.toStorage(region, out[0], out[1], out[2], out);
		this.add("back", out);
		int[] owner = new int[3];
		boolean owned = layout.ownerStorage(bx, by, bz, owner);
		this.add("owner", owned, owner);
		int[] spaceOwner = new int[3];
		boolean spaceOwned = layout.spaceOwnerStorage(bx, by, bz, spaceOwner);
		this.add("spaceOwner", spaceOwned, spaceOwner);
		this.add("cross", layout.crossingFace(x, y, z, 0.0), layout.crossingFace(x, y, z, 1.0), layout.pastWedge(Math.min(region, 5), x, y, z),
			layout.spaceHandoff(region, x, y, z, -1, 0.0), layout.spaceHandoff(region, x, y, z, 2, 4.0), layout.crossingTarget(region, (region + 1) % 6, x, y, z));
		int[] motion = layout.motionBetween(bx, layout.offsetX((region + 1) % 6));
		this.add("between", motion);
		if (region != SeamLayout.SPACE) {
			var fold = layout.foldOfColumn(bx, bz);
			ChunkPos chunk = new ChunkPos(Math.floorDiv(bx, 16), Math.floorDiv(bz, 16));
			double[] surface = new double[3];
			layout.surfacePoint(bx, bz, surface);
			this.add("column", fold == null ? null : fold.to, layout.generationFloor(chunk), layout.emptyChunk(chunk), surface,
				layout.depthAt(bx, by, bz), layout.belowCubeSurface(bx, by, bz), layout.seaLevelAt(bx, bz, layout.surfaceY - 1),
				layout.inRoundedEdgeBand(bx, bz), layout.nearEdge(bx, bz, 8), layout.nearDiagonal(bx, by, bz, 8));
			BoundingBox box = new BoundingBox(bx, by - 8, bz, bx + 12, by + 8, bz + 12);
			this.add("piece", layout.splitsAtEdge(box, false), layout.splitsAtEdge(box, true), layout.hingeDepth(by), layout.storageY(by - 100));
			SeamLayout other = layout.nether ? new SeamLayout(layout.shape().diameterChunks()) : SeamLayout.nether(layout);
			this.add("portal", other.portalExit(layout, x, y, z), other.portalPosition(layout, x, y, z));
		}
		this.add("see", layout.faceCanBeSeen(i % 6, layout.cubeOffset(region, x, y, z)));
		this.add("gravity", layout.gravity.airGravity(x, y, z), layout.gravity.airGravity(x, y, z, 30.0), layout.gravity.pullAt(x, y, z, 12.0),
			layout.gravity.spacePull(cube.x, cube.y - layout.centerY, cube.z), layout.gravity.flightRadius(Math.abs(y - layout.centerY)));
		int face2 = random.nextInt(SeamLayout.FACES.length);
		Vec3 target = new Vec3(layout.offsetX(face2) + spread(random, r), layout.surfaceY + 2.0, spread(random, r));
		Vec3 aimed = SeamPaths.aim(layout, p, target);
		this.add("path", aimed, SeamPaths.aimOnMap(layout, p, target), SeamPaths.aimYaw(layout, p, target, 30.0F),
			SeamPaths.distance(layout, p, target), SeamPaths.fold(layout, p, aimed));
	}

	private static double spread(SplittableRandom random, int r) {
		double value = random.nextBoolean() ? random.nextDouble(-r - 24, r + 24) : r + random.nextDouble(-24, 24);
		return random.nextBoolean() ? value : -value;
	}
}
