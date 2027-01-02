package dev.cubism.gravity;

import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Entities that another mod stands upright in a frame of its own, such as the crew on the deck of a ship in space. That mod gives
 * them their pull and turns their movement, and their yaw and pitch are those in its frame. So Cubism leaves all of that alone, and
 * only eases the camera when such a frame begins or ends, and carries the view on from it after that.
 */
public final class HeldFrame {
	/** What the other mod tells about its entities. */
	public interface Holder {
		/** The turn from the frame of the entity to the axes of the level, or null for an entity that the mod does not hold. */
		@Nullable Quaternionf frame(Entity entity, float partialTicks);

		/** Lets go of an entity before Cubism moves it to another region: its position, yaw and pitch are again those of the level. */
		void release(Entity entity);
	}

	private static @Nullable Holder holder;

	private HeldFrame() {}

	/** Says which entities are held. There is one holder at most. */
	public static void setHolder(Holder holder) {
		HeldFrame.holder = holder;
	}

	public static @Nullable Quaternionf of(Entity entity, float partialTicks) {
		return holder == null ? null : holder.frame(entity, partialTicks);
	}

	public static boolean holds(Entity entity) {
		return of(entity, 1.0F) != null;
	}

	public static void release(Entity entity) {
		if (holder != null && holds(entity)) {
			holder.release(entity);
		}
	}
}
