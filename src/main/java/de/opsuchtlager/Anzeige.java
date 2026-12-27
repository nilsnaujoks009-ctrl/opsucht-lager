package de.opsuchtlager;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Hinweis am Fadenkreuz, Tafel beim Auswählen und das Leuchten. Zu sehen ist es nur, wo auch die Kiste zu sehen ist. */
final class Anzeige {
	/** Türkis: noch nie geöffnet. Orange: gezählt. Grün: gerade frisch gelesen. Pink: Treffer der Suche. */
	private static final int TUERKIS = 0x5046D6D0;
	private static final int ORANGE = 0x40F7931A;
	private static final int GRUEN = 0x5033DD55;
	private static final int PINK = 0x80FF55FF;
	private final LagerMod mod;
	private boolean kaputt;
	/** Sichtbare Blöcke als x, y, z, Farbe. Wird nur ein paar Mal pro Sekunde neu bestimmt, damit auch tausende Kisten nicht bremsen. */
	private int[] sichtbar = new int[0];
	private int anzahl;
	private long berechnet;
	private long nie;
	private long frisch;

	Anzeige(LagerMod mod) {
		this.mod = mod;
	}

	void hud(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || mc.options.hideGui) return;
		if (mod.auswahl()) {
			banner(g, mc);
			return;
		}
		if (mod.lager().kisten().isEmpty()) return;
		Kiste k = mod.lager().suche(mod.angeschaut());
		if (k == null) return;
		var text = k.zeit == 0 ? LagerMod.text("hud.neu") : LagerMod.text("hud", LagerMod.zahl(k.stueck()), LagerMod.vor(k.zeit));
		int breite = mc.font.width(text);
		int x = (g.guiWidth() - breite) / 2;
		int y = g.guiHeight() / 2 + 14;
		g.fill(x - 4, y - 3, x + breite + 4, y + 11, 0xA0000000);
		g.drawString(mc.font, text, x, y, k.zeit == 0 ? 0xFF46D6D0 : 0xFFF7931A, true);
	}

	private void banner(GuiGraphics g, Minecraft mc) {
		Component[] zeilen = {LagerMod.text("banner", mod.markTaste()), LagerMod.text(mod.lager().schnell() ? "banner.hilfe" : "banner.hilfe.langsam"),
				LagerMod.text("banner.stand", LagerMod.zahl(mod.lager().kisten().size()), LagerMod.zahl(frisch), LagerMod.zahl(nie))};
		int breite = 0;
		for (Component z : zeilen) breite = Math.max(breite, mc.font.width(z));
		int x = g.guiWidth() / 2;
		int y = g.guiHeight() - 108;
		g.fill(x - breite / 2 - 6, y - 5, x + breite / 2 + 6, y + 33, 0xB0000000);
		int[] farben = {0xFFF7931A, 0xFFFFFFFF, 0xFF46D6D0};
		for (int i = 0; i < 3; i++) g.drawString(mc.font, zeilen[i], x - mc.font.width(zeilen[i]) / 2, y + i * 10, farben[i], true);
	}

	private void berechne(Minecraft mc, Vec3 cam) {
		String welt = mc.level.dimension().identifier().toString();
		boolean wahl = mod.auswahl();
		boolean rahmen = mod.lager().rahmen() || wahl;
		double weite = wahl ? 48 * 48 : 32 * 32;
		int n = 0;
		nie = frisch = 0;
		for (Kiste k : mod.lager().kisten()) {
			boolean neu = wahl && mod.frisch(k);
			if (k.zeit == 0) nie++;
			if (neu) frisch++;
			if (k.ender || !k.welt.equals(welt)) continue;
			boolean treffer = mod.gesucht(k);
			if (!rahmen && !treffer) continue;
			int farbe = treffer ? PINK : k.zeit == 0 ? TUERKIS : neu ? GRUEN : ORANGE;
			for (int[] b : k.bloecke) {
				double dx = b[0] + 0.5 - cam.x;
				double dy = b[1] + 0.5 - cam.y;
				double dz = b[2] + 0.5 - cam.z;
				if (dx * dx + dy * dy + dz * dz > (treffer ? 64 * 64 : weite)) continue;
				if (Ort.an(mc.level, new BlockPos(b[0], b[1], b[2])) == null) continue;
				if (n * 4 + 4 > sichtbar.length) sichtbar = java.util.Arrays.copyOf(sichtbar, Math.max(256, sichtbar.length * 2));
				sichtbar[n * 4] = b[0];
				sichtbar[n * 4 + 1] = b[1];
				sichtbar[n * 4 + 2] = b[2];
				sichtbar[n * 4 + 3] = farbe;
				n++;
			}
		}
		anzahl = n;
	}

	void welt(WorldRenderContext c) {
		mod.ziehen();
		Minecraft mc = Minecraft.getInstance();
		if (kaputt || mc.level == null) return;
		if (mod.lager().kisten().isEmpty()) {
			nie = frisch = anzahl = 0;
			return;
		}
		try {
			Vec3 cam = c.worldState().cameraRenderState.pos;
			long jetzt = System.currentTimeMillis();
			if (jetzt - berechnet > (mod.auswahl() ? 100 : 400) || jetzt < berechnet) {
				berechnet = jetzt;
				berechne(mc, cam);
			}
			if (anzahl == 0) return;
			VertexConsumer v = c.consumers().getBuffer(RenderTypes.debugFilledBox());
			PoseStack ps = c.matrices();
			for (int i = 0; i < anzahl; i++) {
				ps.pushPose();
				ps.translate(sichtbar[i * 4] - cam.x, sichtbar[i * 4 + 1] - cam.y, sichtbar[i * 4 + 2] - cam.z);
				kasten(ps.last().pose(), v, -0.01f, 1.01f, sichtbar[i * 4 + 3]);
				ps.popPose();
			}
		} catch (RuntimeException e) {
			// Lieber ohne Leuchten weiterspielen als abstürzen
			kaputt = true;
			LagerMod.LOG.error("Leuchten kann nicht gezeichnet werden und ist aus", e);
		}
	}

	private static void kasten(Matrix4f m, VertexConsumer v, float a, float b, int farbe) {
		for (float[] e : new float[][] {
				{a, a, a, b, a, a, b, b, a, a, b, a}, {b, a, b, a, a, b, a, b, b, b, b, b},
				{a, a, b, a, a, a, a, b, a, a, b, b}, {b, a, a, b, a, b, b, b, b, b, b, a},
				{a, b, a, b, b, a, b, b, b, a, b, b}, {a, a, b, b, a, b, b, a, a, a, a, a}}) {
			// Beide Seiten zeichnen, sonst ist das Leuchten bei Fässern und Shulker-Kisten verdeckt
			for (int i = 0; i < 12; i += 3) v.addVertex(m, e[i], e[i + 1], e[i + 2]).setColor(farbe);
			for (int i = 9; i >= 0; i -= 3) v.addVertex(m, e[i], e[i + 1], e[i + 2]).setColor(farbe);
		}
	}
}
