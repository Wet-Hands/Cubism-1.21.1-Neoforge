package dev.cubism.compat.sable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import dev.cubism.cube.SeamLayout;
import dev.cubism.gravity.GravityEntityAccess;
import dev.cubism.gravity.HeldFrame;
import dev.cubism.seam.SeamCrossing;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.object.ArbitraryPhysicsObject;
import dev.ryanhcode.sable.api.physics.object.rope.RopeHandle;
import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Moves a ship into the region of the next face when its center is past the diagonal, as {@link SeamCrossing} moves an
 * entity. What hangs on the ship moves in the same step: ships that it touches or is tied to, ropes, and all who stand or
 * sit on it. A ship that is tied to the world stays in its region until it is free, as the tie would pull it back
 * through the void between the regions.
 */
public final class ShipCrossing {
	/** The guides that other mods hold ships with. */
	public static final List<Guide> GUIDES = new ArrayList<>();

	private ShipCrossing() {}

	/** A tie to the world that its mod makes again in the new region, such as that of a cart to its track. */
	public interface Guide {
		boolean holds(ServerSubLevel ship);

		void release(ServerSubLevel ship);
	}

	public static void tick(ServerSubLevelContainer container, SubLevelPhysicsSystem physics) {
		ServerLevel level = container.getLevel();
		SeamLayout layout = SeamLayout.of(level);
		if (layout == null) {
			return;
		}
		Set<SubLevel> done = new HashSet<>();
		for (ServerSubLevel ship : List.copyOf(container.getAllSubLevels())) {
			if (ship.isRemoved() || done.contains(ship) || target(layout, ship) < 0) {
				continue;
			}
			Set<ServerSubLevel> group = group(ship, physics);
			if (group == null) {
				continue;
			}
			done.addAll(group);
			// The heaviest ship leads. A small one that hangs over the edge would else pull all of them back and forth.
			ServerSubLevel lead = ship;
			for (ServerSubLevel other : group) {
				if (other.getMassTracker().getMass() > lead.getMassTracker().getMass()) {
					lead = other;
				}
			}
			int from = ShipSeams.region(layout, lead.logicalPose().position());
			int to = target(layout, lead);
			if (to >= 0) {
				cross(level, layout, physics, group, from, to);
			}
		}
	}

	/** The region that a ship should move to, or -1 when it stays. */
	private static int target(SeamLayout layout, ServerSubLevel ship) {
		Vector3dc center = ship.logicalPose().position();
		int region = ShipSeams.region(layout, center);
		int space = layout.spaceHandoff(region, center.x(), center.y(), center.z(), -1, 0.0);
		if (space >= 0 || region < 0 || region == SeamLayout.SPACE) {
			return space;
		}
		int face = layout.crossingFace(center.x(), center.y(), center.z(), SeamCrossing.MARGIN);
		return face < 0 ? -1 : layout.crossingTarget(region, face, center.x(), center.y(), center.z());
	}

	/** The ships that must cross together with {@code ship}, or null when one of them is tied to the world. */
	private static @Nullable Set<ServerSubLevel> group(ServerSubLevel ship, SubLevelPhysicsSystem physics) {
		List<ShipLinks.Link> links = physics.getPipeline() instanceof ShipLinks known ? known.cubism$links() : List.of();
		Set<ServerSubLevel> group = new HashSet<>();
		List<ServerSubLevel> open = new ArrayList<>(List.of(ship));
		while (!open.isEmpty()) {
			ServerSubLevel next = open.removeLast();
			if (!group.add(next)) {
				continue;
			}
			open.addAll(SubLevelHelper.getLoadingDependencyChain(next));
			for (ShipLinks.Link link : links) {
				if (link.a() != next && link.b() != next) {
					continue;
				}
				PhysicsPipelineBody other = link.a() == next ? link.b() : link.a();
				if (other == null && GUIDES.stream().noneMatch(guide -> guide.holds(next))) {
					return null;
				}
				if (other instanceof ServerSubLevel tied) {
					open.add(tied);
				}
			}
			for (ArbitraryPhysicsObject object : physics.getArbitraryObjects()) {
				if (!(object instanceof RopeEnds rope) || rope.cubism$ends().values().stream().noneMatch(end -> end.ship() == next)) {
					continue;
				}
				for (RopeEnds.End end : rope.cubism$ends().values()) {
					if (end.ship() == null) {
						return null;
					}
					open.add(end.ship());
				}
			}
		}
		group.removeIf(ServerSubLevel::isRemoved);
		return group;
	}

