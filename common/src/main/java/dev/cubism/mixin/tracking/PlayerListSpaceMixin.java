package dev.cubism.mixin.tracking;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.cube.SeamLayout;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Moves who comes back to a world of an older version into the space region of today, see {@link SeamLayout#movedSpace}.
 * Not in {@link PlayerListMixin}, which is left out when Sable is there.
 */
@Mixin(PlayerList.class)
public abstract class PlayerListSpaceMixin {
	/** The space region was elsewhere in older versions. Who logged out in it floats at the same place beside the planet. */
	@Inject(method = "placeNewPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;setServerLevel(Lnet/minecraft/server/level/ServerLevel;)V", shift = At.Shift.AFTER))
	private void cubism$moveWithSpace(CallbackInfo ci, @Local(argsOnly = true) ServerPlayer player) {
		SeamLayout layout = SeamLayout.of(player.level());
		Vec3 moved = layout == null ? null : layout.movedSpace(player.position());
		if (moved != null) {
			player.setPos(moved);
		}
	}

	/** The same for what the player rides, which is saved with the player. */
	@ModifyArg(method = "placeNewPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityType;loadEntityRecursive(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/world/level/Level;Ljava/util/function/Function;)Lnet/minecraft/world/entity/Entity;"))
	private CompoundTag cubism$moveVehicleWithSpace(CompoundTag vehicle, @Local(argsOnly = true) ServerPlayer player) {
		SeamLayout layout = SeamLayout.of(player.level());
		if (layout != null) {
			cubism$moveSaved(layout, vehicle);
		}
		return vehicle;
	}

	@Unique
	private static void cubism$moveSaved(SeamLayout layout, CompoundTag entity) {
		ListTag pos = entity.getList("Pos", Tag.TAG_DOUBLE);
		Vec3 moved = pos.size() == 3 ? layout.movedSpace(new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2))) : null;
		if (moved != null) {
			pos.set(0, DoubleTag.valueOf(moved.x));
			pos.set(2, DoubleTag.valueOf(moved.z));
		}
		for (Tag passenger : entity.getList("Passengers", Tag.TAG_COMPOUND)) {
			cubism$moveSaved(layout, (CompoundTag) passenger);
		}
	}
}
