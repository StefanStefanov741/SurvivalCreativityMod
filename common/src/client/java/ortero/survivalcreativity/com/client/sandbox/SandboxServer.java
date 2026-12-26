package ortero.survivalcreativity.com.client.sandbox;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.CrashReport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.util.Util;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.level.Level;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.PlatformHelper;
import ortero.survivalcreativity.com.client.mixin.sandbox.MinecraftServerAccessor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.resources.ResourceKey;

/**
 * A complete, private singleplayer server running next to whatever the player is really
 * connected to. All gameplay in a sandbox — entities, redstone, fluids, commands — is the
 * ordinary game talking to this server.
 *
 * <p>Nothing is ever kept: its folder is temporary and deleted afterwards. It runs its own
 * main loop instead of the vanilla one, because mod loaders announce "the server is
 * starting/stopping" from there, and mods would then mistake this server for the real one.
 * The few mods that need to hear of it anyway are told by {@link OtherMods}.
 */
public final class SandboxServer extends IntegratedServer {
	private static final long MILLIS = 1_000_000L;
	private static final long CLOSE_TIMEOUT_NANOS = 20_000L * MILLIS;
	private static final long MAX_BEHIND_NANOS = 2_000L * MILLIS;

	private final SandboxWorld world;
	private final SandboxStorage.Folder folder;
	private volatile boolean closing;
	private volatile boolean failed;
	private volatile @Nullable Runnable rescue;
	private volatile @Nullable Component turnedAway;

	SandboxServer(
		Thread thread,
		Minecraft client,
		SandboxStorage.Folder folder,
		PackRepository packRepository,
		WorldStem stem,
		SandboxWorld world
	) {
		super(thread, client, folder.access(), packRepository, stem, Optional.empty(), client.services(), QuietLoadListener.INSTANCE);
		this.world = world;
		this.folder = folder;
		setPlayerList(new SandboxPlayerList(this, registries(), playerDataStorage, world));
	}

	/** Runs on the server thread if the server hits a fatal error, while the world is still readable. */
	public void setRescue(@Nullable Runnable rescue) {
		this.rescue = rescue;
	}

	public boolean hasFailed() {
		return failed;
	}

	/** The server sent the player away while it was running, usually because another mod said so. */
	public void onPlayerTurnedAway(Component reason) {
		if (!closing && turnedAway == null) {
			turnedAway = reason;
			SurvivalCreativityMod.LOGGER.error("The private world \"{}\" sent the player away: {}", world.name(), reason.getString());
		}
	}

	/** What the server said when it sent the player away, if it did. */
	public @Nullable Component turnedAway() {
		return turnedAway;
	}

	/** Something was built (or appeared) at {@code pos}; of interest if that is in a private world. */
	public static void onChanged(Level level, BlockPos pos) {
		if (level instanceof ServerLevel serverLevel && serverLevel.getServer() instanceof SandboxServer server) {
			server.world.onChanged(serverLevel, pos);
		}
	}

	/** The world is being thrown away; nothing needs saving any more. */
	public boolean isClosing() {
		return closing;
	}

	public @Nullable ServerPlayer owner() {
		return getPlayerList().getPlayers().isEmpty() ? null : getPlayerList().getPlayers().getFirst();
	}

