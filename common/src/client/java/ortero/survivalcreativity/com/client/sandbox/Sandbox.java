package ortero.survivalcreativity.com.client.sandbox;

import java.io.IOException;
import java.net.SocketAddress;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Registry;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ServerConnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import ortero.survivalcreativity.com.SurvivalCreativityMod;
import ortero.survivalcreativity.com.client.gui.PreparingWorldScreen;
import ortero.survivalcreativity.com.client.mixin.sandbox.BossHealthOverlayAccessor;
import ortero.survivalcreativity.com.client.mixin.sandbox.ClientCommonPacketListenerAccessor;
import ortero.survivalcreativity.com.client.mixin.sandbox.OptionsAccessor;

/**
 * Plays in a private world while staying connected to the real one.
 *
 * <p>A {@link SandboxServer} runs on this computer and the game joins it like any
 * singleplayer world, so everything in it works the way the game always does. The real
 * connection stays open next to it: its packets keep being handled and its world keeps
 * ticking in the background, with the player's body standing where they left it. Coming back
 * simply puts the real world on screen again.
 *
 * <p>The game only has one set of "current world / player / connection" fields. There are two
 * sets of values here ({@link ClientContext}), and each piece of work — a packet, a tick —
 * runs with the set it belongs to installed. The set on screen is the <em>foreground</em>;
 * while the other one is installed, sounds, particles, screens and renderer updates are held
 * back (see {@link #isBackground()}), since they'd show up in the wrong world.
 *
 * <p>Everything here happens on the render thread unless noted otherwise.
 */
public final class Sandbox {
	public static final Sandbox INSTANCE = new Sandbox();

	private static final long CONNECT_TIMEOUT_MS = 60_000L;

	private enum State {
		IDLE,
		/** Loading datapacks or waiting for the private server to open its world. */
		PREPARING,
		/** Joining the private server; the real world is still on screen. */
		CONNECTING,
		/** In the private world. */
		ACTIVE
	}

	/** Why a private world is closing. */
	public enum EndReason {
		/** The feature that opened it asked for it. */
		LEFT,
		/** Leaving the real server or world altogether. */
		DISCONNECT,
		/** The real server is moving the player (respawn, other dimension, other server). */
		WORLD_CHANGE,
		/** The player's body died in the real world. */
		DEATH,
		/** The private server stopped working. */
		FAILED
	}

	/** The feature that opened the private world. */
	public interface Owner {
		/** The player has arrived and the world is visible. */
		void onEntered(Minecraft client, SandboxServer server);

		/**
		 * The world is about to close; last chance to read it. Not called if it never opened.
		 * After {@link EndReason#FAILED} the server may already be gone.
		 */
		default void onLeaving(Minecraft client, SandboxServer server, EndReason reason) {
		}

		/** Back in the real world (or never left it: {@code entered} is false then). */
		void onEnded(Minecraft client, EndReason reason, boolean entered);
	}

	private volatile State state = State.IDLE;
	/** Whether the private world is the one on screen. */
	private volatile boolean foregroundSandbox;
	/** Whether the private world's values are the ones installed right now. */
	private volatile boolean currentSandbox;
	/** Read from the real integrated server's thread. */
	private volatile boolean freezeRealServer;
	/** Changes whenever the foreground does, so unwinding code knows not to restore anything. */
	private int epoch;
	private boolean ending;

	private ClientContext real = ClientContext.empty();
	private ClientContext sandbox = ClientContext.empty();

	private @Nullable SandboxWorld world;
	private @Nullable Owner owner;
	private @Nullable SandboxServer server;
	private SandboxStorage.@Nullable Folder folder;
	private @Nullable CompletableFuture<SandboxResources> loading;
	private volatile @Nullable Connection connection;
	private volatile @Nullable Connection previousConnection;
	private boolean connectionLost;
	private boolean entered;
	private long deadline;

	/** Datapacks loaded for this connection (or still loading), kept for the next session. */
	private @Nullable CompletableFuture<SandboxResources> cachedResources;
	private @Nullable FeatureFlagSet cachedFeatures;
	/** Set while a private world's own tags and item components are in effect. */
	private @Nullable StaticRegistryState realStaticState;

