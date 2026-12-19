package ortero.survivalcreativity.com.client.render;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

import ortero.survivalcreativity.com.SurvivalCreativityMod;

/** Chests, signs, beds, banners, … aren't drawn by their block model but by a separate renderer. */
final class BlockEntityModels {
	private static final int FULL_BRIGHT = 0xF000F0;

	private BlockEntityModels() {
	}

	/**
	 * A stand-in for a block that isn't in the world, with its saved contents (sign text, banner
	 * pattern, …). Null if its block model is all there is to see.
	 */
	static @Nullable BlockEntity create(Level level, BlockPos pos, BlockState state, @Nullable CompoundTag data) {
		if (!(state.getBlock() instanceof EntityBlock block)) {
			return null;
		}
		try {
			BlockEntity blockEntity = block.newBlockEntity(pos, state);
			if (blockEntity == null || Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity) == null) {
				return null;
			}
			blockEntity.setLevel(level);
			if (data != null) {
				blockEntity.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
			}
			return blockEntity;
		} catch (RuntimeException e) {
			SurvivalCreativityMod.LOGGER.debug("No preview for block entity {}", state, e);
			return null;
		}
	}

	/** Draws it fully lit; the pose is at the block's corner. */
	static void submit(BlockEntity blockEntity, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, Vec3 cameraPos) {
		BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer =
			Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(blockEntity);
		if (renderer == null) {
			return;
		}
		BlockEntityRenderState state = renderer.createRenderState();
		renderer.extractRenderState(blockEntity, state, 0.0F, cameraPos, null);
		state.lightCoords = FULL_BRIGHT;
		renderer.submit(state, poseStack, collector, camera);
	}
}