	private static void cross(ServerLevel level, SeamLayout layout, SubLevelPhysicsSystem physics, Set<ServerSubLevel> group, int from, int to) {
		// A ship that a corner has put into a third region waits: the motion between two regions would throw it out.
		for (ServerSubLevel ship : group) {
			if (ShipSeams.region(layout, ship.logicalPose().position()) != from) {
				return;
			}
		}
		int[] m = layout.motion(from, to);
		// Sable takes a ship out of the world when a chunk under it is not there.
		for (ServerSubLevel ship : group) {
			if (!loaded(level, m, ship.boundingBox())) {
				return;
			}
		}
		// The riders are found by the poses of the ships, so before the ships move.
		List<Entity> riders = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (ShipSeams.shipOf(entity) instanceof ServerSubLevel ship && group.contains(ship)
				&& SeamInteraction.regionFace(layout, entity.getX(), entity.getZ()) == from) {
				riders.add(entity);
			}
		}
		riders.forEach(HeldFrame::release);
		PhysicsPipeline pipeline = physics.getPipeline();
		for (ServerSubLevel ship : group) {
			GUIDES.forEach(guide -> guide.release(ship));
			moveShip(pipeline, m, ship);
		}
		moveRopes(physics, m, group);
		for (Entity rider : riders) {
			moveRider(layout, m, rider, from, to);
		}
	}

	private static boolean loaded(ServerLevel level, int[] m, BoundingBox3dc box) {
		Vector3d a = ShipSeams.move(m, new Vector3d(box.minX(), box.minY(), box.minZ()));
		Vector3d b = ShipSeams.move(m, new Vector3d(box.maxX(), box.maxY(), box.maxZ()));
		int maxX = SectionPos.blockToSectionCoord(Math.max(a.x, b.x) + 1.0);
		int maxZ = SectionPos.blockToSectionCoord(Math.max(a.z, b.z) + 1.0);
		for (int x = SectionPos.blockToSectionCoord(Math.min(a.x, b.x) - 1.0); x <= maxX; x++) {
			for (int z = SectionPos.blockToSectionCoord(Math.min(a.z, b.z) - 1.0); z <= maxZ; z++) {
				if (!PhysicsChunkTicketManager.isChunkLoadedEnough(level, x, z)) {
					return false;
				}
			}
		}
		return true;
	}

	private static void moveShip(PhysicsPipeline pipeline, int[] m, ServerSubLevel ship) {
		Vector3d linear = ShipSeams.rotate(m, pipeline.getLinearVelocity(ship, new Vector3d()));
		Vector3d angular = ShipSeams.rotate(m, pipeline.getAngularVelocity(ship, new Vector3d()));
		Pose3d pose = new Pose3d(ship.logicalPose());
		ShipSeams.move(m, pose);
		pipeline.teleport(ship, pose.position(), pose.orientation());
		// The engine keeps the velocity of a body that it teleports, in the frame of the old region.
		linear.sub(pipeline.getLinearVelocity(ship, new Vector3d()));
		angular.sub(pipeline.getAngularVelocity(ship, new Vector3d()));
		pipeline.addLinearAndAngularVelocity(ship, linear, angular);
		// Riders move by the step from the last pose, so it turns along.
		ShipSeams.move(m, (Pose3d) ship.lastPose());
		ShipSeams.rotate(m, ship.latestLinearVelocity);
		ShipSeams.rotate(m, ship.latestAngularVelocity);
		ship.updateBoundingBox();
		ship.forceUpdateGlobalBounds();
	}

	private static void moveRopes(SubLevelPhysicsSystem physics, int[] m, Collection<ServerSubLevel> group) {
		List<RopePhysicsObject> ropes = new ArrayList<>();
		for (ArbitraryPhysicsObject object : physics.getArbitraryObjects()) {
			if (object instanceof RopePhysicsObject rope && ((RopeEnds) rope).cubism$ends().values().stream().anyMatch(end -> group.contains(end.ship()))) {
				ropes.add(rope);
			}
		}
		for (RopePhysicsObject rope : ropes) {
			Map<RopeHandle.AttachmentPoint, RopeEnds.End> ends = new EnumMap<>(RopeHandle.AttachmentPoint.class);
			ends.putAll(((RopeEnds) rope).cubism$ends());
			// The engine has no way to move the points of a rope, so it gets the rope again.
			physics.removeObject(rope);
			rope.getPoints().forEach(point -> ShipSeams.move(m, point));
			physics.addObject(rope);
			ends.forEach((point, end) -> rope.setAttachment(point, end.location(), end.ship()));
		}
	}

	/**
	 * The client of a player on a ship makes the same turn when it shows the ship in the new region (see
	 * {@code ShipView}), and its movements are relative to the ship. So a player gets no teleport from here.
	 */
	private static void moveRider(SeamLayout layout, int[] m, Entity rider, int from, int to) {
		if (to == SeamLayout.SPACE) {
			((GravityEntityAccess) rider).cubism$setSpaceFace(from);
		}
		SeamCrossing.Turned turned = SeamCrossing.turned(layout, rider, to);
		Vec3 feet = SeamCrossing.turnedFeet(m, rider, rider.position());
		if (rider instanceof ServerPlayer) {
			rider.absMoveTo(feet.x, feet.y, feet.z, turned.yRot(), turned.xRot());
		} else {
			rider.moveTo(feet.x, feet.y, feet.z, turned.yRot(), turned.xRot());
		}
		rider.setDeltaMovement(turned.velocity());
		if (rider instanceof LivingEntity) {
			ShipSeams.rotate(m, ((LivingEntityMovementExtension) rider).sable$getInheritedVelocity());
		}
		if (rider instanceof ServerPlayer player) {
			player.connection.resetPosition();
		}
	}
}
