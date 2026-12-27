package de.opsuchtlager;

import java.util.List;
import java.util.Map;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** /oplager zeigt das Lager im Chat. Der Befehl läuft nur auf dem eigenen Rechner und geht nicht an den Server. */
final class Befehle {
	private Befehle() {
	}

	static void registriere(CommandDispatcher<FabricClientCommandSource> d, LagerMod mod) {
		d.register(ClientCommandManager.literal("oplager")
				.executes(c -> uebersicht(c.getSource(), mod))
				.then(ClientCommandManager.literal("kisten").executes(c -> kisten(c.getSource(), mod)))
				.then(ClientCommandManager.literal("hochladen").executes(c -> {
					mod.hochladen();
					return 1;
				}))
				.then(ClientCommandManager.literal("browser").executes(c -> {
					c.getSource().sendFeedback(LagerMod.text(mod.lager().browserUmschalten() ? "browser.an" : "browser.aus"));
					return 1;
				}))
				.then(ClientCommandManager.literal("rahmen").executes(c -> {
					c.getSource().sendFeedback(LagerMod.text(mod.lager().rahmenUmschalten() ? "rahmen.an" : "rahmen.aus"));
					return 1;
				}))
				.then(ClientCommandManager.literal("entfernen")
						.then(ClientCommandManager.argument("nummer", IntegerArgumentType.integer(1)).executes(c -> {
							List<Kiste> l = mod.lager().kisten();
							int n = IntegerArgumentType.getInteger(c, "nummer");
							boolean ok = n <= l.size() && mod.lager().entferne(l.get(n - 1));
							mod.lager().speichereWennNoetig();
							c.getSource().sendFeedback(LagerMod.text(ok ? "entfernt" : "falsch"));
							return ok ? 1 : 0;
						})))
				.then(ClientCommandManager.literal("leeren").executes(c -> {
					c.getSource().sendFeedback(LagerMod.text("leeren.frage", mod.lager().kisten().size()));
					return 1;
				}).then(ClientCommandManager.literal("ja").executes(c -> {
					mod.lager().leere();
					c.getSource().sendFeedback(LagerMod.text("leeren.fertig"));
					return 1;
				}))));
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
		q.sendFeedback(LagerMod.text("summe", lager.kisten().size(), waren.size() + besonderes.size(), LagerMod.zahl(stueck)).withStyle(ChatFormatting.GOLD));
		waren.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(10)
				.forEach(e -> q.sendFeedback(LagerMod.text("zeile", LagerMod.zahl(e.getValue()), LagerMod.warenName(e.getKey()))));
		int rest = waren.size() + besonderes.size() - Math.min(10, waren.size());
		if (rest > 0) q.sendFeedback(LagerMod.text("mehr", rest).withStyle(ChatFormatting.GRAY));
		long offen = lager.ungeoeffnet();
		if (offen > 0) q.sendFeedback(LagerMod.text("offen", offen).withStyle(ChatFormatting.AQUA));
		return 1;
	}

	private static int kisten(FabricClientCommandSource q, LagerMod mod) {
		List<Kiste> l = mod.lager().kisten();
		if (l.isEmpty()) {
			q.sendFeedback(LagerMod.text("leer", mod.markTaste()));
			return 0;
		}
		for (int i = 0; i < l.size(); i++) {
			Kiste k = l.get(i);
			Component art = LagerMod.text(k.ender ? "kiste.ender" : k.bloecke.size() > 1 ? "kiste.doppel" : "kiste.name");
			int[] b = k.bloecke.get(0);
			String wo = b[0] + " " + b[1] + " " + b[2];
			MutableComponent zeile = k.zeit == 0 ? LagerMod.text("kiste.neu", i + 1, art, wo)
					: LagerMod.text("kiste", i + 1, art, wo, LagerMod.zahl(k.stueck()), LagerMod.vor(k.zeit));
			String befehl = "/oplager entfernen " + (i + 1);
			q.sendFeedback(zeile.append(" ").append(LagerMod.text("weg")
					.withStyle(s -> s.withColor(ChatFormatting.RED).withClickEvent(new ClickEvent.SuggestCommand(befehl)))));
		}
		return l.size();
	}
}
