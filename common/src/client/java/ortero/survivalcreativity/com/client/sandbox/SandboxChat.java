package ortero.survivalcreativity.com.client.sandbox;

import java.util.Locale;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * Who hears what is typed in a private world. Messages go to the real server, as if the
 * player had never left; commands act on the private world, except the ones for talking to
 * people and the ones only the real server knows.
 */
public final class SandboxChat {
	private static final Set<String> MESSAGE_COMMANDS = Set.of("msg", "tell", "w", "me", "teammsg", "tm");

	private SandboxChat() {
	}

	/** Returns false if there is nobody to talk to (the real world is a paused singleplayer one). */
	public static boolean sendToRealServer(String message) {
		return withRealServer(connection -> connection.sendChat(message));
	}

	public static boolean sendCommandToRealServer(String command, boolean knownHere) {
		int space = command.indexOf(' ');
		String name = (space < 0 ? command : command.substring(0, space)).toLowerCase(Locale.ROOT);
		if (knownHere && !MESSAGE_COMMANDS.contains(name)) {
			return false;
		}
		return withRealServer(connection -> connection.sendCommand(command));
	}

	private static boolean withRealServer(java.util.function.Consumer<ClientPacketListener> action) {
		Minecraft client = Minecraft.getInstance();
		if (!Sandbox.INSTANCE.isInside() || Sandbox.INSTANCE.isRealWorldFrozen()) {
			return false;
		}
		return Sandbox.INSTANCE.inReal(() -> {
			ClientPacketListener connection = client.getConnection();
			if (connection == null) {
				return false;
			}
			action.accept(connection);
			return true;
		});
	}
}