	private int realRenderDistance;
	private final Set<UUID> sandboxBossBars = new HashSet<>();

	private Sandbox() {
	}

	// —— State ——

	/** A private world is open or being opened. */
	public boolean isRunning() {
		return state != State.IDLE;
	}

	/** The player is in the private world. */
	public boolean isInside() {
		return foregroundSandbox;
	}

	/** Inside, with a singleplayer world waiting outside (nobody else could notice us). */
	public boolean isRealWorldFrozen() {
		return freezeRealServer;
	}

	/** The player's body in the real world, if it stands there with that world going on around it. */
	private @Nullable LocalPlayer bodyLeftBehind() {
		if (!foregroundSandbox || freezeRealServer) {
			return null;
		}
		return currentSandbox ? real.player() : Minecraft.getInstance().player;
	}

	public boolean isBodyLeftBehind(LocalPlayer player) {
		return Minecraft.getInstance().isSameThread() && player == bodyLeftBehind();
	}

	/**
	 * The player's body in the real world if it can come to harm while they're in the private one:
	 * its health is the one that matters, and is shown instead of the private world's.
	 */
	public @Nullable LocalPlayer bodyAtRisk() {
		return freezeRealServer ? null : realCondition();
	}

	/**
	 * The player's body in the real world while they're in the private one, if its health and
	 * hunger mean something (not in creative or spectator mode). The HUD shows its condition in
	 * place of the private world's, also while the real world is paused.
	 */
	public @Nullable LocalPlayer realCondition() {
		if (!foregroundSandbox) {
			return null;
		}
		LocalPlayer body = currentSandbox ? real.player() : Minecraft.getInstance().player;
		MultiPlayerGameMode gameMode = currentSandbox ? real.gameMode() : Minecraft.getInstance().gameMode;
		return body != null && gameMode != null && gameMode.getPlayerMode().isSurvival() ? body : null;
	}

	/** For loading screens: what opening the private world means for the real one. Null when not opening one. */
	public @Nullable Component reassurance() {
		if (state == State.IDLE || ending) {
			return null;
		}
		return Component.translatable(standsStillMeanwhile(inReal(Minecraft.getInstance()::getSingleplayerServer))
			? "screen.survivalcreativitymod.private_world_paused"
			: "screen.survivalcreativitymod.private_world_connected");
	}

	/** Only a singleplayer world nobody else is in can be paused. */
	private static boolean standsStillMeanwhile(@Nullable IntegratedServer realServer) {
		return realServer != null && !realServer.isPublished();
	}

	public @Nullable SandboxServer server() {
		return server;
	}

	/** True while code of the world that isn't on screen runs. Such code must not reach the player. */
	public boolean isBackground() {
		return state != State.IDLE && currentSandbox != foregroundSandbox && Minecraft.getInstance().isSameThread();
	}

	/** Whether the code running right now belongs to the private world. */
	public boolean isSandboxContext() {
		return currentSandbox;
	}

	/** Any thread: whether {@code listener} talks to a private server (also one just closed). */
	public boolean owns(@Nullable PacketListener listener) {
		return listener instanceof ClientCommonPacketListenerAccessor accessor && owns(accessor.survivalcreativity$getConnection());
	}

	public boolean owns(@Nullable Connection candidate) {
		return candidate != null && (candidate == connection || candidate == previousConnection);
	}

	/** Any thread: the real singleplayer world stands still while the player is away from it. */
	public boolean shouldFreeze(IntegratedServer candidate) {
		return freezeRealServer && !(candidate instanceof SandboxServer);
	}

	// —— Contexts ——

	/** Runs {@code action} as part of the real world: its level, player and connection are current. */
	public <T> T inReal(Supplier<T> action) {
		return inContext(false, action);
	}

	public void runInReal(Runnable action) {
		inContext(false, () -> {
			action.run();
			return null;
		});
	}

	private void inSandbox(Runnable action) {
		inContext(true, () -> {
			action.run();
			return null;
		});
	}

