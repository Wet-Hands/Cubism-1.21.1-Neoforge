package dev.cubism.compat.sable.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.cubism.compat.sable.ShipCrossing;
import dev.cubism.compat.sable.ShipSeams;
import dev.cubism.compat.sable.ShipTerrain;
import dev.cubism.cube.SeamLayout;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.physics.config.PhysicsConfigData;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SubLevelPhysicsSystem.class, remap = false)
public abstract class SubLevelPhysicsSystemMixin {
	@Shadow @Final private ServerLevel level;
	@Shadow @Final private PhysicsPipeline pipeline;
	@Shadow @Final private PhysicsConfigData config;

	/** Before the tickets of the tick, so that the ground of the new region is there for the first step in it. */
	@Inject(method = "tick(Ldev/ryanhcode/sable/api/sublevel/SubLevelContainer;)V", at = @At("HEAD"))
	private void cubism$cross(SubLevelContainer container, CallbackInfo ci) {
		ShipCrossing.tick((ServerSubLevelContainer) container, (SubLevelPhysicsSystem) (Object) this);
		ShipTerrain.tick(this.level, this.pipeline);
	}

	/**
	 * The engine has one pull for the whole level. Where the pull of the cube is another, each ship gets the difference.
	 *
	 * <p>The engine adds its pull in {@code n} small steps and moves the ship after each, so the pull of a whole step moves it
	 * by (n + 1) / 2n of that. Cubism can only push before and after. With that part before and the rest after, a ship moves as far
	 * as if the engine pulled it to the cube. With all of it before, a ship that floats drifted by 0.13 blocks in a second.
	 *
	 * <p>The names have no {@code $}: Immersive Portals Revamped steps all levels together in place of this loop. It runs the hooks
	 * of other mods there, and finds them by the part of the name after the last {@code $}.
	 */
	@Inject(method = "tickPipelinePhysics", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/PhysicsPipeline;physicsTick(D)V"))
	private void cubismPullToCube(ServerSubLevelContainer container, CallbackInfo ci, @Local(ordinal = 0) double step) {
		this.cubism$pull(container, step * (this.config.solverIterations + 1) / (2.0 * this.config.solverIterations));
	}

	/** After the poses are those of the end of the step, so that the next step of other mods sees the whole speed. */
	@Inject(
		method = "tickPipelinePhysics",
		at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/platform/SableEventPublishPlatform;postPhysicsTick(Ldev/ryanhcode/sable/sublevel/system/SubLevelPhysicsSystem;D)V")
	)
	private void cubismPullToCubeAfterStep(ServerSubLevelContainer container, CallbackInfo ci, @Local(ordinal = 0) double step) {
		this.cubism$pull(container, step * (this.config.solverIterations - 1) / (2.0 * this.config.solverIterations));
	}

	@Unique
	private void cubism$pull(ServerSubLevelContainer container, double time) {
		if (SeamLayout.of(this.level) == null) {
			return;
		}
		Vector3d constant = DimensionPhysicsData.getGravity(this.level);
		for (ServerSubLevel ship : container.getAllSubLevels()) {
			if (ship.isRemoved()) {
				continue;
			}
			Vector3d change = DimensionPhysicsData.getGravity(this.level, ship.logicalPose().position()).sub(constant);
			if (change.lengthSquared() > 1.0E-8) {
				this.pipeline.addLinearAndAngularVelocity(ship, change.mul(time), JOMLConversion.ZERO);
			}
		}
	}

	@Inject(method = "handleBlockChange", at = @At("TAIL"))
	private void cubism$changeAcrossSeam(
		SectionPos sectionPos, LevelChunkSection section, int x, int y, int z, BlockState oldState, BlockState newState, CallbackInfo ci
	) {
		ShipTerrain.changed((SubLevelPhysicsSystem) (Object) this, sectionPos.origin().offset(x, y, z), oldState, newState);
	}
}
