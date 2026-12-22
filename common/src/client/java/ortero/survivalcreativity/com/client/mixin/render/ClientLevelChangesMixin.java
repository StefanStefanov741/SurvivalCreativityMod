package ortero.survivalcreativity.com.client.mixin.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import ortero.survivalcreativity.com.client.render.HologramMeshes;

/**
 * Wherever the game redraws its own terrain, the hologram's look may change too: a block built,
 * one broken, a chunk arriving or going.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelChangesMixin {
	@Inject(method = "sendBlockUpdated", at = @At("HEAD"))
	private void survivalcreativity$blockUpdated(BlockPos pos, BlockState old, BlockState current, int updateFlags, CallbackInfo ci) {
		HologramMeshes.worldChanged(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
	}

	@Inject(method = "setBlocksDirty", at = @At("HEAD"))
	private void survivalcreativity$blocksDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
		HologramMeshes.worldChanged(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
	}

	@Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
	private void survivalcreativity$sectionDirty(int chunkX, int chunkY, int chunkZ, CallbackInfo ci) {
		HologramMeshes.worldChanged(
			SectionPos.sectionToBlockCoord(chunkX - 1), SectionPos.sectionToBlockCoord(chunkY - 1), SectionPos.sectionToBlockCoord(chunkZ - 1),
			SectionPos.sectionToBlockCoord(chunkX + 2) - 1, SectionPos.sectionToBlockCoord(chunkY + 2) - 1, SectionPos.sectionToBlockCoord(chunkZ + 2) - 1);
	}

	@Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
	private void survivalcreativity$sectionRangeDirty(int minSectionX, int minSectionY, int minSectionZ,
		int maxSectionX, int maxSectionY, int maxSectionZ, CallbackInfo ci) {
		HologramMeshes.worldChanged(
			SectionPos.sectionToBlockCoord(minSectionX), SectionPos.sectionToBlockCoord(minSectionY), SectionPos.sectionToBlockCoord(minSectionZ),
			SectionPos.sectionToBlockCoord(maxSectionX + 1) - 1, SectionPos.sectionToBlockCoord(maxSectionY + 1) - 1, SectionPos.sectionToBlockCoord(maxSectionZ + 1) - 1);
	}

	@Inject(method = "onChunkLoaded", at = @At("HEAD"))
	private void survivalcreativity$chunkLoaded(ChunkPos pos, CallbackInfo ci) {
		survivalcreativity$column(pos.x(), pos.z());
	}

	@Inject(method = "unload", at = @At("HEAD"))
	private void survivalcreativity$chunkUnloaded(LevelChunk chunk, CallbackInfo ci) {
		survivalcreativity$column(chunk.getPos().x(), chunk.getPos().z());
	}

	private void survivalcreativity$column(int chunkX, int chunkZ) {
		ClientLevel level = (ClientLevel) (Object) this;
		HologramMeshes.worldChanged(chunkX << 4, level.getMinY(), chunkZ << 4, (chunkX << 4) + 15, level.getMaxY(), (chunkZ << 4) + 15);
	}
}
