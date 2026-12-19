package ortero.survivalcreativity.com.client.sandbox;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The player as they enter a private world: their items, in creative mode. Health, effects
 * and the like stay behind with the real body. Nothing here ever flows back.
 */
public final class SandboxPlayerData {
	private static final String[] KEPT = {"Inventory", "SelectedItemSlot", "equipment"};

	private SandboxPlayerData() {
	}

	/** Reads the items off the real player; position and looks are filled in by {@link #at}. */
	public static CompoundTag of(LocalPlayer player, boolean flying) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
		player.saveWithoutId(output);
		CompoundTag saved = output.buildResult();
		CompoundTag data = new CompoundTag();
		for (String key : KEPT) {
			Tag value = saved.get(key);
			if (value != null) {
				data.put(key, value.copy());
			}
		}
		Abilities abilities = new Abilities();
		GameType.CREATIVE.updatePlayerAbilities(abilities);
		abilities.flying = flying;
		data.store("abilities", Abilities.Packed.CODEC, abilities.pack());
		data.store("playerGameType", GameType.LEGACY_ID_CODEC, GameType.CREATIVE);
		data.putString("Dimension", "minecraft:overworld");
		return data;
	}

	public static CompoundTag at(CompoundTag data, Vec3 position, float yRot, float xRot) {
		CompoundTag result = data.copy();
		result.store("Pos", Vec3.CODEC, position);
		result.store("Rotation", Vec2.CODEC, new Vec2(yRot, xRot));
		return result;
	}
}
