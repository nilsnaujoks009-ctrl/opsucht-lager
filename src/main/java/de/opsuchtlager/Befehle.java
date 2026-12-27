package de.opsuchtlager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** /oplager zeigt das Lager im Chat. Der Befehl läuft nur auf dem eigenen Rechner und geht nicht an den Server. */
final class Befehle {
	private static final String[] PFEILE = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	private record Fund(Kiste kiste, String was, long menge, double weite) {
	}

	private Befehle() {
	}

	static void registriere(CommandDispatcher<FabricClientCommandSource> d, LagerMod mod) {
		var wurzel = ClientCommandManager.literal("oplager")
				.executes(c -> uebersicht(c.getSource(), mod))
				.then(ClientCommandManager.literal("kisten").executes(c -> kisten(c.getSource(), mod)))
				.then(ClientCommandManager.literal("suche").then(ClientCommandManager.argument("was", StringArgumentType.greedyString())
						.executes(c -> suche(c.getSource(), mod, StringArgumentType.getString(c, "was")))))
				.then(ClientCommandManager.literal("auftraege").executes(c -> auftraege(c.getSource(), mod))
						.then(ClientCommandManager.literal("weg").then(ClientCommandManager.argument("nummer", IntegerArgumentType.integer(1)).executes(c -> {
							List<Auftragsbuch.Auftrag> l = mod.lager().auftraege().liste();
							int n = IntegerArgumentType.getInteger(c, "nummer");
							boolean ok = n <= l.size();
							if (ok) mod.lager().auftraege().entferne(l.get(n - 1));
							mod.lager().merke();
							c.getSource().sendFeedback(LagerMod.text(ok ? "auftrag.weg" : "falsch"));
							return ok ? 1 : 0;
						})))
						.then(ClientCommandManager.literal("leeren").executes(c -> {
							mod.lager().auftraege().leere();
							mod.lager().merke();
							c.getSource().sendFeedback(LagerMod.text("auftrag.leer"));
							return 1;
						})))
				.then(ClientCommandManager.literal("tipps").executes(c -> {
					c.getSource().sendFeedback(LagerMod.text("tipps.sucht"));
					mod.tippsJetzt();
					return 1;
				}))
				.then(ClientCommandManager.literal("hochladen").executes(c -> {
					mod.hochladen();
					return 1;
				}))
				.then(ClientCommandManager.literal("entfernen")
						.then(ClientCommandManager.argument("nummer", IntegerArgumentType.integer(1)).executes(c -> {
							List<Kiste> l = mod.lager().kisten();
							int n = IntegerArgumentType.getInteger(c, "nummer");
							boolean ok = n <= l.size() && mod.lager().entferne(l.get(n - 1));
							c.getSource().sendFeedback(LagerMod.text(ok ? "entfernt" : "falsch"));
							return ok ? 1 : 0;
						})))
				.then(ClientCommandManager.literal("leeren").executes(c -> {
					c.getSource().sendFeedback(LagerMod.text("leeren.frage", LagerMod.zahl(mod.lager().kisten().size())));
					return 1;
				}).then(ClientCommandManager.literal("ja").executes(c -> {
					mod.lager().leere();
					c.getSource().sendFeedback(LagerMod.text("leeren.fertig"));
					return 1;
				})));
		var schalter = ClientCommandManager.literal("schalter");
		for (String s : new String[] {"rahmen", "browser", "schnell", "melden", "tipps"}) schalter.then(ClientCommandManager.literal(s).executes(c -> {
			boolean an = mod.lager().schalte(s);
			c.getSource().sendFeedback(LagerMod.text("schalter." + s + (an ? ".an" : ".aus")));
			return 1;
		}));
		d.register(wurzel.then(schalter));
	}

	private static int uebersicht(FabricClientCommandSource q, LagerMod mod) {
		Lager lager = mod.lager();
		if (lager.kisten().isEmpty()) {
			q.sendFeedback(LagerMod.text("leer", mod.markTaste()));
			return 0;
		}
		Map<String, Long> waren = lager.summe(false);
		Map<String, Long> besonderes = lager.summe(true);
		long stueck = lager.kisten().stream().mapToLong(Kiste::stueck).sum();
		q.sendFeedback(LagerMod.text("summe", LagerMod.zahl(lager.kisten().size()), waren.size() + besonderes.size(), LagerMod.zahl(stueck)).withStyle(ChatFormatting.GOLD));
		waren.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(10)
				.forEach(e -> q.sendFeedback(LagerMod.text("zeile", LagerMod.zahl(e.getValue()), Namen.name(e.getKey()))));
		int rest = waren.size() + besonderes.size() - Math.min(10, waren.size());
		if (rest > 0) q.sendFeedback(LagerMod.text("mehr", rest).withStyle(ChatFormatting.GRAY));
		long offen = lager.ungeoeffnet();
		if (offen > 0) q.sendFeedback(LagerMod.text("offen", LagerMod.zahl(offen)).withStyle(ChatFormatting.AQUA));
		return 1;
	}

	/** Die zehn nächsten Kisten, bei tausenden wäre die ganze Liste unbrauchbar. */
	private static int kisten(FabricClientCommandSource q, LagerMod mod) {
		List<Kiste> l = mod.lager().kisten();
		if (l.isEmpty()) {
			q.sendFeedback(LagerMod.text("leer", mod.markTaste()));
			return 0;
		}
		List<Integer> nr = new ArrayList<>();
		for (int i = 0; i < l.size(); i++) nr.add(i);
		nr.sort((a, b) -> Double.compare(weite(q.getPlayer(), l.get(a)), weite(q.getPlayer(), l.get(b))));
		if (l.size() > 10) q.sendFeedback(LagerMod.text("naechste", LagerMod.zahl(l.size())).withStyle(ChatFormatting.GOLD));
		for (int i : nr.subList(0, Math.min(10, nr.size()))) {
			Kiste k = l.get(i);
			Component art = LagerMod.text(k.ender ? "kiste.ender" : k.bloecke.size() > 1 ? "kiste.doppel" : "kiste.name");
			MutableComponent zeile = k.zeit == 0 ? LagerMod.text("kiste.neu", i + 1, art, ort(k))
					: LagerMod.text("kiste", i + 1, art, ort(k), LagerMod.zahl(k.stueck()), LagerMod.vor(k.zeit));
			q.sendFeedback(zeile.append(" ").append(weg("/oplager entfernen " + (i + 1))));
		}
		return l.size();
	}