	/** Runs {@code action} as part of whichever world is on screen. */
	public void inForeground(Runnable action) {
		inContext(foregroundSandbox, () -> {
			action.run();
			return null;
		});
	}

	private <T> T inContext(boolean toSandbox, Supplier<T> action) {
		Minecraft client = Minecraft.getInstance();
		if (state == State.IDLE || currentSandbox == toSandbox || !client.isSameThread()) {
			return action.get();
		}
		int startEpoch = epoch;
		install(client, toSandbox);
		try {
			return action.get();
		} finally {
			// If the world on screen changed meanwhile, the right values are already in place.
			if (epoch == startEpoch) {
				install(client, !toSandbox);
			}
		}
	}

	private void install(Minecraft client, boolean toSandbox) {
		if (currentSandbox == toSandbox) {
			return;
		}
		(currentSandbox ? sandbox : real).capture(client);
		(toSandbox ? sandbox : real).install(client);
		currentSandbox = toSandbox;
	}

	// —— Opening ——

	/**
	 * Starts opening {@code world}. The player stays where they are until it's ready; the
	 * outcome is reported to {@code owner}.
	 */
	public boolean open(Minecraft client, SandboxWorld world, Owner owner, Component screenTitle) {
		ClientPacketListener connection = client.getConnection();
		if (state != State.IDLE || client.level == null || client.player == null || connection == null) {
			return false;
		}
		try {
			folder = SandboxStorage.create(client);
		} catch (IOException | RuntimeException e) {
			SurvivalCreativityMod.LOGGER.error("Could not create a folder for the private world", e);
			return false;
		}
		this.world = world;
		this.owner = owner;
		this.deadline = Util.getMillis() + CONNECT_TIMEOUT_MS;
		this.connectionLost = false;
		this.entered = false;
		this.state = State.PREPARING;
		client.gui.setScreen(new PreparingWorldScreen(screenTitle, () -> end(client, EndReason.LEFT)));

		IntegratedServer realServer = client.getSingleplayerServer();
		SandboxResources borrowed = realServer != null ? SandboxResources.borrow(realServer) : null;
		if (borrowed != null) {
			loading = CompletableFuture.completedFuture(borrowed);
		} else {
			if (cachedResources == null || cachedResources.isCompletedExceptionally()
				|| !connection.enabledFeatures().equals(cachedFeatures)) {
				clearCache();
				cachedFeatures = connection.enabledFeatures();
				cachedResources = SandboxResources.load(client, folder, cachedFeatures);
			}
			loading = cachedResources;
		}
		return true;
	}

	/** Called at the start of every client tick, even while the game is paused. */
	public void tick(Minecraft client) {
		switch (state) {
			case IDLE -> {
			}
			case PREPARING -> tickPreparing(client);
			case CONNECTING -> tickConnecting(client);
			case ACTIVE -> tickActive(client);
		}
	}

	private void tickPreparing(Minecraft client) {
		if (server == null) {
			CompletableFuture<SandboxResources> future = loading;
			if (future == null || !future.isDone()) {
				return;
			}
			try {
				start(client, future.join());
			} catch (RuntimeException e) {
				SurvivalCreativityMod.LOGGER.error("Could not start the private world", e);
				end(client, EndReason.FAILED);
			}
			return;
		}
		if (server.hasFailed() || server.isShutdown() || Util.getMillis() > deadline) {
			end(client, EndReason.FAILED);
			return;
		}
		if (server.isReady()) {
			connect(client, server);
		}
	}

	private void start(Minecraft client, SandboxResources resources) {
		SandboxWorld world = this.world;
		SandboxStorage.Folder folder = this.folder;
		if (world == null || folder == null) {
			throw new IllegalStateException("No private world requested");
		}
		if (resources.replacesStaticState()) {
			realStaticState = SandboxResources.captureReal(client);
			resources.applyStaticState();
		}
		WorldStem stem = resources.createStem(world);
		PackRepository packs = SandboxResources.packRepository(folder);
		server = MinecraftServer.spin(thread -> new SandboxServer(thread, client, folder, packs, stem, world));
	}

