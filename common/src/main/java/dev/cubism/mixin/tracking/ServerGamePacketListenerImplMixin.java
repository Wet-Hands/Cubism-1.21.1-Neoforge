package dev.cubism.mixin.tracking;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.seam.ItemAim;
import dev.cubism.seam.SeamCrossing;
import dev.cubism.seam.SeamInteraction;
import dev.cubism.gravity.GravityEntityAccess;
import dev.cubism.gravity.HeldFrame;
import dev.cubism.cube.SeamLayout;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


/**
 * The movement check treats world Y as the vertical axis: it ignores errors on Y and reads Y for jumps.
 * These handlers move both rules to the local vertical axis of the player.
 */
// Sable first turns a movement on a ship, which comes in the plot of the ship, into one in the world.
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 1100)
public abstract class ServerGamePacketListenerImplMixin {
	/** A crossing on the client lands within this many blocks of where the server turns the last position, in blocks. */
	@Unique private static final double MAX_CROSSING_MOVE = 32.0;

	/** A player who sinks by less than this in a tick floats, as in vanilla. */
	@Unique private static final double FALL_SPEED = 0.03125;

	@Shadow public ServerPlayer player;
	@Shadow private double lastGoodX;
	@Shadow private double lastGoodY;
	@Shadow private double lastGoodZ;
	@Shadow private double firstGoodX;
	@Shadow private double firstGoodY;
	@Shadow private double firstGoodZ;

	/** A bucket, boat or lily pad aims from the eye that the client sent for this use. */
	@WrapOperation(method = "handleUseItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItem(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;"))
	private InteractionResult cubism$useFromCameraEye(ServerPlayerGameMode gameMode, ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
		Operation<InteractionResult> original, @Local(argsOnly = true) ServerboundUseItemPacket packet) {
		return ItemAim.use(player, packet.getSequence(), () -> original.call(gameMode, player, level, stack, hand));
	}

	/**
	 * A player crosses a diagonal on its own client. The first movement in the new face region makes the same crossing
	 * here, so the rest of the check sees a short move.
	 */
	@Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
		target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V"))
	private void cubism$followClientCrossing(
		ServerboundMovePlayerPacket packet, CallbackInfo ci
	) {
		double requestedX = packet.getX(this.player.getX());
		double requestedY = packet.getY(this.player.getY());
		double requestedZ = packet.getZ(this.player.getZ());
		SeamLayout layout = SeamLayout.of(this.player.level());
		if (layout == null || this.player.isPassenger()) {
			return;
		}
		int face = SeamInteraction.regionFace(layout, this.player.getX(), this.player.getZ());
		int toFace = SeamInteraction.regionFace(layout, requestedX, requestedZ);
		if (face < 0 || toFace < 0 || face == toFace) {
			return;
		}
		HeldFrame.release(this.player);
		SeamCrossing.Turned turned = SeamCrossing.turned(layout, this.player, toFace);
		if (turned.position().distanceToSqr(requestedX, requestedY, requestedZ) > MAX_CROSSING_MOVE * MAX_CROSSING_MOVE) {
			return;
		}
		if (toFace == SeamLayout.SPACE) {
			((GravityEntityAccess) this.player).cubism$setSpaceFace(face);
		}
		Vec3 position = turned.position();
		this.player.absMoveTo(position.x, position.y, position.z, turned.yRot(), turned.xRot());
		this.player.setDeltaMovement(turned.velocity());
		this.firstGoodX = this.lastGoodX = position.x;
		this.firstGoodY = this.lastGoodY = position.y;
		this.firstGoodZ = this.lastGoodZ = position.z;
	}

	@Shadow private double vehicleFirstGoodX;
	@Shadow private double vehicleFirstGoodY;
	@Shadow private double vehicleFirstGoodZ;
	@Shadow private double vehicleLastGoodX;
	@Shadow private double vehicleLastGoodY;
	@Shadow private double vehicleLastGoodZ;

	/** The vehicle that a player steers crosses on that client too, and the server follows the same way. */
	@Inject(method = "handleMoveVehicle", at = @At("HEAD"))
	private void cubism$followClientVehicleCrossing(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		SeamLayout layout = SeamLayout.of(this.player.level());
		Entity vehicle = this.player.getRootVehicle();
		if (layout == null || vehicle == this.player || SeamCrossing.ridden(vehicle) != this.player) {
			return;
		}
		Vec3 requested = new Vec3(packet.getX(), packet.getY(), packet.getZ());
		int face = SeamInteraction.regionFace(layout, vehicle.getX(), vehicle.getZ());
		int toFace = SeamInteraction.regionFace(layout, requested.x, requested.z);
		if (face < 0 || toFace < 0 || face == toFace) {
			return;
		}
		SeamCrossing.Turned turned = SeamCrossing.turned(layout, vehicle, toFace);
		if (turned.position().distanceToSqr(requested) > MAX_CROSSING_MOVE * MAX_CROSSING_MOVE) {
			return;
		}
		if (toFace == SeamLayout.SPACE) {
			((GravityEntityAccess) vehicle).cubism$setSpaceFace(face);
		}
		Vec3 position = turned.position();
		vehicle.absMoveTo(position.x, position.y, position.z, turned.yRot(), turned.xRot());
		vehicle.setDeltaMovement(turned.velocity());
		this.vehicleFirstGoodX = this.vehicleLastGoodX = position.x;
		this.vehicleFirstGoodY = this.vehicleLastGoodY = position.y;
		this.vehicleFirstGoodZ = this.vehicleLastGoodZ = position.z;
		vehicle.positionRider(this.player);
	}

	/**
	 * Near a diagonal, the blocks under a player can belong to the next face, where the storage holds only cleared
	 * air. Collision reads those blocks from their owner, so this check must count them too.
	 */
	@Inject(method = "noBlocksAround", at = @At("RETURN"), cancellable = true)
	private void cubism$blocksAcrossSeam(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ() && SeamLayout.of(entity.level()) != null) {
			AABB box = entity.getBoundingBox().inflate(0.0625).expandTowards(0.0, -0.55, 0.0);
			cir.setReturnValue(entity.level().noBlockCollision(entity, box));
		}
	}

	/**
	 * A player floats in space, or falls toward a side of the planet, which is not down in storage. Without allow-flight
	 * the server kicked that player after 80 ticks. The flag counts as off there, not the limit as higher: that also ends
	 * the count, which otherwise went on in space and kicked the player in the first tick back over a face.
	 *
	 * <p>A player who falls does not float either. Vanilla means to check that, but it reads the movement only after it has
	 * set it to 0, so each fall of more than 80 ticks was a kick: one of about 160 blocks, and the sky of a cube is higher.
	 */
	@ModifyExpressionValue(method = "tick", at = {
		@At(value = "FIELD", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientIsFloating:Z", opcode = Opcodes.GETFIELD),
		@At(value = "FIELD", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clientVehicleIsFloating:Z", opcode = Opcodes.GETFIELD)
	})
	private boolean cubism$floats(boolean floating) {
		SeamLayout layout = floating ? SeamLayout.of(this.player.level()) : null;
		if (layout == null) {
			return floating;
		}
		if (SeamInteraction.regionFace(layout, this.player.getX(), this.player.getZ()) == SeamLayout.SPACE) {
			return false;
		}
		Vec3 pull = layout.gravity.airGravity(this.player.getX(), this.player.getY(), this.player.getZ());
		Vec3 movement = this.player.getKnownMovement();
		// A locked player falls straight down in storage, also where the pull over an edge turns.
		return -movement.y < FALL_SPEED && (pull == null || movement.dot(pull) < FALL_SPEED);
	}
}
