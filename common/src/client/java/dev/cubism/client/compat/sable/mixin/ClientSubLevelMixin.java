package dev.cubism.client.compat.sable.mixin;

import dev.cubism.client.compat.sable.ShipView;
import dev.cubism.client.compat.sable.ShownShip;
import dev.cubism.compat.sable.ShipSeams;
import dev.cubism.cube.SeamLayout;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientSubLevel.class, remap = false)
public abstract class ClientSubLevelMixin extends SubLevel implements ShownShip {
	@Shadow private float lastRenderPosePartialTick;

	/**
	 * The region that the poses are in, or -1 while they are as the server sent them. It is not read from the position:
	 * high over another face that can lie in the storage of a third one.
	 */
	@Unique private int cubism$region = -1;

	protected ClientSubLevelMixin(Level level, int plotX, int plotY, Pose3d pose) {
		super(level, plotX, plotY, pose);
	}

	@Shadow
	public abstract void forceUpdateBounds();

	@Override
	public void cubism$show(int region) {
		SeamLayout layout = SeamLayout.of(this.getLevel());
		if (layout == null || region < 0 || region == this.cubism$region) {
			return;
		}
		this.cubism$turn(layout, this.logicalPose(), region);
		this.cubism$turn(layout, this.lastPose, region);
		this.cubism$region = region;
		this.lastRenderPosePartialTick = -1.0F;
		this.forceUpdateBounds();
	}

	@Unique
	private void cubism$turn(SeamLayout layout, Pose3d pose, int region) {
		if (this.cubism$region < 0) {
			ShipSeams.moveInto(layout, pose, region);
		} else {
			ShipSeams.move(layout.motion(this.cubism$region, region), pose);
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void cubism$showAtPlayer(CallbackInfo ci) {
		this.cubism$show(ShipView.region(this.getLevel()));
	}

	@Inject(method = "tick", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/ClientSubLevel;updateBoundingBox()V"))
	private void cubism$turnNewPose(CallbackInfo ci) {
		if (this.cubism$region >= 0) {
			ShipSeams.moveInto(SeamLayout.of(this.getLevel()), this.logicalPose(), this.cubism$region);
		}
	}

	@Inject(method = "setInitialPosesFrom", at = @At("TAIL"))
	private void cubism$turnFirstPoses(CallbackInfo ci) {
		this.cubism$region = -1;
		this.cubism$show(ShipView.region(this.getLevel()));
	}
}
