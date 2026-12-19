package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.network.PacketProcessor;
import net.minecraft.server.MinecraftServer;

/** Lets the private server run its own quiet main loop (see {@code SandboxServer#runServer}). */
@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {
	@Accessor("running")
	void survivalcreativity$setRunning(boolean running);

	@Accessor("stopped")
	void survivalcreativity$setStopped(boolean stopped);

	@Accessor("isReady")
	void survivalcreativity$setReady(boolean ready);

	@Accessor("nextTickTimeNanos")
	long survivalcreativity$getNextTickTime();

	@Accessor("nextTickTimeNanos")
	void survivalcreativity$setNextTickTime(long nanos);

	@Accessor("mayHaveDelayedTasks")
	void survivalcreativity$setMayHaveDelayedTasks(boolean value);

	@Accessor("delayedTasksMaxNextTickTimeNanos")
	void survivalcreativity$setDelayedTasksMaxNextTickTime(long nanos);

	@Accessor("packetProcessor")
	PacketProcessor survivalcreativity$getPacketProcessor();
}
