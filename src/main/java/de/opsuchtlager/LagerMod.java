package de.opsuchtlager;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Merkt sich den Inhalt von Kisten, die der Spieler selbst markiert und selbst öffnet.
 * Die Mod liest nur mit: Sie klickt nichts, verschiebt nichts und öffnet nichts von selbst. Jede Kiste muss der Spieler mit eigenem Klick öffnen.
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
	}

	private record Abbau(String welt, BlockPos pos, long wann) {
	}

	/** Eine Kiste, die ohne Fenster gelesen wird. */
	private record Still(AbstractContainerMenu menu, Ort ort, long um) {
	}

	private Lager lager;
	private KeyMapping markieren;
	private KeyMapping kopieren;
	private String server = "";
	private Ort geklickt;
	private long geklicktUm;
	private Offen offen;
	private final List<Abbau> abbau = new ArrayList<>();
	private boolean auswahl;
	/** Seit wann das Auswählen an ist. Was danach gelesen wurde, gilt als frisch. */
	private long auswahlSeit;
	private Still still;
	private Set<Kiste> treffer = Set.of();
	private long trefferBis;
	private final Markt markt = new Markt();
	/** Zuletzt gemeldeter bester Preis und wann, je Ware und Seite. */
	private final Map<String, double[]> gemeldet = new HashMap<>();
	private int takt;
	private final Map<String, Long> getippt = new HashMap<>();
	private long tippUm;
	private long beigetretenUm;
	/** Nur im Test: so tun, als wäre man auf OPSUCHT. */
	public static boolean immerOpsucht;
	private long hochgeladenUm;
	/** Öffnet die Webseite. Im Test austauschbar. */
	public static Consumer<URI> browser = u -> Util.getPlatform().openUri(u);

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
		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> {
			server = serverName(mc);
			lager.server(server);
			beigetretenUm = System.currentTimeMillis();
			still = null;
			treffer = Set.of();
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> lager.beende());
		ClientReceiveMessageEvents.GAME.register((nachricht, leiste) -> {
			if (!leiste && aufOpsucht()) meldung(nachricht.getString());
		});
		// Auch mitlesen, was eine andere Mod aus dem Chat ausblendet
		ClientReceiveMessageEvents.GAME_CANCELED.register((nachricht, leiste) -> {
			if (!leiste && aufOpsucht()) meldung(nachricht.getString());
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> {
			geklickt = null;
			offen = null;
			auswahl = false;
			still = null;
			lager.speichere(true);
		});

		UseBlockCallback.EVENT.register((spieler, level, hand, treffer) -> {
			if (!level.isClientSide() || spieler != Minecraft.getInstance().player) return InteractionResult.PASS;
			Ort ort = Ort.an(level, treffer.getBlockPos());
			if (auswahl && lager.schnell() && !darfLesen(ort)) return InteractionResult.FAIL;
			geklickt = ort;
			geklicktUm = System.currentTimeMillis();
			return InteractionResult.PASS;
		});
		// Beim Auswählen soll nichts anderes passieren: kein Block gesetzt, kein Item benutzt
		UseItemCallback.EVENT.register((spieler, level, hand) -> level.isClientSide() && auswahl && lager.schnell() ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((spieler, level, hand, wesen, treffer) -> level.isClientSide() && auswahl && lager.schnell() ? InteractionResult.FAIL : InteractionResult.PASS);
		// Im Auswahlmodus markiert der Linksklick nur. Er baut nichts ab und geht nicht an den Server.
		ClientPreAttackCallback.EVENT.register((mc, spieler, klicks) -> {
			if (!auswahl) return false;
			schlag();
			return true;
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
		while (kopieren.consumeClick()) if (mc.player != null && mc.screen == null) hochladen();
		if (!mc.options.keyAttack.isDown()) lager.speichere(false);
		stillLesen(mc);
		if (mc.player != null && mc.level != null && ++takt % 20 == 0 && aufOpsucht()) marktWache(mc);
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

	public boolean auswahl() {
		return auswahl;
	}

	private void umschalten(Minecraft mc) {
		auswahl = !auswahl;
		auswahlSeit = System.currentTimeMillis();
		if (auswahl) return;
		lager.speichere(true);
		mc.player.displayClientMessage(text("auswahl.aus", zahl(lager.kisten().size())), true);
	}

	/** Läuft bei jedem Bild, damit auch beim schnellen Drüberziehen keine Kiste ausgelassen wird. */
	void ziehen() {
		Minecraft mc = Minecraft.getInstance();
		if (auswahl && mc.screen == null && mc.options.keyAttack.isDown()) schlag();
	}

	/** Die Kiste am Fadenkreuz markieren, beim Schleichen die Markierung lösen. */
	private void schlag() {
		Minecraft mc = Minecraft.getInstance();
		Ort ort = angeschaut();
		if (ort == null) return;
		Kiste k = lager.suche(ort);
		boolean weg = mc.options.keyShift.isDown();
		if (weg == (k == null)) return;
		if (weg) lager.entferne(k);
		else lager.markiere(ort);
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, weg ? 0.6f : 1.4f));
	}

	public long auswahlSeit() {
		return auswahlSeit;
	}

	public boolean frisch(Kiste k) {
		return k.zeit > 0 && k.zeit >= auswahlSeit;
	}

	// ---- Kisten lesen, ohne das Fenster zu zeigen ----

	/** Jede Kiste muss der Spieler selbst anklicken. Hier wird nur verhindert, dass beim Gedrückthalten dieselbe Kiste mehrmals oder etwas anderes benutzt wird. */
	private boolean darfLesen(Ort ort) {
		if (still != null || geklickt != null && System.currentTimeMillis() - geklicktUm < 800) return false;
		if (Minecraft.getInstance().options.keyShift.isDown()) return false;
		Kiste k = lager.suche(ort);
		return k != null && !frisch(k);
	}

	/** Der Server hat ein Fenster geöffnet. True, wenn es unsichtbar bleiben soll. */
	public boolean still(MenuType<?> art, int nummer, Component titel) {
		Minecraft mc = Minecraft.getInstance();
		if (!auswahl || !lager.schnell() || geklickt == null || mc.player == null) return false;
		if (lager.suche(geklickt) == null) return false;
		AbstractContainerMenu menu = art.create(nummer, mc.player.getInventory());
		if (!Zaehler.passt(menu) || !gehoertDazu(titel, menu, System.currentTimeMillis() - geklicktUm)) return false;
		mc.player.containerMenu = menu;
		still = new Still(menu, geklickt, System.currentTimeMillis());
		geklickt = null;
		return true;
	}

	private void stillLesen(Minecraft mc) {
		if (still == null) return;
		if (mc.player == null || mc.player.containerMenu != still.menu) {
			still = null;
			return;
		}
		Zaehler z = Zaehler.lies(still.menu);
		if (z == null && System.currentTimeMillis() - still.um < 3000) return;
		if (z != null) {
			lager.setze(still.ort, z);
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP, 1.2f));
		}
		mc.player.connection.send(new ServerboundContainerClosePacket(still.menu.containerId));
		mc.player.containerMenu = mc.player.inventoryMenu;
		still = null;
	}

	// ---- Suche ----

	public boolean gesucht(Kiste k) {
		return trefferBis > System.currentTimeMillis() && treffer.contains(k);
	}

	void zeige(Set<Kiste> neu) {
		treffer = neu;
		trefferBis = System.currentTimeMillis() + 60000;
	}

	// ---- Marktaufträge, Kasse, Tipps ----

	private boolean aufOpsucht() {
		return immerOpsucht || "opsucht.net".equals(server);
	}

	private void meldung(String zeile) {
		Meldung m = Meldung.lies(zeile);
		if (m == null) return;
		Minecraft mc = Minecraft.getInstance();
		long jetzt = System.currentTimeMillis();
		if (m.art() == Meldung.Art.UNBEKANNT) {
			mitschnitt(m.ware());
			return;
		}
		lager.kasse().verbuche(m, LocalDate.now().toString(), jetzt, mc.getUser().getName());
		Auftragsbuch.Auftrag fertig = lager.auftraege().verarbeite(m, jetzt, Namen::material);
		if (m.art() == Meldung.Art.ERSTELLT) markt.bald(jetzt);
		if (fertig != null) sage(text(fertig.verkauf ? "auftrag.verkauft" : "auftrag.gekauft", zahl(fertig.menge), fertig.ware).withStyle(ChatFormatting.GREEN));
		lager.merke();
	}

	/** Geldmeldungen, die die Mod noch nicht kennt, kommen in eine Datei. So lassen sie sich später ergänzen. */
	private void mitschnitt(String zeile) {
		Path datei = FabricLoader.getInstance().getConfigDir().resolve(ID).resolve("unbekannte-meldungen.txt");
		try {
			Files.createDirectories(datei.getParent());
			if (Files.exists(datei) && Files.size(datei) > 100000) return;
			Files.writeString(datei, zeile + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException e) {
			LOG.warn("Meldung konnte nicht notiert werden", e);
		}
	}

	private void marktWache(Minecraft mc) {
		long jetzt = System.currentTimeMillis();
		if (jetzt - beigetretenUm < (immerOpsucht ? 0 : 8000)) return;
		boolean wacht = lager.melden() && !lager.auftraege().liste().isEmpty();
		boolean tippt = lager.tipps() && !lager.kisten().isEmpty() && jetzt - tippUm > 1800000 && jetzt - beigetretenUm > 60000;
		if (!wacht && !tippt) return;
		markt.hole(jetzt, () -> mc.execute(() -> {
			if (lager.melden()) pruefeAuftraege();
			if (!tippt) return;
			tippUm = jetzt;
			tipps(mc);
		}));
	}

	private void pruefeAuftraege() {
		List<Auftragsbuch.Hinweis> l = lager.auftraege().pruefe(markt.preise());
		Set<String> da = new HashSet<>();
		for (Auftragsbuch.Hinweis h : l) {
			Auftragsbuch.Auftrag a = h.auftrag();
			String id = a.verkauf + a.material;
			da.add(id);
			// Nur melden, wenn sich das beste Angebot geändert hat, und je Ware höchstens alle fünf Minuten
			double[] alt = gemeldet.get(id);
			if (alt != null && (alt[0] == h.bestes() || System.currentTimeMillis() - alt[1] < 300000)) continue;
			gemeldet.put(id, new double[] {h.bestes(), System.currentTimeMillis()});
			boolean lieberSofort = a.verkauf && !Double.isNaN(h.sofort()) && h.neu() <= h.sofort();
			MutableComponent t = text(a.verkauf ? "unterboten" : "ueberboten", a.ware, preis(a.preis), preis(h.bestes()));
			t.append(lieberSofort ? text("unterboten.sofort", preis(h.sofort())) : text("unterboten.neu", preis(h.neu())));
			sage(t.withStyle(s -> s.withColor(ChatFormatting.GOLD).withClickEvent(new ClickEvent.SuggestCommand("/markt"))));
		}
		gemeldet.keySet().retainAll(da);
	}

	private void tipps(Minecraft mc) {
		markt.tipps(lager.summe(false), l -> mc.execute(() -> {
			int n = 0;
			for (Markt.Tipp t : l) {
				if (n == 3 || System.currentTimeMillis() - getippt.getOrDefault(t.material(), 0L) < 21600000) continue;
				getippt.put(t.material(), System.currentTimeMillis());
				double hoch = markt.preise().get(t.material())[1];
				sage(text("tipp", Namen.name(t.material()), Math.round(t.prozent()), zahl(t.menge()), preis(hoch - 0.1)).withStyle(ChatFormatting.GREEN));
				n++;
			}
		}));
	}

	/** Tipps sofort prüfen, für den Befehl. */
	void tippsJetzt() {
		tippUm = System.currentTimeMillis();
		Minecraft mc = Minecraft.getInstance();
		getippt.clear();
		markt.bald(0);
		markt.hole(System.currentTimeMillis(), () -> mc.execute(() -> tipps(mc)));
	}

	/** Deutscher Warenname zu MATERIAL, sonst null. */
	public static String material(String name) {
		return Namen.material(name);
	}

	Map<String, double[]> preise() {
		return markt.preise();
	}

	/** Eigene Zeile im Chat, sieht nur der Spieler selbst. Im Test austauschbar. */
	public static Consumer<Component> chat = t -> {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.displayClientMessage(t, false);
	};

	private static void sage(Component t) {
		chat.accept(t);
	}

	private void bildOffen(Screen bild, int breite, int hoehe) {
		if (!(bild instanceof AbstractContainerScreen<?> c) || !Zaehler.passt(c.getMenu())) return;
		if (offen == null || offen.bild != bild) {
			if (geklickt == null || !gehoertDazu(c.getTitle(), c.getMenu(), System.currentTimeMillis() - geklicktUm)) return;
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
		// Hochladen geht auch, während die Kiste offen ist
		ScreenKeyboardEvents.afterKeyPress(bild).register((s, taste) -> {
			if (kopieren.matches(taste)) hochladen();
		});
		ScreenEvents.remove(bild).register(s -> {
			lies(o);
			lager.speichere(false);
			if (offen == o) offen = null;
		});
	}

	/** Gehört dieses Fenster wirklich zur angeklickten Kiste, oder ist es ein Servermenü? */
	private boolean gehoertDazu(Component titel, AbstractContainerMenu menu, long ms) {
		Minecraft mc = Minecraft.getInstance();
		boolean vonMinecraft = titel.getContents() instanceof TranslatableContents t && t.getKey().startsWith("container.");
		if (ms > (vonMinecraft ? 5000 : 1500)) return false;
		boolean truhe = mc.level != null && mc.level.getBlockState(geklickt.bloecke().get(0)).getBlock() instanceof ChestBlock;
		return !truhe || !(menu instanceof ChestMenu m) || m.getRowCount() == 3 * geklickt.bloecke().size();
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
	}

	/** Alle markierten Kisten auf die Webseite bringen, egal wo der Spieler steht oder hinschaut. */
	public void hochladen() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || System.currentTimeMillis() - hochgeladenUm < 1500) return;
		if (lager.kisten().isEmpty()) {
			mc.player.displayClientMessage(text("leer", markTaste()), false);
			return;
		}
		hochgeladenUm = System.currentTimeMillis();
		if (offen != null) lies(offen);
		String text = lager.export();
		mc.keyboardHandler.setClipboard(text);
		URI ziel = lager.oeffnen() ? ziel(Lager.packe(text)) : null;
		boolean direkt = ziel != null;
		long stueck = lager.kisten().stream().mapToLong(Kiste::stueck).sum();
		int waren = lager.summe(false).size() + lager.summe(true).size();
		mc.player.displayClientMessage(text("hoch", zahl(lager.kisten().size()), waren, zahl(stueck)).withStyle(ChatFormatting.GOLD), false);
		if (lager.ungeoeffnet() > 0) mc.player.displayClientMessage(text("offen", zahl(lager.ungeoeffnet())).withStyle(ChatFormatting.AQUA), false);
		if (!direkt) mc.player.displayClientMessage(text("hoch.tipp").withStyle(ChatFormatting.GRAY).append(text("hoch.link")
				.withStyle(s -> s.withColor(ChatFormatting.GOLD).withUnderlined(true).withClickEvent(new ClickEvent.OpenUrl(URI.create(SEITE))))), false);
		if (!direkt) return;
		try {
			browser.accept(ziel);
		} catch (RuntimeException e) {
			LOG.error("Browser konnte nicht geöffnet werden", e);
		}
	}

	/** Windows nimmt keine beliebig langen Adressen an. Ein großes Lager geht deshalb über eine kleine Datei, die sofort weiterleitet. */
	public static URI ziel(String gepackt) {
		String adresse = SEITE + "=" + gepackt;
		if (adresse.length() <= 2000) return URI.create(adresse);
		Path datei = FabricLoader.getInstance().getConfigDir().resolve(ID).resolve("hochladen.html");
		try {
			Files.createDirectories(datei.getParent());
			Files.writeString(datei, "<!doctype html><meta charset=\"utf-8\"><title>Lager wird hochgeladen</title><script>location.replace(\"" + adresse
					+ "\")</script><p><a href=\"" + adresse + "\">Weiter zu deinem Lager</a></p>\n");
			return datei.toUri();
		} catch (IOException e) {
			LOG.error("Datei zum Hochladen konnte nicht geschrieben werden", e);
			return null;
		}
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

	static String preis(double p) {
		NumberFormat f = NumberFormat.getNumberInstance(Locale.GERMANY);
		f.setMaximumFractionDigits(2);
		return f.format(p) + " $";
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
