package dev.cubism.client.compat.sodium;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.cubism.client.SeamClient;
import dev.cubism.client.compat.iris.IrisFaceUniforms;
import dev.cubism.client.compat.iris.IrisLink;
import dev.cubism.client.compat.sodium.mixin.ViewportAccessor;
import dev.cubism.cube.SeamLayout;
import java.util.function.Consumer;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.gl.device.RenderDevice;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.SortBehavior;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.trigger.CameraMovement;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

/**
 * One Sodium section manager per face region. Sodium draws the sections around one camera, and the face regions lie
 * far apart in storage. The manager of the face that holds the camera is Sodium's own. Every other manager draws
 * from the position that the camera would have in its face, with the fold that turns its face to the camera face.
 */
public final class SeamFaces {
	/** The faces and space, whose chunks are empty but hold the entities and blocks around a camera there. */
	private static final int FACES = SeamLayout.SPACE + 1;
	/** The ground that shows from high up reaches this far below the flat surface of a face: valleys and the sea floor. */
	private static final double DEPTH = 256.0;
	private static final double MAX_DISTANCE = 4096.0;
	private static final RenderSectionManager[] managers = new RenderSectionManager[FACES];
	/** Where the camera was in the frame of each face when its manager last ran, for the sorting of its water. */
	private static final Vector3d[] position = new Vector3d[FACES];
	private static final int[][] motion = new int[FACES][];
	private static final boolean[] drawn = new boolean[FACES];

	private static @Nullable ClientLevel level;
	private static @Nullable SeamLayout layout;
	private static int renderDistance;
	private static SortBehavior sortBehavior = SortBehavior.OFF;
	private static int primary = -1;
	/** How far from the camera a section can show, see {@link #searchDistance(float)}. */
	private static float farthest;
	/** The face whose manager runs or draws right now, or -1 while Sodium's own manager does. */
	private static int working = -1;

	private SeamFaces() {}

	public static boolean active() {
		return primary >= 0;
	}

	/**
	 * True for the level whose faces are here. With Immersive Portals there is a renderer of Sodium for each level that
	 * shows, and the faces belong to one of them.
	 */
	public static boolean activeFor(@Nullable ClientLevel of) {
		return active() && level == of;
	}

	/**
	 * True when the managers do not fit a level any more: it became a cube, stopped being one, or is another cube. Two
	 * cubes in one view do not take the faces from each other: the one that the player is in has them.
	 */
	public static boolean outdated(ClientLevel of) {
		SeamLayout wanted = SeamLayout.of(of);
		if (activeFor(of) || wanted == null) {
			return activeFor(of) && layout != wanted;
		}
		return !active() || !heldByPlayer();
	}

	/** True when the level that the player is in has the faces. */
	public static boolean heldByPlayer() {
		var player = Minecraft.getInstance().player;
		return active() && player != null && player.level() == level;
	}

	/** Gives up the faces of another level. Its renderer keeps the manager of the camera face and draws on with that one. */
	public static void leaveOthers(@Nullable ClientLevel of) {
		if (active() && level != of) {
			destroyAllBut(managers[primary]);
		}
	}

	public static int primary() {
		return primary;
	}

	public static void start(ClientLevel newLevel, SeamLayout newLayout, int distance, SortBehavior sort, int face) {
		level = newLevel;
		layout = newLayout;
		renderDistance = distance;
		sortBehavior = sort;
		primary = face;
	}

	/** The face whose sections Sodium handles right now: a folded face inside {@link #drive} and {@link #draw}, else the camera face. */
	public static int currentFace() {
		return working >= 0 ? working : primary;
	}

	/**
	 * Makes a face the one of the camera. The face that was it saw the camera last at {@code last}. Returns where the new
	 * one did, or null.
	 */
	public static @Nullable Vector3d setPrimary(int face, @Nullable Vector3d last) {
		position[primary] = last;
		primary = face;
		return position[face];
	}

	public static int faceOfChunk(int chunkX) {
		return layout == null ? 0 : layout.regionOfX((chunkX << 4) + 8);
	}

	public static int faceOfCamera(SeamLayout layout, Camera camera) {
		return layout.regionOfX((int) Math.floor(camera.getPosition().x));
	}

	public static RenderSectionManager manager(int face) {
		if (managers[face] == null) {
			try (CommandList commands = RenderDevice.INSTANCE.createCommandList()) {
				managers[face] = new RenderSectionManager(level, renderDistance, sortBehavior, commands);
			}
		}
		return managers[face];
	}

	public static @Nullable RenderSectionManager existing(int face) {
		return managers[face];
	}