	private static int suche(FabricClientCommandSource q, LagerMod mod, String text) {
		String s = text.strip().toLowerCase(Locale.ROOT);
		List<Fund> funde = new ArrayList<>();
		Set<Kiste> treffer = new HashSet<>();
		long summe = 0;
		for (Kiste k : mod.lager().kisten()) {
			String was = null;
			long n = 0;
			long meist = 0;
			for (Map.Entry<String, Long> e : k.waren.entrySet()) if (Namen.passt(e.getKey(), s)) {
				n += e.getValue();
				if (e.getValue() > meist) was = Namen.name(e.getKey());
				meist = Math.max(meist, e.getValue());
			}
			for (Map.Entry<String, Long> e : k.besonderes.entrySet()) if (e.getKey().toLowerCase(Locale.ROOT).contains(s)) {
				n += e.getValue();
				if (e.getValue() > meist) was = e.getKey();
				meist = Math.max(meist, e.getValue());
			}
			if (n == 0) continue;
			summe += n;
			treffer.add(k);
			funde.add(new Fund(k, was, n, weite(q.getPlayer(), k)));
		}
		mod.zeige(treffer);
		if (funde.isEmpty()) {
			q.sendFeedback(LagerMod.text("suche.nichts", text));
			return 0;
		}
		funde.sort((a, b) -> Double.compare(a.weite, b.weite));
		q.sendFeedback(LagerMod.text("suche", text, LagerMod.zahl(summe), LagerMod.zahl(funde.size())).withStyle(ChatFormatting.LIGHT_PURPLE));
		for (Fund f : funde.subList(0, Math.min(8, funde.size()))) q.sendFeedback(f.weite < 1e8
				? LagerMod.text("suche.zeile", LagerMod.zahl(f.menge), f.was, ort(f.kiste), LagerMod.zahl(Math.round(f.weite)), pfeil(q.getPlayer(), f.kiste))
				: LagerMod.text("suche.fern", LagerMod.zahl(f.menge), f.was, ort(f.kiste)));
		return funde.size();
	}

	private static int auftraege(FabricClientCommandSource q, LagerMod mod) {
		Auftragsbuch b = mod.lager().auftraege();
		if (b.liste().isEmpty()) {
			q.sendFeedback(LagerMod.text("auftrag.keine"));
			return 0;
		}
		for (int i = 0; i < b.liste().size(); i++) {
			Auftragsbuch.Auftrag a = b.liste().get(i);
			double[] p = a.material == null ? null : mod.preise().get(a.material);
			double bestes = p == null ? Double.NaN : a.verkauf ? p[1] : p[0];
			boolean vorne = Double.isNaN(bestes) || (a.verkauf ? bestes >= a.preis - 0.001 : bestes <= a.preis + 0.001);
			MutableComponent z = LagerMod.text(a.verkauf ? "auftrag.v" : "auftrag.k", i + 1, LagerMod.zahl(a.rest), a.ware, LagerMod.preis(a.preis)).append(" ")
					.append(a.fertig ? LagerMod.text("auftrag.fertig").withStyle(ChatFormatting.GREEN) : Double.isNaN(bestes) ? LagerMod.text("auftrag.unbekannt").withStyle(ChatFormatting.GRAY)
							: vorne ? LagerMod.text("auftrag.vorne").withStyle(ChatFormatting.GREEN) : LagerMod.text("auftrag.hinten", LagerMod.preis(bestes)).withStyle(ChatFormatting.GOLD));
			q.sendFeedback(z.append(" ").append(weg("/oplager auftraege weg " + (i + 1))));
		}
		if (b.unklar() > 0) q.sendFeedback(LagerMod.text("auftrag.unklar", b.unklar()).withStyle(ChatFormatting.GREEN));
		return b.liste().size();
	}

	private static Component weg(String befehl) {
		return LagerMod.text("weg").withStyle(s -> s.withColor(ChatFormatting.RED).withClickEvent(new ClickEvent.SuggestCommand(befehl)));
	}

	private static String ort(Kiste k) {
		if (k.bloecke.isEmpty()) return "";
		int[] b = k.bloecke.get(0);
		return b[0] + " " + b[1] + " " + b[2];
	}

	private static double weite(LocalPlayer p, Kiste k) {
		if (k.bloecke.isEmpty() || !k.welt.equals(p.level().dimension().identifier().toString())) return 1e9;
		int[] b = k.bloecke.get(0);
		return Math.sqrt(p.distanceToSqr(b[0] + 0.5, b[1] + 0.5, b[2] + 0.5));
	}

	/** Richtung zur Kiste, vom Blick des Spielers aus. */
	private static String pfeil(LocalPlayer p, Kiste k) {
		int[] b = k.bloecke.get(0);
		double ziel = Math.toDegrees(Math.atan2(-(b[0] + 0.5 - p.getX()), b[2] + 0.5 - p.getZ()));
		double w = ((ziel - p.getYRot()) % 360 + 360) % 360;
		return PFEILE[(int) Math.round(w / 45) % 8];
	}
}
