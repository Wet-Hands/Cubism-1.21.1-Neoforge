package dev.cubism.client.mixin.sky;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.cubism.client.CubeFlight;
import dev.cubism.client.SeamClient;
import dev.cubism.client.compat.iris.CubeShaderPatch;
import dev.cubism.client.render.CubeClouds;
import dev.cubism.client.render.CubeSky;
import dev.cubism.cube.SeamLayout;
import dev.cubism.time.CubeTime;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;

/**
 * Places the sun, moon and stars where the one sun of the cube stands in the sky of the camera face. Vanilla turns them
 * about one fixed axis; on the cube the axis is tilted and differs per face. Sky colors come from the local time.
 * In 1.21.1 the level renderer draws the sky itself, so this is a mixin into it.
 */
@Mixin(LevelRenderer.class)
public abstract class SkyRendererMixin {
	@Shadow
	@Final
	private static ResourceLocation MOON_LOCATION;
	@Shadow
	@Final
	private static ResourceLocation SUN_LOCATION;
	@Shadow
	private @Nullable ClientLevel level;
	@Shadow
	private @Nullable VertexBuffer starBuffer;
	@Shadow
	@Final
	private Minecraft minecraft;

	/** The view while a shader pack draws the sky of the cube, else null. The pack gets the sky of vanilla, turned to the sun of the cube. */
	@Unique
	private @Nullable Matrix4f cubism$packView;

	/** Sets the state of the view that is drawn right now, or null between frames. */
	@Unique
	private static @Nullable Runnable cubism$drawnView;

	/**
	 * The layout and the state of the sky are those of one view. Immersive Portals draws the view through a portal inside of
	 * the frame, and that one can show another level, so the view around it gets its state back after that. This goes before
	 * the fog, which takes its color from the time of the camera.
	 */
	@WrapMethod(method = "renderLevel")
	private void cubism$ownState(
		DeltaTracker tracker, boolean outline, Camera camera, GameRenderer renderer, LightTexture lightTexture, Matrix4f view, Matrix4f projection, Operation<Void> original
	) {
		Runnable outer = cubism$drawnView;
		cubism$drawnView = () -> this.cubism$extractSky(tracker, camera);
		CubeSky.setInnerView(outer != null);
		cubism$drawnView.run();
		try {
			original.call(tracker, outline, camera, renderer, lightTexture, view, projection);
		} finally {
			cubism$drawnView = outer;
			if (outer != null) {
				outer.run();
			}
			CubeSky.setInnerView(false);
		}
	}

	@Unique
	private void cubism$extractSky(DeltaTracker tracker, Camera camera) {
		ClientLevel level = this.level;
		SeamLayout layout = level == null ? null : SeamLayout.of(level);
		SeamClient.layout = layout;
		CubeSky.setCelestial(null);
		Entity body = camera.getEntity();
		Vec3 position = camera.getPosition();
		if (layout == null) {
			CubeSky.setSurfaceUp(null, position);
			CubeSky.setFlatScroll(position);
			CubeSky.extractNone();
			return;
		}
		float partialTicks = tracker.getGameTimeDeltaPartialTick(true);
		// In a view of another level the player is not near the camera.
		Vec3 focus = body == null || body.level() != level ? position : CubeFlight.timeFocus(body, partialTicks);
		CubeSky.setSurfaceUp(layout, focus);
		CubeSky.setCubeFrame(layout, position, new Vector3f(0.0F, 1.0F, 0.0F).rotate(CubeFlight.shownFrame(body, partialTicks)));
		CubeTime.setView(level, focus);
		double ticks = CubeTime.clockTicks(level) + partialTicks;
		if (level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL) {
			CubeSky.setCelestial(CubeTime.celestial(layout, layout.regionOfX(Mth.floor(position.x)), ticks));
		}
		CubeSky.extract(level, position, focus, ticks);
	}