	/** Destroys every manager but the one that Sodium destroys itself, and forgets all of them. */
	public static void destroyAllBut(@Nullable RenderSectionManager keep) {
		for (int f = 0; f < FACES; f++) {
			if (managers[f] != null && managers[f] != keep) {
				managers[f].destroy();
			}
			managers[f] = null;
			drawn[f] = false;
			position[f] = null;
		}
		primary = -1;
		level = null;
		layout = null;
	}

	public static void forEachManager(Consumer<RenderSectionManager> action) {
		for (RenderSectionManager manager : managers) {
			if (manager != null) {
				action.accept(manager);
			}
		}
	}

	/** The camera as it would stand in face {@code face}: the inverse of the motion that carries the face to the camera face. */
	private static Vector3d foldedCamera(int[] m, Vec3 camera) {
		double cx = camera.x - m[9], cy = camera.y - m[10], cz = camera.z - m[11];
		return new Vector3d(
			m[0] * cx + m[3] * cy + m[6] * cz,
			m[1] * cx + m[4] * cy + m[7] * cz,
			m[2] * cx + m[5] * cy + m[8] * cz);
	}

	/** Works out how far the ground is that shows from the camera. Runs before the managers do. */
	public static void aim(Camera camera) {
		Vec3 at = camera.getPosition();
		Vec3 offset = layout.cubeOffset(primary, at.x, at.y, at.z);
		double above = Math.max(Math.max(Math.abs(offset.x), Math.abs(offset.y)), Math.abs(offset.z)) - layout.radius;
		// Sodium searches a square this wide when the camera is over the top of the world, so there is a limit to it.
		farthest = (float) Math.min(renderDistance * 16.0 + Math.max(above, 0.0) + DEPTH, MAX_DISTANCE);
	}

	/** The search distance of the render lists that a folded manager builds now, or 0 when no limit applies. */
	private static float searchDistance;

	/**
	 * How far the render lists that are built now reach, where Sodium takes {@code distance}. Sodium draws nothing further
	 * below the camera than the view distance. The fog of the cube clears with the height, and from there the ground was gone.
	 */
	public static float searchDistance(float distance) {
		if (!active() || SeamClient.layout != layout) {
			return distance;
		}
		float fog = RenderSystem.getShaderFogEnd() + 0.5F;
		float reach = fog > renderDistance * 16.0F + 0.5F ? Math.max(distance, Math.min(fog, farthest)) : distance;
		// The shadow camera looks from the sun, so the cylinder about the player camera does not bound what casts a shadow.
		searchDistance = working >= 0 && !(SeamClient.IRIS && IrisLink.shadowsActive()) ? reach : 0.0F;
		return reach;
	}

	/**
	 * True when section {@code x y z} of the folded face lies outside the cylinder that Sodium draws about the camera in
	 * the camera face. The test is the one of Sodium's occlusion culler, on the offset turned into the camera frame: high
	 * above the ground, the ground of the camera face is past the cylinder while the ground of the next face, which lies
	 * to the side, is not.
	 */
	public static boolean outsideCameraCylinder(int x, int y, int z) {
		if (working < 0 || searchDistance <= 0.0F) {
			return false;
		}
		Vector3d p = position[working];
		int[] m = motion[working];
		double dx = nearestOffset(x, p.x), dy = nearestOffset(y, p.y), dz = nearestOffset(z, p.z);
		double ex = m[0] * dx + m[1] * dy + m[2] * dz;
		double ey = m[3] * dx + m[4] * dy + m[5] * dz;
		double ez = m[6] * dx + m[7] * dy + m[8] * dz;
		return ex * ex + ez * ez >= searchDistance * searchDistance || Math.abs(ey) >= searchDistance;
	}

	/** Like Sodium, from the camera to the nearest point of the section grown by one block on each side. */
	private static double nearestOffset(int section, double camera) {
		double low = (section << 4) - 1 - camera, high = (section << 4) + 17 - camera;
		return low > 0.0 ? low : high < 0.0 ? high : 0.0;
	}

