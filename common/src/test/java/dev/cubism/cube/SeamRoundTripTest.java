package dev.cubism.cube;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Storage to cube to storage returns the start, on every face, also on the diagonals and in the corners. */
class SeamRoundTripTest {
	private final SeamLayout layout = new SeamLayout(CubePlanetMath.TINY_DIAMETER_CHUNKS);

	@Test
	void blocksReturnToStorage() {
		int r = this.layout.radius;
		int[] at = {-r, -r + 1, -1, 0, 1, r - 1, r};
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			for (int x : at) {
				for (int z : at) {
					int reach = Math.max(Math.abs(x), Math.abs(z));
					// On the diagonal, one above it, and on the surface.
					for (int y : new int[] {this.layout.centerY + reach, this.layout.centerY + reach + 1, this.layout.surfaceY}) {
						int[] start = {this.layout.offsetX(face) + x, y, z};
						int[] out = new int[3];
						this.layout.toCube(face, start[0], start[1], start[2], out);
						this.layout.toStorage(face, out[0], out[1], out[2], out);
						assertArrayEquals(start, out);
					}
				}
			}
		}
	}

	@Test
	void continuousPositionsReturnToStorage() {
		int r = this.layout.radius;
		for (int face = 0; face < SeamLayout.FACES.length; face++) {
			for (double x = -r + 10.25; x < r - 10; x += 37.5) {
				for (double z = -r + 10.75; z < r - 10; z += 41.5) {
					Vec3 start = new Vec3(this.layout.offsetX(face) + x, this.layout.surfaceY + 3.5, z);
					Vec3 back = this.layout.storageToCube(face, start.x, start.y, start.z);
					back = this.layout.cubeToStorage(back.x, back.y, back.z);
					assertTrue(back.distanceTo(start) < 1.0E-9, () -> "face position " + start);
				}
			}
		}
	}

	/** The space region is near the origin, where ships are exact, and holds the planet with room around it. */
	@Test
	void spaceIsBesideTheFaces() {
		for (int diameter : new int[] {7, 12, 24, 32, 48, 80, 128}) {
			SeamLayout layout = new SeamLayout(diameter);
			double out = layout.gravity.exosphereRadius() + 900.0;
			assertTrue(layout.spaceX > -5000, () -> diameter + " chunks: space is at " + layout.spaceX);
			assertTrue(layout.spaceX % 16 == 0);
			for (Vec3 cube : new Vec3[] {new Vec3(out, 0, 0), new Vec3(-out, 0, 0), new Vec3(0, out, 0), new Vec3(0, -out, 0), new Vec3(0, 0, out), new Vec3(out, out, -out)}) {
				Vec3 stored = layout.cubeToStorage(cube.x, cube.y, cube.z);
				assertTrue(layout.regionAt((int) Math.floor(stored.x), (int) Math.floor(stored.z)) == SeamLayout.SPACE, () -> cube + " is stored at " + stored);
				assertTrue(layout.storageToCube(stored).distanceTo(cube) < 1.0E-6, () -> cube + " comes back as " + layout.storageToCube(stored));
			}
			// The strip of the first face begins where space ends.
			assertTrue(layout.regionAt(layout.maxX(SeamLayout.SPACE), 0) == 0 && layout.regionAt(layout.maxX(SeamLayout.SPACE) - 1, 0) == SeamLayout.SPACE);
			Vec3 tooFar = layout.cubeToStorage(1.0E6, 0, 0);
			assertTrue(layout.regionAt((int) Math.floor(tooFar.x), 0) == SeamLayout.SPACE, () -> "far out is stored at " + tooFar);
		}
	}

	@Test
	void oldSpaceMoves() {
		Vec3 moved = this.layout.movedSpace(new Vec3(-10_000_000 + 700.5, 12.0, -3.5));
		assertTrue(moved != null && moved.distanceTo(new Vec3(this.layout.spaceX + 700.5, 12.0, -3.5)) < 1.0E-6, () -> "moved to " + moved);
		assertTrue(this.layout.movedSpace(moved) == null && this.layout.movedSpace(new Vec3(0.5, 64.0, 0.5)) == null);
	}

	@Test
	void crossingThereAndBackIsNoMove() {
		for (int from = 0; from < SeamLayout.FACES.length; from++) {
			for (int to = 0; to < SeamLayout.FACES.length; to++) {
				int[] there = this.layout.motion(from, to);
				int[] back = this.layout.motion(to, from);
				int[] start = {this.layout.offsetX(from) + 7, 70, -13};
				assertArrayEquals(start, move(back, move(there, start)));
			}
		}
	}

	/** The block form of a motion, without the extra block that continuous positions get on a negated axis. */
	private static int[] move(int[] m, int[] p) {
		int[] out = new int[3];
		for (int i = 0; i < 3; i++) {
			int row = m[i * 3] + m[i * 3 + 1] + m[i * 3 + 2];
			out[i] = m[i * 3] * p[0] + m[i * 3 + 1] * p[1] + m[i * 3 + 2] * p[2] + m[9 + i] - (row < 0 ? 1 : 0);
		}
		return out;
	}
}