	@WrapMethod(method = "renderSky")
	private void cubism$renderSky(
		Matrix4f view, Matrix4f projection, float partialTicks, Camera camera, boolean foggy, Runnable skyFog, Operation<Void> original
	) {
		if (!CubeSky.active() || CubeSky.celestial() == null) {
			original.call(view, projection, partialTicks, camera, foggy, skyFog);
			return;
		}
		if (SeamClient.IRIS && CubeShaderPatch.packInUse()) {
			this.cubism$packView = view;
			try {
				original.call(view, projection, partialTicks, camera, foggy, skyFog);
			} finally {
				this.cubism$packView = null;
			}
			CubeSky.renderPlanetWithPack(view, projection);
			return;
		}
		skyFog.run();
		FogType fluid = camera.getFluidInCamera();
		boolean blind = camera.getEntity() instanceof LivingEntity living && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS));
		if (!foggy && !blind && fluid != FogType.POWDER_SNOW && fluid != FogType.LAVA) {
			CubeSky.render(this.level, view, projection, partialTicks, this.starBuffer, SUN_LOCATION, MOON_LOCATION);
		}
	}

	/** The last turn before the sun, the moon and the stars. The frame of the cube takes the place of all the turns before it. */
	@WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Quaternionf;)V", ordinal = 4))
	private void cubism$turnToSun(PoseStack pose, Quaternionf turn, Operation<Void> original) {
		if (this.cubism$packView == null) {
			original.call(pose, turn);
		} else {
			pose.last().pose().set(this.cubism$packView).mul(new Matrix4f(CubeSky.celestial()));
		}
	}

	/** Vanilla draws the glow of sunrise and sunset as a fan on the horizon of the camera face, which jumps at a crossing. */
	@WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getSunriseColor(FF)[F"))
	private float[] cubism$skipGlowFan(DimensionSpecialEffects effects, float timeOfDay, float partialTicks, Operation<float[]> original) {
		return this.cubism$packView == null ? original.call(effects, timeOfDay, partialTicks) : null;
	}

	/** Vanilla never shows the moon on a full day sky. On the cube it can stand high in the day, so it fades. */
	@Inject(method = "renderSky", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/LevelRenderer;MOON_LOCATION:Lnet/minecraft/resources/ResourceLocation;"))
	private void cubism$fadeMoon(Matrix4f view, Matrix4f projection, float partialTicks, Camera camera, boolean foggy, Runnable skyFog, CallbackInfo ci) {
		if (this.cubism$packView != null) {
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, (1.0F - this.level.getRainLevel(partialTicks)) * CubeSky.moonBrightness());
		}
	}

	/** Over the sides of the cube the camera is often lower than the horizon of vanilla, which then covers the sky with a dark disc. */
	@WrapOperation(method = "renderSky", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel$ClientLevelData;getHorizonHeight(Lnet/minecraft/world/level/LevelHeightAccessor;)D"))
	private double cubism$skipDarkDisc(ClientLevel.ClientLevelData data, LevelHeightAccessor level, Operation<Double> original) {
		return this.cubism$packView == null ? original.call(data, level) : Double.NEGATIVE_INFINITY;
	}

	/** Each face has its own layer of clouds. */
	@WrapMethod(method = "renderClouds")
	private void cubism$renderClouds(
		PoseStack poseStack, Matrix4f view, Matrix4f projection, float partialTicks, double x, double y, double z, Operation<Void> original
	) {
		ClientLevel level = this.level;
		float height = level.effects().getCloudHeight();
		SeamLayout layout = CubeSky.active() && !Float.isNaN(height) ? SeamLayout.of(level) : null;
		// Vanilla cuts its clouds at the edge of the 32 cells around the camera, four times the distance of the terrain at most.
		float end = Math.max(this.minecraft.gameRenderer.getRenderDistance() * 2.0F, 512.0F);
		if (!CubeClouds.render(layout, view, projection, level.getCloudColor(partialTicks), this.minecraft.options.getCloudsType(), height + 0.33F,
			new Vec3(x, y, z), end, level.getGameTime(), partialTicks)) {
			original.call(poseStack, view, projection, partialTicks, x, y, z);
		}
	}
}