	/**
	 * Runs {@code action} on the server thread and waits for its result. Returns null if the
	 * server has died in the meantime rather than waiting forever.
	 */
	public <T> @Nullable T call(Supplier<T> action) {
		if (isSameThread()) {
			return action.get();
		}
		if (isShutdown()) {
			return null;
		}
		CompletableFuture<T> future = submit(action);
		while (true) {
			try {
				return future.get(50L, TimeUnit.MILLISECONDS);
			} catch (TimeoutException e) {
				if (isShutdown() && !future.isDone()) {
					return null;
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			} catch (java.util.concurrent.ExecutionException e) {
				SurvivalCreativityMod.LOGGER.error("Private world task failed", e.getCause());
				return null;
			}
		}
	}

	@Override
	public void executeBlocking(Runnable runnable) {
		call(() -> {
			runnable.run();
			return Boolean.TRUE;
		});
	}

	// —— Lifecycle ——

	@Override
	protected boolean initServer() {
		SurvivalCreativityMod.LOGGER.info("Opening private world \"{}\"", world.name());
		setUsesAuthentication(false);
		setMotd(world.name());
		loadLevel();
		ServerLevel level = overworld();
		world.prepare(this, level);
		return true;
	}

	@Override
	protected void runServer() {
		MinecraftServerAccessor self = (MinecraftServerAccessor) (MinecraftServer) this;
		PlatformHelper.INSTANCE.onSandboxServerStarting(this);
		OtherMods.serverStarting(this);
		try {
			if (!initServer()) {
				throw new IllegalStateException("Failed to open the private world");
			}
			self.survivalcreativity$setNextTickTime(Util.getNanos());
			while (isRunning()) {
				long tickNanos;
				boolean sprinting = !isPaused() && tickRateManager().isSprinting() && tickRateManager().checkShouldSprintThisTick();
				if (sprinting) {
					tickNanos = 0L;
					self.survivalcreativity$setNextTickTime(Util.getNanos());
				} else {
					tickNanos = tickRateManager().nanosecondsPerTick();
					long now = Util.getNanos();
					if (now - self.survivalcreativity$getNextTickTime() > MAX_BEHIND_NANOS) {
						// Fell behind (a hitch, a huge explosion): carry on from here, don't fast-forward.
						self.survivalcreativity$setNextTickTime(now);
					}
				}
				long next = self.survivalcreativity$getNextTickTime() + tickNanos;
				self.survivalcreativity$setNextTickTime(next);
				try (Profiler.Scope ignored = Profiler.use(InactiveProfiler.INSTANCE)) {
					processPacketsAndTick(sprinting);
					self.survivalcreativity$setMayHaveDelayedTasks(true);
					self.survivalcreativity$setDelayedTasksMaxNextTickTime(Math.max(Util.getNanos() + tickNanos, next));
					waitUntilNextTick();
					if (sprinting) {
						tickRateManager().endTickWork();
					}
				}
				self.survivalcreativity$setReady(true);
			}
		} catch (Throwable t) {
			SurvivalCreativityMod.LOGGER.error("The private world \"{}\" stopped because of an error", world.name(), t);
			Runnable action = rescue;
			if (action != null) {
				try {
					action.run();
				} catch (Throwable t2) {
					SurvivalCreativityMod.LOGGER.error("Could not read the private world after the error", t2);
				}
			}
			failed = true;
		} finally {
			closing = true;
			self.survivalcreativity$setRunning(false);
			self.survivalcreativity$setStopped(true);
			try {
				stopServer();
			} catch (Throwable t) {
				SurvivalCreativityMod.LOGGER.error("Error while closing the private world", t);
			} finally {
				folder.delete();
				PlatformHelper.INSTANCE.onSandboxServerStopped(this);
				SurvivalCreativityMod.LOGGER.info("Closed private world \"{}\"", world.name());
			}
		}
	}

	/** Like the vanilla shutdown, minus every step that writes the world to disk. */
	@Override
	public void stopServer() {
		MinecraftServerAccessor self = (MinecraftServerAccessor) (MinecraftServer) this;
		self.survivalcreativity$getPacketProcessor().close();
		getConnection().stop();
		getPlayerList().removeAllForShutdown();

		long deadline = Util.getNanos() + CLOSE_TIMEOUT_NANOS;
		while (Util.getNanos() < deadline && hasChunkWork()) {
			self.survivalcreativity$setNextTickTime(Util.getNanos() + MILLIS);
			for (ServerLevel level : getAllLevels()) {
				level.getChunkSource().deactivateTicketsOnClosing();
				level.getChunkSource().tick(() -> true, false);
			}
			waitUntilNextTick();
		}
		for (ServerLevel level : getAllLevels()) {
			try {
				level.close();
			} catch (IOException e) {
				SurvivalCreativityMod.LOGGER.warn("Could not close private world level cleanly", e);
			}
		}
		// The datapack resources are shared (with the real server or our cache), so they stay open.
		folder.close();
	}

	private boolean hasChunkWork() {
		for (ServerLevel level : getAllLevels()) {
			if (level.getChunkSource().chunkMap.hasWork()) {
				return true;
			}
		}
		return false;
	}

	/** Never waits: the server thread winds down in the background while the player plays on. */
	@Override
	public void halt(boolean wait) {
		closing = true;
		((MinecraftServerAccessor) (MinecraftServer) this).survivalcreativity$setRunning(false);
	}

	// —— Nothing is saved, published or allowed to crash the game ——

	@Override
	public boolean saveEverything(boolean silent, boolean flush, boolean force) {
		return true;
	}

	@Override
	public boolean saveAllChunks(boolean silent, boolean flush, boolean force) {
		return true;
	}

	@Override
	public boolean publishServer(MinecraftServer.MultiplayerScope scope, int port) {
		return false;
	}

	/** Datapacks are shared with the real world (or kept for next time), so /reload is a no-op here. */
	@Override
	public CompletableFuture<Void> reloadResources(Collection<String> packs) {
		return CompletableFuture.completedFuture(null);
	}

	@Override
	protected void onServerCrash(CrashReport report) {
	}

	@Override
	public Path getServerDirectory() {
		return folder.path();
	}

	/** Loading progress of the private world isn't worth a log line per second. */
	private enum QuietLoadListener implements LevelLoadListener {
		INSTANCE;

		@Override
		public void start(Stage stage, int totalChunks) {
		}

		@Override
		public void update(Stage stage, int currentChunks, int totalChunks) {
		}

		@Override
		public void finish(Stage stage) {
		}

		@Override
		public void updateFocus(ResourceKey<Level> dimension, ChunkPos pos) {
		}
	}
}
