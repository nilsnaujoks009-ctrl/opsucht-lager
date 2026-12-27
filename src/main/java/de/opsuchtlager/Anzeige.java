package de.opsuchtlager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Hinweis am Fadenkreuz und der orange Schimmer. Der Schimmer ist nur zu sehen, wo auch die Kiste zu sehen ist. */
final class Anzeige {
	private static final int ORANGE = 0x40F7931A;
	private static final double WEITE = 48 * 48;
	private final LagerMod mod;
	private boolean kaputt;

	Anzeige(LagerMod mod) {
		this.mod = mod;
	}

	void hud(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || mc.options.hideGui || mod.lager().kisten().isEmpty()) return;
		Kiste k = mod.lager().suche(mod.angeschaut());
		if (k == null) return;
		var text = k.zeit == 0 ? LagerMod.text("hud.neu") : LagerMod.text("hud", LagerMod.zahl(k.stueck()), LagerMod.vor(k.zeit));
		int breite = mc.font.width(text);
		int x = (g.guiWidth() - breite) / 2;
		int y = g.guiHeight() / 2 + 14;
		g.fill(x - 4, y - 3, x + breite + 4, y + 11, 0xA0000000);
		g.drawString(mc.font, text, x, y, k.zeit == 0 ? 0xFFFFD75E : 0xFFF7931A, true);
	}

	void welt(WorldRenderContext c) {
		Minecraft mc = Minecraft.getInstance();
		if (kaputt || mc.level == null || !mod.lager().rahmen() || mod.lager().kisten().isEmpty()) return;
		try {
			String welt = mc.level.dimension().identifier().toString();
			Vec3 cam = c.worldState().cameraRenderState.pos;
			VertexConsumer v = null;
			for (Kiste k : mod.lager().kisten()) {
				if (k.ender || !k.welt.equals(welt)) continue;
				for (int[] b : k.bloecke) {
					BlockPos p = new BlockPos(b[0], b[1], b[2]);
					if (p.distToCenterSqr(cam) > WEITE || Ort.an(mc.level, p) == null) continue;
					if (v == null) v = c.consumers().getBuffer(RenderTypes.debugFilledBox());
					PoseStack ps = c.matrices();
					ps.pushPose();
					ps.translate(b[0] - cam.x, b[1] - cam.y, b[2] - cam.z);
					kasten(ps.last().pose(), v, -0.01f, 1.01f);
					ps.popPose();
				}
			}
		} catch (RuntimeException e) {
			// Lieber ohne Schimmer weiterspielen als abstürzen
			kaputt = true;
			LagerMod.LOG.error("Markierung kann nicht gezeichnet werden und ist aus", e);
		}
	}

	private static void kasten(Matrix4f m, VertexConsumer v, float a, float b) {
		float[][] ecken = {
				{a, a, a, b, a, a, b, b, a, a, b, a}, {b, a, b, a, a, b, a, b, b, b, b, b},
				{a, a, b, a, a, a, a, b, a, a, b, b}, {b, a, a, b, a, b, b, b, b, b, b, a},
				{a, b, a, b, b, a, b, b, b, a, b, b}, {a, a, b, b, a, b, b, a, a, a, a, a}};
		for (float[] e : ecken) {
			// Beide Seiten zeichnen, sonst ist der Schimmer bei Fässern und Shulker-Kisten verdeckt
			for (int i = 0; i < 12; i += 3) v.addVertex(m, e[i], e[i + 1], e[i + 2]).setColor(ORANGE);
			for (int i = 9; i >= 0; i -= 3) v.addVertex(m, e[i], e[i + 1], e[i + 2]).setColor(ORANGE);
		}
	}
}
