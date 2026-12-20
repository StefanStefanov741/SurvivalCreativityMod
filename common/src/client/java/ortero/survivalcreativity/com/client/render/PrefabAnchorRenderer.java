package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import ortero.survivalcreativity.com.client.prefab.PrefabSession;
import ortero.survivalcreativity.com.client.prefab.PrefabSkyWorld;

/**
 * The green player hologram in the prefab sky world. It stands where the player will stand
 * when placing this prefab, facing the build, so the build's position relative to the player
 * is clear while building.
 */
public final class PrefabAnchorRenderer {
	/** Player model pixels → blocks (the model is 32 px tall at 0.9375 scale). */
	private static final float PX = 0.9375F / 16.0F;
	private static final int FILL_RGB = 0x45E86A;
	private static final int OUTLINE_RGB = 0x7CFF9A;
	private static final int DETAIL_RGB = 0x1E7A36;

	/** Head, body, arms and legs as {minX, minY, minZ, maxX, maxY, maxZ} in model pixels, facing +Z. */
	private static final float[][] PARTS = {
		{-4, 24, -4, 4, 32, 4},   // head
		{-4, 12, -2, 4, 24, 2},   // body
		{-8, 12, -2, -4, 24, 2},  // right arm
		{4, 12, -2, 8, 24, 2},    // left arm
		{-4, 0, -2, 0, 12, 2},    // right leg
		{0, 0, -2, 4, 12, 2}      // left leg
	};

	private static VoxelShape silhouette;

	private PrefabAnchorRenderer() {
	}

	public static void render(SubmitNodeCollector collector, PoseStack poseStack, LevelRenderState levelState) {
		if (!PrefabSession.INSTANCE.isActive()) {
			return;
		}
		Vec3 camera = levelState.cameraRenderState.pos;
		PrefabSkyWorld.Anchor anchor = PrefabSession.INSTANCE.anchor();
		BlockPos pos = anchor.pos();

		// A slow breathing pulse makes it read as a hologram rather than a solid figure.
		float pulse = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 4000L) / 4000.0F * Mth.TWO_PI);
		int fill = ARGB.color(70 + (int) (30 * pulse), FILL_RGB);
		int detail = ARGB.color(150 + (int) (40 * pulse), DETAIL_RGB);
		int outline = ARGB.color(200 + (int) (55 * pulse), OUTLINE_RGB);

		poseStack.pushPose();
		poseStack.translate(pos.getX() + 0.5 - camera.x, pos.getY() - camera.y, pos.getZ() + 0.5 - camera.z);
		// Drawn facing south (+Z).
		poseStack.rotate(Axis.YP.rotationDegrees(-anchor.facing().toYRot()));

		collector.submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(), (pose, consumer) -> {
			for (float[] part : PARTS) {
				box(pose, consumer, part[0] * PX, part[1] * PX, part[2] * PX, part[3] * PX, part[4] * PX, part[5] * PX, fill);
			}
			// Eyes on the face show which way the figure (and you, when placing) will face.
			float eyeZ = 4 * PX + 0.004F;
			faceSouth(pose, consumer, -3 * PX, 27 * PX, -1 * PX, 29 * PX, eyeZ, detail);
			faceSouth(pose, consumer, 1 * PX, 27 * PX, 3 * PX, 29 * PX, eyeZ, detail);
			// Arrow on the ground, pointing toward the build.
			float y = 0.02F;
			flat(pose, consumer, -0.06F, 0.30F, 0.06F, 0.62F, y, fill);
			arrowHead(pose, consumer, 0.62F, 0.95F, 0.2F, y, fill);
		});

		collector.submitShapeOutline(poseStack, silhouette(), GhostBlockRenderer.lines(), outline, 2.0F, false);
		poseStack.popPose();
	}

	private static VoxelShape silhouette() {
		if (silhouette == null) {
			VoxelShape shape = Shapes.empty();
			for (float[] part : PARTS) {
				shape = Shapes.or(shape, Shapes.box(part[0] * PX, part[1] * PX, part[2] * PX, part[3] * PX, part[4] * PX, part[5] * PX));
			}
			silhouette = shape;
		}
		return silhouette;
	}

	private static void box(PoseStack.Pose pose, VertexConsumer c, float x0, float y0, float z0, float x1, float y1, float z1, int color) {
		quad(pose, c, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, color); // up
		quad(pose, c, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, color); // down
		quad(pose, c, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, color); // north
		quad(pose, c, x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1, color); // south
		quad(pose, c, x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1, color); // west
		quad(pose, c, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, color); // east
	}

	private static void faceSouth(PoseStack.Pose pose, VertexConsumer c, float x0, float y0, float x1, float y1, float z, int color) {
		quad(pose, c, x1, y0, z, x0, y0, z, x0, y1, z, x1, y1, z, color);
	}

	private static void flat(PoseStack.Pose pose, VertexConsumer c, float x0, float z0, float x1, float z1, float y, int color) {
		quad(pose, c, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, color);
	}

	private static void arrowHead(PoseStack.Pose pose, VertexConsumer c, float baseZ, float tipZ, float halfWidth, float y, int color) {
		quad(pose, c, -halfWidth, y, baseZ, halfWidth, y, baseZ, 0, y, tipZ, 0, y, tipZ, color);
	}

	private static void quad(
		PoseStack.Pose pose,
		VertexConsumer c,
		float x0, float y0, float z0,
		float x1, float y1, float z1,
		float x2, float y2, float z2,
		float x3, float y3, float z3,
		int color
	) {
		c.addVertex(pose, x0, y0, z0).setColor(color);
		c.addVertex(pose, x1, y1, z1).setColor(color);
		c.addVertex(pose, x2, y2, z2).setColor(color);
		c.addVertex(pose, x3, y3, z3).setColor(color);
	}
}