	private void connect(Minecraft client, SandboxServer server) {
		SocketAddress address = server.getConnection().startMemoryChannel();
		Connection connection = Connection.connectToLocalServer(address);
		this.connection = connection;
		sandbox = ClientContext.connecting(client, server, connection);
		state = State.CONNECTING;
		inSandbox(() -> {
			connection.initiateServerboundPlayConnection(
				ServerConnectionDetails.local(address),
				new ClientHandshakePacketListenerImpl(
					connection, client, null, null, false, null, status -> {
					}, new LevelLoadTracker(0L), null));
			connection.send(new ServerboundHelloPacket(client.getUser().getName(), client.getUser().getProfileId()));
		});
	}

	private void tickConnecting(Minecraft client) {
		Connection connection = this.connection;
		if (connection != null) {
			inSandbox(connection::tick);
		}
		if (state != State.CONNECTING) {
			return;
		}
		if (connectionLost || server == null || server.hasFailed() || Util.getMillis() > deadline) {
			SurvivalCreativityMod.LOGGER.error("Could not join the private world");
			end(client, EndReason.FAILED);
		}
	}

	/**
	 * The private server let us in and is about to hand over its world: from here on, that's
	 * what the player sees. Called with the private world's values installed.
	 */
	public void onSandboxLogin(Minecraft client) {
		if (state != State.CONNECTING || !currentSandbox) {
			return;
		}
		runInReal(() -> {
			LocalPlayer realPlayer = client.player;
			if (client.gameMode != null) {
				if (client.gameMode.isDestroying()) {
					client.gameMode.stopDestroyBlock();
				}
				if (realPlayer != null && realPlayer.isUsingItem()) {
					client.gameMode.releaseUsingItem(realPlayer);
				}
			}
			if (realPlayer != null) {
				if (realPlayer.hasContainerOpen()) {
					realPlayer.closeContainer();
				}
				// Nobody is steering the body any more.
				realPlayer.input = new ClientInput();
			}
		});
		realRenderDistance = ((OptionsAccessor) client.options).survivalcreativity$getServerRenderDistance();
		freezeRealServer = standsStillMeanwhile(inReal(client::getSingleplayerServer));
		client.getMapTextureManager().resetData();
		foregroundSandbox = true;
		state = State.ACTIVE;
		epoch++;
	}

	// —— While inside ——

	private void tickActive(Minecraft client) {
		SandboxServer server = this.server;
		if (server == null || server.hasFailed() || connectionLost) {
			end(client, EndReason.FAILED);
			return;
		}
		if (!freezeRealServer) {
			runInReal(() -> tickRealWorld(client));
			if (state != State.ACTIVE) {
				return;
			}
		}
		if (!entered && client.player != null && client.level != null
			&& client.player.connection.hasClientLoaded()
			&& !(client.gui.screen() instanceof LevelLoadingScreen)) {
			entered = true;
			if (owner != null) {
				owner.onEntered(client, server);
			}
		}
	}

	/**
	 * What {@link Minecraft#tick} does for a world, minus input and everything only visible on
	 * screen. The server sees a player who simply isn't touching their keyboard.
	 */
	private void tickRealWorld(Minecraft client) {
		ClientLevel level = client.level;
		LocalPlayer player = client.player;
		ClientPacketListener connection = client.getConnection();
		if (level == null || player == null || client.gameMode == null || connection == null) {
			return;
		}
		int startEpoch = epoch;
		level.tickRateManager().tick();
		client.gameMode.tick();
		if (epoch != startEpoch) {
			// The real connection ended while being ticked, and the private world with it.
			return;
		}
		level.tickEntities();
		level.tickBlockEntities();
		if (!player.isRemoved()) {
			player.sendChanges();
		}
		level.tick(() -> true);
		level.update();
		if (epoch == startEpoch) {
			connection.send(ServerboundClientTickEndPacket.INSTANCE);
		}
	}

