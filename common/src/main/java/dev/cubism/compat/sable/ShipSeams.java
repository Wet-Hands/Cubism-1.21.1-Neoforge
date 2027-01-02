package dev.cubism.compat.sable;

import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** The poses, the pull and the air of the ships of Sable on a cube. */
public final class ShipSeams {
	private static final Vec3 DOWN = new Vec3(0.0, -1.0, 0.0);

	private ShipSeams() {}

	public static int region(SeamLayout layout, Vector3dc pos) {
		return SeamInteraction.regionFace(layout, pos.x(), pos.z());
	}

	/** The ship that carries an entity. Sable still knows the one in the level that an entity left through a portal. */
	public static @Nullable SubLevel shipOf(Entity entity) {
		SubLevel ship = Sable.HELPER.getTrackingOrVehicleSubLevel(entity);
		return ship == null || ship.getLevel() != entity.level() ? null : ship;
	}

	public static Vector3d move(int[] m, Vector3d v) {
		return rotate(m, v).add(m[9], m[10], m[11]);
	}

	public static Vector3d rotate(int[] m, Vector3d v) {
		return v.set(
			m[0] * v.x + m[1] * v.y + m[2] * v.z,
			m[3] * v.x + m[4] * v.y + m[5] * v.z,
			m[6] * v.x + m[7] * v.y + m[8] * v.z
		);
	}

	/** Moves a pose by a face motion. The ship keeps its place on the cube. */
	public static void move(int[] m, Pose3d pose) {
		move(m, pose.position());
		// JOML takes the matrix column by column, and the motion is stored row by row.
		Matrix3d rotation = new Matrix3d(m[0], m[3], m[6], m[1], m[4], m[7], m[2], m[5], m[8]);
		pose.orientation().premul(new Quaterniond().setFromNormalized(rotation)).normalize();
	}

	/** Moves a pose into a region. False when it is there already, or in no region. */
	public static boolean moveInto(SeamLayout layout, Pose3d pose, int region) {
		int from = region(layout, pose.position());
		if (from < 0 || region < 0 || from == region) {
			return false;
		}
		move(layout.motion(from, region), pose);
		return true;
	}

	/** Where {@code pos} shows in the region of {@code at}. Both are in the world, not in a plot. */
	public static Vector3dc intoRegionOf(Level level, Vector3dc pos, Vector3dc at) {
		SeamLayout layout = SeamLayout.of(level);
		int[] m = layout == null ? null : SeamInteraction.regionMotion(layout, pos.x(), pos.z(), at.x(), at.z());
		return m == null ? pos : move(m, new Vector3d(pos));
	}

	static Vec3 inWorld(Level level, SeamLayout layout, Vec3 pos) {
		return SeamInteraction.regionFace(layout, pos.x, pos.z) >= 0 ? pos : Sable.HELPER.projectOutOfSubLevel(level, pos);
	}

	/**
	 * The pull at a position, in the frame of its region: 1 long on a face, and less far out in space. On a ship it is the
	 * pull at the place of the ship. Null off a cube, where the pull of Sable stays.
	 */
	public static @Nullable Vec3 pull(Level level, Vector3dc pos) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return null;
		}
		Vec3 at = inWorld(level, layout, JOMLConversion.toMojang(pos));
		int region = SeamInteraction.regionFace(layout, at.x, at.z);
		if (region < 0) {
			return null;
		}
		if (region == SeamLayout.SPACE) {
			Vec3 center = layout.cubeOffset(region, at.x, at.y, at.z);
			Vec3 pull = layout.gravity.spacePull(center.x, center.y, center.z);
			return pull == null ? Vec3.ZERO : pull;
		}
		Vec3 pull = layout.gravity.airGravity(at.x, at.y, at.z);
		return pull == null ? DOWN : pull;
	}

	/**
	 * The storage height at which a face has the same air as {@code pos}. Air gets thin with the distance from the cube,
	 * not with the storage height: that one falls past the diagonal, and in space it is the height over the middle of the cube.
	 */
	public static double airHeight(Level level, Vector3dc pos) {
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return pos.y();
		}
		Vec3 at = inWorld(level, layout, JOMLConversion.toMojang(pos));
		int region = SeamInteraction.regionFace(layout, at.x, at.z);
		if (region < 0) {
			return pos.y();
		}
		Vec3 center = layout.cubeOffset(region, at.x, at.y, at.z);
		return layout.centerY + 0.5 + Math.max(Math.abs(center.x), Math.max(Math.abs(center.y), Math.abs(center.z)));
	}

	static boolean stores(Level level, BlockPos pos) {
		return Sable.HELPER.getContaining(level, pos) != null;
	}

	static boolean reaches(Player player, BlockPos pos, double slop) {
		SubLevel ship = SeamLayout.of(player.level()) == null ? null : Sable.HELPER.getContaining(player.level(), pos);
		if (ship == null) {
			return false;
		}
		double range = player.blockInteractionRange() + slop;
		Vector3dc eye = intoRegionOf(player.level(), JOMLConversion.toJOML(player.getEyePosition()), ship.logicalPose().position());
		return new AABB(pos).distanceToSqr(JOMLConversion.toMojang(ship.logicalPose().transformPositionInverse(eye, new Vector3d()))) < range * range;
	}

	/**
	 * Sable adds the ships to the raycast of vanilla. The one across the seams takes its place on a cube, and without
	 * this a ship could not be clicked there.
	 */
	static BlockHitResult nearer(Level level, ClipContext context, BlockHitResult hit) {
		ClipContextExtension ships = (ClipContextExtension) context;
		boolean ignored = ships.sable$isIgnoreMainLevel();
		ships.sable$setIgnoreMainLevel(true);
		BlockHitResult ship;
		try {
			ship = level.clip(context);
		} finally {
			ships.sable$setIgnoreMainLevel(ignored);
		}
		if (ship.getType() == HitResult.Type.MISS) {
			return hit;
		}
		// The place of a hit on a ship is in the plot of the ship.
		double distance = Sable.HELPER.distanceSquaredWithSubLevels(level, context.getFrom(), ship.getLocation());
		return hit.getType() == HitResult.Type.MISS || distance < context.getFrom().distanceToSqr(hit.getLocation()) ? ship : hit;
	}
}
