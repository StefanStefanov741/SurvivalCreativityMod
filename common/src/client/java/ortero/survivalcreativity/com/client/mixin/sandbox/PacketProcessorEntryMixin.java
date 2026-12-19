package ortero.survivalcreativity.com.client.mixin.sandbox;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;

import ortero.survivalcreativity.com.client.sandbox.Sandbox;

/** Two connections share the client's packet queue; each packet is handled in its own world. */
@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
public abstract class PacketProcessorEntryMixin {
	@Shadow
	@Final
	private PacketListener listener;

	@Shadow
	@Final
	private Packet<?> packet;

	@WrapMethod(method = "handle")
	private void survivalcreativity$inOwnWorld(Operation<Void> original) {
		Sandbox.INSTANCE.handlePacket(listener, packet, () -> original.call());
	}
}
