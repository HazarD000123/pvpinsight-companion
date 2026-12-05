package dev.pvpinsight.companion.ui;

import net.minecraft.client.gui.GuiGraphics;

import java.util.Arrays;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.lang.reflect.Field;

/**
 * Collects many solid quads (with optional vertical gradients) and draws them together.
 *
 * <p>On 1.21.6+ we can't use {@code GuiGraphics.fill} for anti-aliasing pixels: vanilla floors each element's
 * bounds to whole GUI pixels, so a one-physical-pixel quad at GUI scale 2+ often ends up with zero size and is
 * culled. The batch is submitted as one custom element with correct bounds instead. Older versions draw
 * immediately, so there the quads simply go through {@code fillGradient}.
 */
public final class ShapeBatch
		implements GuiElementRenderState
{
	private static final int STRIDE = 6;
	/** Arrays from drawn batches, used again instead of thrown away every frame. */
	private static final java.util.ArrayDeque<float[]> POOL = new java.util.ArrayDeque<>();
	private static final float[] NONE = new float[0];
	private float[] quads = NONE;
	private int count;
	private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

	public void fill(float x0, float y0, float x1, float y1, int argb) {
		fill(x0, y0, x1, y1, argb, argb);
	}

	/** A quad with a vertical gradient from {@code top} to {@code bottom}. */
	public void fill(float x0, float y0, float x1, float y1, int top, int bottom) {
		if (x1 <= x0 || y1 <= y0 || ((top | bottom) >>> 24) == 0) return;
		if ((count + 1) * STRIDE > quads.length) grow();
		int i = count++ * STRIDE;
		quads[i] = x0;
		quads[i + 1] = y0;
		quads[i + 2] = x1;
		quads[i + 3] = y1;
		quads[i + 4] = Float.intBitsToFloat(top);
		quads[i + 5] = Float.intBitsToFloat(bottom);
		minX = Math.min(minX, x0);
		minY = Math.min(minY, y0);
		maxX = Math.max(maxX, x1);
		maxY = Math.max(maxY, y1);
	}

	public boolean isEmpty() {
		return count == 0;
	}

	private void grow() {
		if (quads.length == 0) {
			float[] used = POOL.pollFirst();
			quads = used != null ? used : new float[64 * STRIDE];
		} else quads = Arrays.copyOf(quads, quads.length * 2);
	}

	/** Once the corners are handed over, the array can serve another batch. */
	private void recycle() {
		if (POOL.size() < 96 && quads.length <= 1 << 18) POOL.addLast(quads);
		quads = NONE;
		count = 0;
	}

	private static Field guiRenderStateField;

	private Matrix3x2f pose;
	//#if MC < 1.21.9
	private float z;
	//#endif
	private ScreenRectangle bounds;
	private ScreenRectangle scissor;

	/**
	 * Hands the batch to the GUI renderer using the graphics' current transform.
	 * {@code clip} is {x, y, width, height} in GUI pixels, or null for no clipping.
	 */
	public void submit(GuiGraphics g, int[] clip) {
		if (count == 0) return;
		pose = new Matrix3x2f(g.pose());
		scissor = clip == null ? null : new ScreenRectangle(clip[0], clip[1], clip[2], clip[3]);
		Vector2f a = pose.transformPosition(minX, minY, new Vector2f());
		Vector2f b = pose.transformPosition(maxX, maxY, new Vector2f());
		int bx0 = (int) Math.floor(Math.min(a.x, b.x)), by0 = (int) Math.floor(Math.min(a.y, b.y));
		int bx1 = (int) Math.ceil(Math.max(a.x, b.x)), by1 = (int) Math.ceil(Math.max(a.y, b.y));
		ScreenRectangle full = new ScreenRectangle(bx0, by0, Math.max(1, bx1 - bx0), Math.max(1, by1 - by0));
		bounds = scissor != null ? full.intersection(scissor) : full;
		if (bounds == null) return;
		renderState(g).submitGuiElement(this);
	}

	/** GuiGraphics keeps its render state private; find the field by type so it works under any mappings. */
	private static GuiRenderState renderState(GuiGraphics g) {
		try {
			if (guiRenderStateField == null) {
				for (Field f : GuiGraphics.class.getDeclaredFields()) {
					if (f.getType() == GuiRenderState.class) {
						f.setAccessible(true);
						guiRenderStateField = f;
						break;
					}
				}
			}
			return (GuiRenderState) guiRenderStateField.get(g);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("PvPInsight Companion: can't reach the GUI render state", e);
		}
	}

	@Override
	//#if MC >= 1.21.9
	public void buildVertices(VertexConsumer consumer) {
	//#else
	public void buildVertices(VertexConsumer consumer, float z) {
		this.z = z;
	//#endif
		for (int q = 0; q < count; q++) {
			int i = q * STRIDE;
			float x0 = quads[i], y0 = quads[i + 1], x1 = quads[i + 2], y1 = quads[i + 3];
			int top = Float.floatToRawIntBits(quads[i + 4]);
			int bottom = Float.floatToRawIntBits(quads[i + 5]);
			vertex(consumer, x0, y0, top);
			vertex(consumer, x0, y1, bottom);
			vertex(consumer, x1, y1, bottom);
			vertex(consumer, x1, y0, top);
		}
		recycle();
	}

	private void vertex(VertexConsumer consumer, float x, float y, int color) {
		//#if MC >= 1.21.9
		consumer.addVertexWith2DPose(pose, x, y).setColor(color);
		//#else
		consumer.addVertexWith2DPose(pose, x, y, z).setColor(color);
		//#endif
	}

	@Override
	public RenderPipeline pipeline() {
		return RenderPipelines.GUI;
	}

	@Override
	public TextureSetup textureSetup() {
		return TextureSetup.noTexture();
	}

	@Override
	public ScreenRectangle scissorArea() {
		return scissor;
	}

	@Override
	public ScreenRectangle bounds() {
		return bounds;
	}
}
