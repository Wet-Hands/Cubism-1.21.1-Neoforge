package dev.cubism.compat.sable;

import dev.cubism.cube.SeamLayout;
import dev.cubism.platform.Platform;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the shared code asks about the ships of Sable, its sub-levels. The blocks of a ship are stored in a plot far from
 * every region, and a pose puts them in the world. None of the classes of Sable is loaded without the mod.
 */
public final class Ships {
	public static final boolean LOADED = Platform.INSTANCE.isModLoaded("sable");

	private Ships() {}

	/** True for an entity that stands on a ship or sits in one. It moves to another region only together with the ship. */
	public static boolean carries(Entity entity) {
		return LOADED && ShipSeams.shipOf(entity) != null;
	}

	/** The nearer of a hit on the blocks of the regions and a hit on a ship along the same ray. */
	public static BlockHitResult nearer(Level level, ClipContext context, BlockHitResult hit) {
		return LOADED ? ShipSeams.nearer(level, context, hit) : hit;
	}

	/** Whether a player reaches a block of a ship that is in another region than the player. */
	public static boolean reaches(Player player, BlockPos pos, double slop) {
		return LOADED && ShipSeams.reaches(player, pos, slop);
	}

	/** Whether a position is one of the plot of a ship. */
	public static boolean stores(Level level, BlockPos pos) {
		return LOADED && ShipSeams.stores(level, pos);
	}

	/** Where a position in the plot of a ship shows in the world. Any other position stays. */
	public static Vec3 inWorld(Level level, SeamLayout layout, Vec3 pos) {
		return LOADED ? ShipSeams.inWorld(level, layout, pos) : pos;
	}
}