	/** Runs the frame of Sodium for every face but the primary one, from the position that the camera has there. */
	public static void drive(Camera camera, Viewport viewport, boolean spectator, boolean immediately, boolean turned, int maxUpdates) {
		for (int f = 0; f < FACES; f++) {
			drawn[f] = false;
			RenderSectionManager manager = managers[f];
			if (layout == null || manager == null || f == primary) {
				continue;
			}
			int[] m = layout.motion(f, primary);
			Vec3 at = camera.getPosition();
			if (m[4] == -1 && !SeamClient.seesOpposite(layout, at, renderDistance * 16.0) || SeamClient.faceHidden(layout, at, f)) {
				// The view can turn while the face is away, and its lists would come back as they were.
				manager.markGraphDirty();
				continue;
			}
			Vector3d p = foldedCamera(m, at);
			double reach = renderDistance * 16.0;
			if (p.x < layout.minX(f) - reach || p.x > layout.maxX(f) + reach || Math.abs(p.z) > layout.halfZ(f) + reach) {
				manager.markGraphDirty();
				continue;
			}
			working = f;
			Viewport folded = new Viewport(new FoldedFrustum(((ViewportAccessor) (Object) viewport).cubism$frustum(), m), p);
			Vector3d last = position[f];
			boolean moved = !p.equals(last);
			if (moved || turned || motion[f] != m) {
				manager.markGraphDirty();
			}
			position[f] = p;
			motion[f] = m;

			manager.prepareFrame(p);
			if (moved && last != null) {
				manager.processGFNIMovement(new CameraMovement(last, p));
			}
			for (int i = 0; i < maxUpdates; i++) {
				if (manager.needsUpdate()) {
					manager.update(camera, folded, spectator);
				}
				manager.cleanupAndFlip();
				manager.updateChunks(immediately);
				manager.uploadChunks();
				if (!manager.needsUpdate()) {
					break;
				}
			}
			manager.finalizeRenderLists(folded);
			manager.tickVisibleRenders();
			drawn[f] = true;
		}
		working = -1;
	}

	private static ChunkRenderMatrices folded(ChunkRenderMatrices matrices, int[] m) {
		Matrix4f turn = new Matrix4f(m[0], m[3], m[6], 0, m[1], m[4], m[7], 0, m[2], m[5], m[8], 0, 0, 0, 0, 1);
		return new ChunkRenderMatrices(matrices.projection(), new Matrix4f(matrices.modelView()).mul(turn));
	}

	public static void draw(RenderType layer, ChunkRenderMatrices matrices) {
		// Vanilla fog is a cylinder in the axes of the section, which lies on its side on a turned face. A sphere does not.
		FogShape shape = RenderSystem.getShaderFogShape();
		RenderSystem.setShaderFogShape(FogShape.SPHERE);
		for (int f : layer == RenderType.translucent() ? farthestFirst() : ALL_FACES) {
			if (!drawn[f]) {
				continue;
			}
			working = f;
			ChunkRenderMatrices turned = folded(matrices, motion[f]);
			Vector3d p = position[f];
			if (SeamClient.IRIS) {
				IrisFaceUniforms.beginFace(motion[f]);
			}
			if (layer == RenderType.solid()) {
				managers[f].renderLayer(turned, DefaultTerrainRenderPasses.SOLID, p.x, p.y, p.z);
				managers[f].renderLayer(turned, DefaultTerrainRenderPasses.CUTOUT, p.x, p.y, p.z);
			} else if (layer == RenderType.translucent()) {
				managers[f].renderLayer(turned, DefaultTerrainRenderPasses.TRANSLUCENT, p.x, p.y, p.z);
			}
		}
		working = -1;
		if (SeamClient.IRIS) {
			IrisFaceUniforms.endFaces();
		}
		RenderSystem.setShaderFogShape(shape);
	}

	private static final int[] ALL_FACES = java.util.stream.IntStream.range(0, FACES).toArray();

	/**
	 * The drawn faces, the face farthest from the camera first. Water writes depth, so water drawn first hides the water
	 * of a farther face behind it.
	 */
	private static int[] farthestFirst() {
		double[] distance = new double[FACES];
		for (int f = 0; f < FACES; f++) {
			if (drawn[f] && layout != null && f != SeamLayout.SPACE) {
				Vector3d p = position[f];
				distance[f] = Vector3d.length(p.x - layout.offsetX(f), p.y - layout.centerY - layout.radius, p.z);
			}
		}
		int[] order = new int[FACES];
		for (int f = 0; f < FACES; f++) {
			int i = f;
			for (; i > 0 && distance[order[i - 1]] < distance[f]; i--) {
				order[i] = order[i - 1];
			}
			order[i] = f;
		}
		return order;
	}

	/** For the scripted client run: the sections in view and all sections of each face. */
	public static String describe() {
		StringBuilder text = new StringBuilder("sodium primary " + primary);
		for (int f = 0; f < FACES; f++) {
			if (managers[f] != null) {
				text.append(' ').append(f).append('=').append(f == primary || drawn[f] ? managers[f].getVisibleChunkCount() : 0).append('/').append(managers[f].getTotalSections());
			}
		}
		return text.toString();
	}
}