	/** Handles a queued packet with the values of the world it was sent for. */
	public void handlePacket(PacketListener listener, Packet<?> packet, Runnable handler) {
		Minecraft client = Minecraft.getInstance();
		if (!(listener instanceof ClientCommonPacketListenerAccessor accessor) || !client.isSameThread()) {
			handler.run();
			return;
		}
		Connection source = accessor.survivalcreativity$getConnection();
		if (state == State.IDLE) {
			if (source != previousConnection) {
				handler.run();
			}
			return;
		}
		if (source == connection) {
			if (packet instanceof ClientboundBossEventPacket) {
				Set<UUID> bars = ((BossHealthOverlayAccessor) client.gui.hud.getBossOverlay()).survivalcreativity$getEvents().keySet();
				Set<UUID> before = Set.copyOf(bars);
				inSandbox(handler);
				bars.stream().filter(id -> !before.contains(id)).forEach(sandboxBossBars::add);
				return;
			}
			inSandbox(handler);
		} else if (source != previousConnection) {
			runInReal(handler);
		}
	}

	/** The private connection closed by itself. Returns true if this was handled here. */
	public boolean onConnectionLost(Connection lost) {
		if (lost == connection) {
			if (!ending) {
				connectionLost = true;
			}
			return true;
		}
		return lost == previousConnection;
	}

	/** Keeps the real server's view distance for later while the private world is on screen. */
	public boolean rememberRenderDistance(int distance) {
		if (!isBackground()) {
			return false;
		}
		realRenderDistance = distance;
		return true;
	}

	/** The real server replaced its tags while a private world uses its own. */
	public void onRealTagsChanged() {
		if (realStaticState != null && !currentSandbox) {
			realStaticState.refreshTags();
		}
	}

	/** The same for data the loader keeps in {@code registry}. */
	public void onRealLoaderDataChanged(Registry<?> registry) {
		if (realStaticState != null) {
			realStaticState.refreshLoaderData(registry);
		}
	}

	/**
	 * Runs work a mod queued for a message from a server, in the world that message belongs to.
	 * Returns null without running it if that world is gone.
	 */
	public <T> @Nullable T handleQueued(PacketListener listener, Supplier<T> work) {
		if (!(listener instanceof ClientCommonPacketListenerAccessor accessor) || !Minecraft.getInstance().isSameThread()) {
			return work.get();
		}
		Connection source = accessor.survivalcreativity$getConnection();
		if (source == connection && source != null) {
			return inContext(true, work);
		}
		return source == previousConnection ? null : inContext(false, work);
	}

	// —— Leaving ——

	/** Returns to the real world right away; the private one is thrown away. */
	public void leave(Minecraft client) {
		end(client, EndReason.LEFT);
	}

	/** The real connection is closing for good: forget what was kept for it. */
	public void onRealDisconnect(Minecraft client) {
		end(client, EndReason.DISCONNECT);
		clearCache();
	}

	public void end(Minecraft client, EndReason reason) {
		if (state == State.IDLE || ending) {
			return;
		}
		ending = true;
		Owner owner = this.owner;
		SandboxServer server = this.server;
		boolean wasInside = foregroundSandbox;
		boolean hadEntered = entered;
		Component turnedAway = server != null ? server.turnedAway() : null;
		try {
			if (wasInside && hadEntered && owner != null && server != null) {
				inSandbox(() -> {
					try {
						owner.onLeaving(client, server, reason);
					} catch (RuntimeException e) {
						SurvivalCreativityMod.LOGGER.error("Error while reading the private world before closing it", e);
					}
				});
			}
			closeConnection(client);
			install(client, false);
			foregroundSandbox = false;
			epoch++;
			if (wasInside) {
				showRealWorld(client, reason);
			} else if (client.gui.screen() instanceof PreparingWorldScreen && reason != EndReason.DISCONNECT) {
				client.gui.setScreen(null);
			}
			if (reason != EndReason.DISCONNECT) {
				OtherMods.backInRealWorld(client);
			}
		} finally {
			if (server != null) {
				server.halt(false);
			} else if (folder != null) {
				folder.delete();
			}
			if (realStaticState != null) {
				StaticRegistryState staticState = realStaticState;
				realStaticState = null;
				staticState.restore();
			}
			reset();
		}
		if (owner != null) {
			owner.onEnded(client, reason, hadEntered);
		}
		// Usually another mod turned the player away: say what it said, so that it can be found.
		if (reason == EndReason.FAILED && turnedAway != null && client.player != null) {
			client.player.sendSystemMessage(Component.translatable("message.survivalcreativitymod.private_world_closed", turnedAway));
		}
	}

