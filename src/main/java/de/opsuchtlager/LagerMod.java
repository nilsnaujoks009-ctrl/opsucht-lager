package de.opsuchtlager;

import java.net.URI;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Merkt sich den Inhalt von Kisten, die der Spieler selbst markiert und selbst öffnet.
 * Die Mod liest nur mit: Sie klickt nichts, verschiebt nichts und schickt nichts an den Server.
 */
public final class LagerMod implements ClientModInitializer {
	public static final String ID = "opsucht-lager";
	public static final Logger LOG = LoggerFactory.getLogger("OPSUCHT Lager");
	public static final String SEITE = "https://nilsnaujoks009-ctrl.github.io/markt/#lager";
	private static LagerMod instanz;

	/** Eine offene Kiste und wo sie steht. */
	private static final class Offen {
		Screen bild;
		AbstractContainerMenu menu;
		Ort ort;
		Button knopf;
		boolean geaendert;
	}

	private record Abbau(String welt, BlockPos pos, long wann) {
	}

	private Lager lager;
	private KeyMapping markieren;
	private KeyMapping kopieren;
	private Ort geklickt;
	private long geklicktUm;
	private Offen offen;
	private final List<Abbau> abbau = new ArrayList<>();

	public static LagerMod get() {
		return instanz;
	}

	public Lager lager() {
		return lager;
	}

