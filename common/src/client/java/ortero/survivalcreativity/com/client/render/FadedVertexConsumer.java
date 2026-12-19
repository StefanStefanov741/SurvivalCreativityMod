package ortero.survivalcreativity.com.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.util.ARGB;

/** Passes everything through, with the opacity of all colours scaled down. */
record FadedVertexConsumer(VertexConsumer parent, int alpha) implements VertexConsumer {
	static int fade(int color, int alpha) {
		return ARGB.color(ARGB.alpha(color) * alpha / 255, color);
	}

	@Override
	public VertexConsumer addVertex(float x, float y, float z) {
		parent.addVertex(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setColor(int r, int g, int b, int a) {
		parent.setColor(r, g, b, a * alpha / 255);
		return this;
	}

	@Override
	public VertexConsumer setColor(int color) {
		parent.setColor(fade(color, alpha));
		return this;
	}

	@Override
	public VertexConsumer setUv(float u, float v) {
		parent.setUv(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv1(int u, int v) {
		parent.setUv1(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv2(int u, int v) {
		parent.setUv2(u, v);
		return this;
	}

	@Override
	public VertexConsumer setUv3(float u, float v) {
		parent.setUv3(u, v);
		return this;
	}

	@Override
	public VertexConsumer setNormal(float x, float y, float z) {
		parent.setNormal(x, y, z);
		return this;
	}

	@Override
	public VertexConsumer setLineWidth(float width) {
		parent.setLineWidth(width);
		return this;
	}
}