	private void closeConnection(Minecraft client) {
		Connection connection = this.connection;
		if (connection == null) {
			return;
		}
		inSandbox(() -> {
			try {
				ClientPacketListener listener = client.getConnection();
				connection.disconnect(Component.translatable("multiplayer.status.quitting"));
				connection.handleDisconnection();
				if (listener != null) {
					listener.close();
				}
			} catch (RuntimeException e) {
				SurvivalCreativityMod.LOGGER.warn("Error while closing the private connection", e);
			}
		});
	}

	private void showRealWorld(Minecraft client, EndReason reason) {
		Entity camera = client.getCameraEntity();
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player != null) {
			player.input = new KeyboardInput(client.options);
		}
		client.options.setServerRenderDistance(realRenderDistance);
		client.getMapTextureManager().resetData();
		var bossBars = ((BossHealthOverlayAccessor) client.gui.hud.getBossOverlay()).survivalcreativity$getEvents();
		sandboxBossBars.forEach(bossBars::remove);
		if (level != null) {
			client.setLevel(level);
			client.setCameraEntity(camera != null ? camera : player);
			reannounceLoadedChunks(level, player);
		}
		if (reason != EndReason.DISCONNECT) {
			client.gui.setScreen(null);
		}
	}

	/**
	 * Switching levels resets the renderer's chunk bookkeeping. A freshly joined level reports
	 * its chunks as they arrive, but the real one loaded its chunks long ago — report them
	 * again, or the world would come back invisible.
	 */
	private static void reannounceLoadedChunks(ClientLevel level, @Nullable LocalPlayer player) {
		ClientChunkCache cache = level.getChunkSource();
		var added = cache.addedLoadedChunks();
		var removed = cache.removedLoadedChunks();
		int centerX = player != null ? player.chunkPosition().x() : 0;
		int centerZ = player != null ? player.chunkPosition().z() : 0;
		int radius = Math.max((int) Math.round(Math.sqrt(cache.getMaxChunksCount())), 8);
		for (int x = centerX - radius; x <= centerX + radius; x++) {
			for (int z = centerZ - radius; z <= centerZ + radius; z++) {
				LevelChunk chunk = cache.getChunk(x, z, false);
				if (chunk == null) {
					continue;
				}
				long node = chunk.getPos().pack();
				removed.remove(node);
				added.add(node);
				LevelChunkSection[] sections = chunk.getSections();
				for (int index = 0; index < sections.length; index++) {
					cache.onSectionEmptinessChanged(x, level.getSectionYFromSectionIndex(index), z, sections[index].hasOnlyAir());
				}
			}
		}
	}

	private void clearCache() {
		CompletableFuture<SandboxResources> cached = cachedResources;
		cachedResources = null;
		cachedFeatures = null;
		if (cached != null) {
			cached.thenAccept(SandboxResources::close);
		}
	}

	private void reset() {
		state = State.IDLE;
		freezeRealServer = false;
		ending = false;
		connectionLost = false;
		entered = false;
		previousConnection = connection;
		connection = null;
		server = null;
		folder = null;
		world = null;
		owner = null;
		loading = null;
		sandboxBossBars.clear();
		real = ClientContext.empty();
		sandbox = ClientContext.empty();
	}

	/** Screens opened by the world that isn't visible must not cover the one that is. */
	public boolean redirectScreen(@Nullable Screen screen) {
		if (!isBackground()) {
			return false;
		}
		if (screen != null) {
			inForeground(() -> Minecraft.getInstance().gui.setScreen(screen));
		}
		return true;
	}
}
