package ortero.survivalcreativity.com.client.sandbox;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.server.MinecraftServer;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/**
 * What a few other mods need around a private world, and would otherwise expect from the loader
 * or from joining a world.
 *
 * <p>A private server runs its own start-up and shutdown ({@link SandboxServer}), so the loader's
 * server events don't fire for it. That's on purpose: in singleplayer the real server is still
 * running underneath, and many mods remember "the" server from those events. A few mods instead
 * keep their own data on every server they see start, and turn players away from one that has
 * none; their own start handler is called here for the private server.
 *
 * <p>Coming back from a private world isn't a new login either, so a mod that keeps a single
 * session per world, and let the private world's replace the real one's, is started again here
 * the way it is when a world is joined.
 *
 * <p>Such mods also keep a folder for every world they have seen, named after its save folder;
 * {@link SandboxStorage} clears out the ones of earlier private worlds.
 */
final class OtherMods {
	private static final List<StartHandler> STARTING = List.of(
		new StartHandler("Xaero's Minimap", "xaero.common.HudMod", "INSTANCE", "getCommonEvents"),
		new StartHandler("Xaero's World Map", "xaero.map.WorldMap", "commonEvents", null));

	private static final List<WorldSession> SESSIONS = List.of(
		new WorldSession("Xaero's Minimap", "xaero.common.core.XaeroMinimapCore", "Xaero_minimapSession"),
		new WorldSession("Xaero's World Map", "xaero.map.core.XaeroWorldMapCore", "Xaero_worldmapSession"));

	/** Where other mods keep a folder per world, relative to the game folder. */
	private static final List<String> WORLD_FOLDERS = List.of("xaero/minimap", "xaero/world-map");

	private OtherMods() {
	}

	static List<Path> worldFolders(Path gameDirectory) {
		return WORLD_FOLDERS.stream().map(gameDirectory::resolve).toList();
	}

	/** Called on the private server's thread before its world is loaded, like the loader's event. */
	static void serverStarting(MinecraftServer server) {
		for (StartHandler handler : STARTING) {
			handler.call(server);
		}
	}

	/** Called once the real world is back on screen after a private one. */
	static void backInRealWorld(Minecraft client) {
		ClientPacketListener listener = client.getConnection();
		if (listener == null) {
			return;
		}
		for (WorldSession session : SESSIONS) {
			session.restart(listener);
		}
	}

	private static @Nullable Class<?> find(String name) {
		try {
			return Class.forName(name, false, OtherMods.class.getClassLoader());
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}

	/**
	 * A mod's object with an {@code onServerStarting(MinecraftServer)} method: the value of a static
	 * {@code field} of {@code owner}, or what its {@code getter} returns.
	 */
	private record StartHandler(String mod, String owner, String field, @Nullable String getter) {
		void call(MinecraftServer server) {
			Class<?> type = find(owner);
			if (type == null) {
				return;
			}
			try {
				Object events = type.getField(field).get(null);
				if (events != null && getter != null) {
					events = events.getClass().getMethod(getter).invoke(events);
				}
				if (events != null) {
					events.getClass().getMethod("onServerStarting", MinecraftServer.class).invoke(events, server);
				}
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				SurvivalCreativityMod.LOGGER.warn("Could not set up {} for the private world", mod, e);
			}
		}
	}

	/**
	 * A mod whose {@code core} keeps the one running session in its static {@code currentSession},
	 * hangs it on the connection as {@code property}, and starts one in
	 * {@code onPlayNetHandler(ClientPacketListener, ClientboundLoginPacket)} unless the connection
	 * already has one.
	 */
	private record WorldSession(String mod, String core, String property) {
		void restart(ClientPacketListener listener) {
			Class<?> type = find(core);
			if (type == null) {
				return;
			}
			try {
				Field current = type.getField("currentSession");
				if (current.get(null) != null) {
					return; // The real world's session survived: nothing to do.
				}
				// What the connection still holds is the session that ended when the private world began.
				if (listener.getClass().getMethod("get" + property).invoke(listener) != null) {
					for (Method method : listener.getClass().getMethods()) {
						if (method.getName().equals("set" + property) && method.getParameterCount() == 1) {
							method.invoke(listener, (Object) null);
						}
					}
				}
				type.getMethod("onPlayNetHandler", ClientPacketListener.class, ClientboundLoginPacket.class)
					.invoke(null, listener, null);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				SurvivalCreativityMod.LOGGER.warn("Could not restart {} after the private world", mod, e);
			}
		}
	}
}