	@Override
	public void onInitializeClient() {
		instanz = this;
		lager = new Lager(FabricLoader.getInstance().getConfigDir().resolve(ID).resolve("lager.json"));
		lager.lade();

		KeyMapping.Category gruppe = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"));
		markieren = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.opsucht-lager.markieren", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, gruppe));
		kopieren = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.opsucht-lager.kopieren", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, gruppe));

		ClientCommandRegistrationCallback.EVENT.register((d, zugriff) -> Befehle.registriere(d, this));
		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> lager.server(serverName(mc)));
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			geklickt = null;
			offen = null;
		});

		UseBlockCallback.EVENT.register((spieler, level, hand, treffer) -> {
			if (level.isClientSide() && spieler == Minecraft.getInstance().player) {
				geklickt = Ort.an(level, treffer.getBlockPos());
				geklicktUm = System.currentTimeMillis();
			}
			return InteractionResult.PASS;
		});
		// Menüs wie /markt sehen aus wie Kisten. Nach einem Befehl zählt der letzte Klick deshalb nicht mehr.
		ClientSendMessageEvents.COMMAND.register(b -> geklickt = null);
		ScreenEvents.AFTER_INIT.register((mc, bild, w, h) -> bildOffen(bild, w, h));
		ClientPlayerBlockBreakEvents.AFTER.register((level, spieler, pos, state) ->
				abbau.add(new Abbau(level.dimension().identifier().toString(), pos.immutable(), level.getGameTime() + 20)));

		Anzeige anzeige = new Anzeige(this);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "hinweis"), (g, zeit) -> anzeige.hud(g));
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(anzeige::welt);
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(Minecraft mc) {
		while (markieren.consumeClick()) if (mc.player != null && mc.screen == null) umschalten(mc);
		while (kopieren.consumeClick()) if (mc.player != null && mc.screen == null) kopiere();
		if (mc.level == null) {
			abbau.clear();
			return;
		}
		// Erst nach einer Sekunde prüfen: Der Server kann das Abbauen auch rückgängig machen
		for (Iterator<Abbau> it = abbau.iterator(); it.hasNext(); ) {
			Abbau a = it.next();
			if (mc.level.getGameTime() < a.wann && a.wann - mc.level.getGameTime() < 100) continue;
			it.remove();
			if (!a.welt.equals(mc.level.dimension().identifier().toString()) || Ort.an(mc.level, a.pos) != null) continue;
			Kiste k = lager.blockWeg(a.welt, a.pos);
			if (k != null && mc.player != null) mc.player.displayClientMessage(text(k.bloecke.isEmpty() ? "zerstoert" : "halb"), true);
		}
	}

	/** Die Kiste, auf die der Spieler gerade schaut. */
	public Ort angeschaut() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !(mc.hitResult instanceof BlockHitResult t) || t.getType() != HitResult.Type.BLOCK) return null;
		return Ort.an(mc.level, t.getBlockPos());
	}

	private void umschalten(Minecraft mc) {
		Ort ort = angeschaut();
		if (ort == null) {
			mc.player.displayClientMessage(text("keine"), true);
			return;
		}
		Kiste k = lager.suche(ort);
		if (k != null) {
			lager.entferne(k);
			mc.player.displayClientMessage(text("entfernt"), true);
		} else {
			lager.markiere(ort);
			mc.player.displayClientMessage(text("markiert"), true);
		}
	}

	private void bildOffen(Screen bild, int breite, int hoehe) {
		if (!(bild instanceof AbstractContainerScreen<?> c) || !Zaehler.passt(c.getMenu())) return;
		if (offen == null || offen.bild != bild) {
			if (geklickt == null || !gehoertDazu(c, System.currentTimeMillis() - geklicktUm)) return;
			offen = new Offen();
			offen.bild = bild;
			offen.menu = c.getMenu();
			offen.ort = geklickt;
			geklickt = null;
		}
		Offen o = offen;
		int kopf = c.getMenu() instanceof ChestMenu m ? 114 + m.getRowCount() * 18 : 166;
		int b = 86;
		int x = Math.min(breite / 2 + 92, breite - b - 2);
		int y = Math.max(2, (hoehe - kopf) / 2);
		o.knopf = Button.builder(Component.empty(), k -> knopf(o)).bounds(x, y, b, 20).build();
		beschrifte(o);
		Screens.getButtons(bild).add(o.knopf);
		ScreenEvents.afterTick(bild).register(s -> lies(o));
		ScreenEvents.remove(bild).register(s -> {
			lies(o);
			if (o.geaendert) lager.speichere();
			o.geaendert = false;
			if (offen == o) offen = null;
		});
	}

	/** Gehört dieses Fenster wirklich zur angeklickten Kiste, oder ist es ein Servermenü? */
	private boolean gehoertDazu(AbstractContainerScreen<?> c, long ms) {
		Minecraft mc = Minecraft.getInstance();
		boolean vonMinecraft = c.getTitle().getContents() instanceof TranslatableContents t && t.getKey().startsWith("container.");
		if (ms > (vonMinecraft ? 5000 : 1500)) return false;
		boolean truhe = mc.level != null && mc.level.getBlockState(geklickt.bloecke().get(0)).getBlock() instanceof ChestBlock;
		return !truhe || !(c.getMenu() instanceof ChestMenu m) || m.getRowCount() == 3 * geklickt.bloecke().size();
	}

	private void beschrifte(Offen o) {
		o.knopf.setMessage(lager.suche(o.ort) != null ? text("knopf.weg").withStyle(ChatFormatting.GOLD) : text("knopf.dazu"));
	}

	private void knopf(Offen o) {
		Kiste k = lager.suche(o.ort);
		if (k != null) {
			lager.entferne(k);
		} else {
			lager.markiere(o.ort);
			lies(o);
		}
		beschrifte(o);
	}

	/** Inhalt übernehmen, aber nur wenn diese Kiste von Hand markiert wurde. */
	private void lies(Offen o) {
		if (lager.suche(o.ort) == null) return;
		Zaehler z = Zaehler.lies(o.menu);
		if (z == null) return;
		lager.setze(o.ort, z);
		o.geaendert = true;
	}

	public void kopiere() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		if (lager.kisten().isEmpty()) {
			mc.player.displayClientMessage(text("leer", markTaste()), false);
			return;
		}
		mc.keyboardHandler.setClipboard(lager.export());
		long stueck = lager.kisten().stream().mapToLong(Kiste::stueck).sum();
		mc.player.displayClientMessage(text("kopiert", lager.summe(false).size() + lager.summe(true).size(), zahl(stueck))
				.append(text("kopiert.link").withStyle(s -> s.withColor(ChatFormatting.GOLD).withUnderlined(true)
						.withClickEvent(new ClickEvent.OpenUrl(URI.create(SEITE))))), false);
		mc.player.displayClientMessage(text("kopiert.tipp").withStyle(ChatFormatting.GRAY), false);
	}

	Component markTaste() {
		return markieren.getTranslatedKeyMessage();
	}

	static MutableComponent text(String schluessel, Object... werte) {
		return Component.translatable(ID + "." + schluessel, werte);
	}

	static String zahl(long n) {
		return NumberFormat.getIntegerInstance(Locale.GERMANY).format(n);
	}

	static Component warenName(String material) {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(material.toLowerCase(Locale.ROOT)))).getHoverName();
	}

	static Component vor(long zeit) {
		long min = Math.max(0, System.currentTimeMillis() - zeit) / 60000;
		if (min < 1) return text("zeit.jetzt");
		if (min < 60) return text("zeit.min", min);
		if (min < 2880) return text("zeit.std", min / 60);
		return text("zeit.tage", min / 1440);
	}

	private static String serverName(Minecraft mc) {
		ServerData s = mc.getCurrentServer();
		if (s == null) return "einzelspieler/" + (mc.getSingleplayerServer() == null ? "" : mc.getSingleplayerServer().getWorldData().getLevelName());
		String ip = s.ip.toLowerCase(Locale.ROOT).replaceAll(":\\d+$", "").replaceAll("\\.$", "");
		return ip.equals("opsucht.net") || ip.endsWith(".opsucht.net") ? "opsucht.net" : ip;
	}
}
