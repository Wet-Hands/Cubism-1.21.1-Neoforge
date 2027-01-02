package dev.cubism.client.compat.sable;

import dev.cubism.client.CubeFlight;
import dev.cubism.compat.sable.ShipSeams;
import dev.cubism.cube.SeamLayout;
import dev.cubism.seam.SeamInteraction;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Ships on the client. The renderer, the collision and the raycast of Sable know one frame only, so every ship is held
 * in the region of the local player, where it shows. A ship over an edge then hangs past the wedge of that face, which
 * is what the player sees of the next one.
 */
public final class ShipView {
	private ShipView() {}

	/**
	 * The region of the local player, or -1 off a cube. With Immersive Portals the ships of a cube can show to a player in another
	 * level. They stay in the region that they are in, as the place of that player is not one on the cube.
	 */
	public static int region(Level level) {
		LocalPlayer player = Minecraft.getInstance().player;
		SeamLayout layout = SeamLayout.of(level);
		return layout == null || player == null || player.level() != level ? -1 : SeamInteraction.regionFace(layout, player.getX(), player.getZ());
	}

	public static void follow(LocalPlayer player) {
		ClientSubLevelContainer container = ClientSubLevelContainer.getContainer(player.clientLevel);
		int region = region(player.clientLevel);
		if (container == null || region < 0) {
			return;
		}
		for (ClientSubLevel ship : container.getAllSubLevels()) {
			((ShownShip) ship).cubism$show(region);
		}
	}

	/**
	 * Takes the player over the edge when the ship that carries it went over on the server. The server does the same with
	 * its player and sends no teleport for it, as the two would come at different times.
	 */
	public static void carryPlayer(ClientSubLevelContainer container) {
		LocalPlayer player = Minecraft.getInstance().player;
		SeamLayout layout = SeamLayout.of(container.getLevel());
		if (player == null || player.level() != container.getLevel() || layout == null || !(ShipSeams.shipOf(player) instanceof ClientSubLevel ship)) {
			return;
		}
		int from = region(player.level());
		int to = ShipSeams.region(layout, ship.getInterpolator().getInterpolatedPose().position());
		if (from < 0 || to < 0 || from == to) {
			return;
		}
		LivingEntityMovementExtension movement = (LivingEntityMovementExtension) player;
		ShipSeams.rotate(layout.motion(from, to), movement.sable$getInheritedVelocity());
		CubeFlight.carriedAcross(player, from, to, player.getY() + player.getBbHeight() / 2.0);
	}
}
