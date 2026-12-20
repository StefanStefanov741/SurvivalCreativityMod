package ortero.survivalcreativity.com.client.mixin;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import ortero.survivalcreativity.com.client.imagination.EditTracker;
import ortero.survivalcreativity.com.client.imagination.LevelTicksOwner;

/** What the player's edits set in motion is still theirs when it happens later. */
@Mixin(LevelTicks.class)
public abstract class LevelTicksMixin implements LevelTicksOwner {
	@Unique
	private @Nullable ServerLevel survivalcreativity$level;

	@Override
	public void survivalcreativity$setLevel(ServerLevel level) {
		survivalcreativity$level = level;
	}

	@Inject(method = "schedule", at = @At("HEAD"))
	private void survivalcreativity$tickScheduled(ScheduledTick<?> tick, CallbackInfo ci) {
		if (survivalcreativity$level != null) {
			EditTracker.INSTANCE.onScheduled(survivalcreativity$level, tick.pos());
		}
	}
}
