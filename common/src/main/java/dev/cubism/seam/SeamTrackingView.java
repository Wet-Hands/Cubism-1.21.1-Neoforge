package dev.cubism.seam;

import dev.cubism.CubismMod;
import dev.cubism.cube.SeamLayout;
import dev.cubism.mixin.tracking.ChunkMapAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The vanilla square of chunks around a player, plus the chunks of neighbor faces that the player sees across seams.
 * {@code nearSeamChunks} are the seam chunks closest to the player. They load without waiting for the square, as the
 * ground across a seam is next to the player. The rest of the seam chunks load outward with the square.
 * {@code simulatedSeamChunks} are the seam chunks within simulation distance, where entities and blocks tick.
 * The square counts only the chunks of the face region of the player, given in chunk coordinates with exclusive
 * maximums. A large view distance makes the square reach into the regions next to it in storage, which can be the
 * opposite face, and the chunks there are not across a seam from the player.
 */
public record SeamTrackingView(
	ChunkTrackingView.Positioned base, int regionMinX, int regionMaxX, int regionMinZ, int regionMaxZ, LongSet seamChunks, LongSet nearSeamChunks, LongSet simulatedSeamChunks
) implements ChunkTrackingView {
	public static final int REFRESH_TICKS = 20;
	private static final int SEAM_HOLD_CHUNKS = 4;
	// Only the ground just across a seam skips the queue of the square. More of it held back the chunks under the player,
	// as a chunk is sent only when its neighbors are generated too.
	private static final int SEAM_NEAR_CHUNKS = 2;
	// Light reaches 15 blocks from a seam, and half a chunk is 8.
	private static final int LIGHT_REACH = 24;

	/** The view of a player at its position now. {@code previous} is the view that it had, which keeps some of its chunks. */
	public static SeamTrackingView around(SeamLayout layout, ServerPlayer player, int viewDistance, @Nullable ChunkTrackingView previous) {
		// Vanilla counts the distance from the chunk of the player, which reaches about one chunk further than the
		// distance from the player itself. Without the extra chunk, the far ring of a face showed only while the player
		// stood on that face.
		int seamDistance = viewDistance + 1;
		LongOpenHashSet seamChunks = new LongOpenHashSet();
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), seamDistance, seamChunks);
		if (previous instanceof SeamTrackingView) {
			// A chunk that just left the distance stays for a few chunks of walking, so that moving along an edge does
			// not drop and send the chunks at the border of the distance again and again. The square of the face that
			// the player just left stays too, so that a crossing does not drop it and send it again as seam chunks.
			LongOpenHashSet loose = new LongOpenHashSet();
			layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), seamDistance + SEAM_HOLD_CHUNKS, loose);
			previous.forEach(pos -> {
				if (loose.contains(pos.toLong())) {
					seamChunks.add(pos.toLong());
				}
			});
		}
		LongOpenHashSet nearSeamChunks = new LongOpenHashSet();
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), Math.min(viewDistance, SEAM_NEAR_CHUNKS), nearSeamChunks);
		LongOpenHashSet simulatedSeamChunks = new LongOpenHashSet();
		int simulationDistance = Math.min(viewDistance, player.server.getPlayerList().getSimulationDistance());
		layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), simulationDistance, simulatedSeamChunks);
		int region = layout.regionAt(player.getBlockX(), player.getBlockZ());
		int stored = region < 0 ? layout.faceIndexAt(player.getBlockX()) : region;
		int half = layout.halfZ(stored);
		return new SeamTrackingView(
			new ChunkTrackingView.Positioned(player.chunkPosition(), viewDistance),
			SectionPos.blockToSectionCoord(layout.minX(stored)), SectionPos.blockToSectionCoord(layout.maxX(stored)),
			SectionPos.blockToSectionCoord(-half), SectionPos.blockToSectionCoord(half),
			seamChunks, nearSeamChunks, simulatedSeamChunks
		);
	}

	/**
	 * Radius 1 gives the chunk the block-ticking level. ChunkMap sends a chunk to players only when it reaches that
	 * level. Entities tick only at the entity-ticking level, which needs radius 2.
	 */
	public void addTickets(ServerLevel level, ServerPlayer player) {
		for (long chunk : this.nearSeamChunks) {
			level.getChunkSource().addRegionTicket(CubismMod.SEAM_TICKET, new ChunkPos(chunk), 1, new ChunkPos(chunk));
		}
		LongSet reached = this.seamChunks;
		int loaded = this.loadedRings(level);
		SeamLayout layout = SeamLayout.of(level);
		if (loaded < this.base.viewDistance() && layout != null) {
			reached = new LongOpenHashSet();
			layout.collectNeighborChunks(player.getBlockX(), player.getBlockY(), player.getBlockZ(), loaded + 1, reached);
		}
		for (long chunk : this.seamChunks) {
			if (reached.contains(chunk)) {
				level.getChunkSource().addRegionTicket(CubismMod.SEAM_TICKET, new ChunkPos(chunk), 1, new ChunkPos(chunk));
			}
		}
		for (long chunk : this.simulatedSeamChunks) {
			if (reached.contains(chunk)) {
				level.getChunkSource().addRegionTicket(CubismMod.SEAM_SIMULATION_TICKET, new ChunkPos(chunk), 2, new ChunkPos(chunk));
			}
		}
	}

	/**
	 * Vanilla gives the square its tickets a few chunks at a time, nearest first. A seam ticket skips that queue, so
	 * seam chunks that were not generated yet held the square back: after a join the player saw nothing of the ground
	 * around them for 15 s. The seam chunks get tickets out to one chunk past the rings of the square that are loaded,
	 * so the two load outward together. A tenth of a ring may stay behind, so that a chunk that does not load does not
	 * hold the seam chunks back.
	 *
	 * @return the distance in chunks out to which the rings of the square are loaded, or -1 if the center is not
	 */
	private int loadedRings(ServerLevel level) {
		Long2ObjectLinkedOpenHashMap<ChunkHolder> visible = ((ChunkMapAccessor) level.getChunkSource().chunkMap).cubism$visibleChunkMap();
		int distance = this.base.viewDistance();
		ChunkPos center = this.base.center();
		int[] total = new int[distance + 1];
		int[] full = new int[distance + 1];
		this.base.forEach(pos -> {
			int ring = Math.max(Math.abs(pos.x - center.x), Math.abs(pos.z - center.z));
			if (ring <= distance && this.inBase(pos.x, pos.z, true)) {
				total[ring]++;
				ChunkHolder holder = visible.get(pos.toLong());
				if (holder != null && holder.getLatestChunk() != null && holder.getLatestChunk().getPersistedStatus() == ChunkStatus.FULL) {
					full[ring]++;
				}
			}
		});
		for (int ring = 0; ring <= distance; ring++) {
			if (full[ring] * 10 < total[ring] * 9) {
				return ring - 1;
			}
		}
		return distance;
	}

	public static void refreshTickets(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (player.getChunkTrackingView() instanceof SeamTrackingView view) {
				view.addTickets(level, player);
			}
		}
	}

	@Override
	public boolean contains(int chunkX, int chunkZ, boolean includeNeighbors) {
		return this.inBase(chunkX, chunkZ, includeNeighbors) || this.seamChunks.contains(ChunkPos.asLong(chunkX, chunkZ));
	}

	private boolean inBase(int chunkX, int chunkZ, boolean includeNeighbors) {
		return chunkX >= this.regionMinX && chunkX < this.regionMaxX && chunkZ >= this.regionMinZ && chunkZ < this.regionMaxZ
			&& this.base.contains(chunkX, chunkZ, includeNeighbors);
	}

	@Override
	public void forEach(Consumer<ChunkPos> consumer) {
		this.base.forEach(pos -> {
			if (this.inBase(pos.x, pos.z, true)) {
				consumer.accept(pos);
			}
		});
		for (long chunk : this.seamChunks) {
			ChunkPos pos = new ChunkPos(chunk);
			if (!this.inBase(pos.x, pos.z, true)) {
				consumer.accept(pos);
			}
		}
	}

	/** True for a chunk so near an edge that light of another face gets into it. */
	public static boolean lightCrosses(@Nullable SeamLayout layout, int chunkX, int chunkZ) {
		int x = SectionPos.sectionToBlockCoord(chunkX, 8);
		int z = SectionPos.sectionToBlockCoord(chunkZ, 8);
		return layout != null && layout.inRegion(x, z) && layout.nearEdge(x, z, LIGHT_REACH);
	}

	/** Calls {@code onEnter} and {@code onLeave} for the chunks that are in only one of the two views. */
	public static void difference(ChunkTrackingView from, ChunkTrackingView to, Consumer<ChunkPos> onEnter, Consumer<ChunkPos> onLeave) {
		from.forEach(pos -> {
			if (!to.contains(pos)) {
				onLeave.accept(pos);
			}
		});
		to.forEach(pos -> {
			if (!from.contains(pos)) {
				onEnter.accept(pos);
			}
		});
	}
}
