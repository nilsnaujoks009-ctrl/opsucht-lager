package de.opsuchtlager.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import de.opsuchtlager.Kiste;
import de.opsuchtlager.Lager;
import de.opsuchtlager.LagerMod;
import de.opsuchtlager.Ort;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

/** Spielt die Mod in einem echten Minecraft durch: markieren, öffnen, zählen, kopieren, abbauen. */
public class LagerTest implements FabricClientGameTest {
	private ClientGameTestContext c;
	private TestServerContext s;
	private int gut;

	@Override
	public void runTest(ClientGameTestContext context) {
		c = context;
		try (TestSingleplayerContext sp = c.worldBuilder().adjustSettings(w -> w.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
			s = sp.getServer();
			s.runCommand("fill -8 99 -8 8 99 8 minecraft:smooth_stone");
			s.runCommand("setblock 0 100 -2 minecraft:chest[facing=south]{Items:[{Slot:0b,id:\"minecraft:oak_log\",count:64},{Slot:1b,id:\"minecraft:oak_log\",count:36},{Slot:2b,id:\"minecraft:stone\",count:10},"
					+ "{Slot:3b,id:\"minecraft:shulker_box\",count:1,components:{\"minecraft:container\":[{slot:0,item:{id:\"minecraft:diamond\",count:5}}]}},"
					+ "{Slot:4b,id:\"minecraft:diamond_sword\",count:1,components:{\"minecraft:custom_name\":\"Excalibur\"}},"
					+ "{Slot:5b,id:\"minecraft:iron_pickaxe\",count:1,components:{\"minecraft:damage\":20}}]}");
			s.runCommand("setblock 4 100 -2 minecraft:barrel[facing=up]{Items:[{Slot:0b,id:\"minecraft:glass\",count:7}]}");
			s.runCommand("setblock -4 100 -2 minecraft:chest[facing=south,type=left]{Items:[{Slot:0b,id:\"minecraft:sand\",count:20}]}");
			s.runCommand("setblock -5 100 -2 minecraft:chest[facing=south,type=right]{Items:[{Slot:0b,id:\"minecraft:sand\",count:30}]}");
			s.runCommand("setblock 0 100 4 minecraft:ender_chest[facing=north]");
			stelle(0.5, 0.5, "0.5 100.4 -1.5");
			sp.getClientWorld().waitForChunksRender();

			// Ohne Markierung zählt nichts
			oeffne();
			bild("1_offen_ohne_markierung");
			schliesse();
			pruefe("ohne Markierung wird nichts gezählt", anzahl() == 0);

			// Markieren mit K, dann öffnen
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(3);
			pruefe("K markiert die Kiste", anzahl() == 1 && kiste(0, 100, -2) != null);
			pruefe("noch nicht gezählt", kiste(0, 100, -2).zeit() == 0);
			bild("2_markiert");
			oeffne();
			bild("3_offen_markiert");
			schliesse();
			Kiste k = kiste(0, 100, -2);
			pruefe("Inhalt stimmt, auch in der Shulker-Kiste", k.waren().equals(Map.of("OAK_LOG", 100L, "STONE", 10L, "SHULKER_BOX", 1L, "DIAMOND", 5L)), k.waren());
			pruefe("Umbenanntes und Benutztes ist getrennt", k.besonderes().size() == 2 && k.besonderes().get("Excalibur") == 1L, k.besonderes());
			c.waitTicks(60);
			bild("4_hinweis");

			// Fass über den Knopf im Fenster
			stelle(4.5, 0.5, "4.5 100.5 -1.5");
			oeffne();
			c.clickScreenButton("opsucht-lager.knopf.dazu");
			c.waitTicks(3);
			bild("5_knopf");
			schliesse();
			pruefe("Knopf nimmt das Fass auf", anzahl() == 2 && summe("GLASS") == 7);

			// Doppelkiste: eine Hälfte markieren, beide zählen
			stelle(-3.5, 0.5, "-3.5 100.4 -1.5");
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(2);
			oeffne();
			schliesse();
			pruefe("Doppelkiste zählt einmal mit beiden Hälften", anzahl() == 3 && summe("SAND") == 50, summe("SAND"));
			pruefe("andere Hälfte gehört dazu", kiste(-5, 100, -2) == kiste(-4, 100, -2) && kiste(-5, 100, -2) != null);

			// Endertruhe
			stelle(0.5, 1.5, "0.5 100.4 4.5");
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(2);
			s.runCommand("item replace entity @a enderchest.0 with minecraft:emerald 3");
			oeffne();
			schliesse();
			pruefe("Endertruhe", summe("EMERALD") == 3, summe("EMERALD"));

			// Neuer Inhalt nach erneutem Öffnen
			s.runCommand("item replace block 0 100 -2 container.1 with minecraft:air");
			stelle(0.5, 0.5, "0.5 100.4 -1.5");
			pruefe("alter Stand bleibt, bis man öffnet", summe("OAK_LOG") == 100);
			oeffne();
			schliesse();
			pruefe("neuer Stand nach dem Öffnen", summe("OAK_LOG") == 64, summe("OAK_LOG"));
			pruefe("nur von Hand markierte Kisten", anzahl() == 4, anzahl());

			// Befehl und Kopieren
			c.runOnClient(mc -> mc.player.connection.sendCommand("oplager"));
			c.waitTicks(3);
			c.runOnClient(mc -> mc.player.connection.sendCommand("oplager kisten"));
			c.waitTicks(3);
			c.getInput().pressKey(GLFW.GLFW_KEY_J);
			c.waitTicks(3);
			bild("6_befehl_und_kopieren");
			String text = c.computeOnClient(mc -> LagerMod.get().lager().export());
			String ablage = c.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
			System.out.println("EXPORT " + text);
			System.out.println("ABLAGE " + (ablage.contains("opsucht-lager") ? "gefüllt" : "leer: " + ablage));
			pruefe("Kopie enthält die Waren", text.contains("\"OAK_LOG\":64") && text.contains("\"GLASS\":7") && text.contains("Excalibur"));
			pruefe("keine Koordinaten in der Kopie", !text.contains("minecraft:") && !text.contains("bloecke"));

			// Schimmer nur, wo die Kiste zu sehen ist
			c.waitTicks(200);
			stelle(0.5, 5.5, "0.5 100.4 -1.5");
			bild("7_schimmer_frei");
			s.runCommand("fill -3 100 1 3 103 1 minecraft:smooth_stone");
			c.waitTicks(20);
			bild("8_schimmer_hinter_wand");
			s.runCommand("fill -3 100 1 3 103 1 minecraft:air");

			// Datei auf der Platte
			Path datei = FabricLoader.getInstance().getConfigDir().resolve("opsucht-lager").resolve("lager.json");
			Lager neu = new Lager(datei);
			neu.lade();
			neu.server(c.computeOnClient(mc -> "einzelspieler/" + mc.getSingleplayerServer().getWorldData().getLevelName()));
			Map<String, Long> jetzt = c.computeOnClient(mc -> LagerMod.get().lager().summe(false));
			pruefe("gespeichert und wieder geladen", Files.exists(datei) && neu.kisten().size() == 4 && neu.summe(false).equals(jetzt), neu.summe(false));

			// Abbauen
			stelle(4.5, 0.5, "4.5 100.5 -1.5");
			c.getInput().holdKeyFor(o -> o.keyAttack, 2);
			c.waitTicks(40);
			pruefe("abgebautes Fass zählt nicht mehr", anzahl() == 3 && summe("GLASS") == 0, anzahl());

			// Markierung wieder lösen
			stelle(0.5, 0.5, "0.5 100.4 -1.5");
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(3);
			pruefe("K löst die Markierung", anzahl() == 2 && summe("OAK_LOG") == 0);

			// Servermenü in Kistenform darf nicht als Kiste zählen: 6 Reihen passen nicht zu einer einzelnen Kiste
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(2);
			s.runCommand("setblock 0 101 -2 minecraft:stone");
			c.getInput().pressKey(o -> o.keyUse);
			c.waitTicks(3);
			s.runOnServer(srv -> srv.getPlayerList().getPlayers().get(0).openMenu(new net.minecraft.world.SimpleMenuProvider(
					(id, inv, p) -> net.minecraft.world.inventory.ChestMenu.sixRows(id, inv, new net.minecraft.world.SimpleContainer(java.util.stream.IntStream.range(0, 54)
							.mapToObj(i -> new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_BLOCK, 64)).toArray(net.minecraft.world.item.ItemStack[]::new))),
					net.minecraft.network.chat.Component.literal("Markt"))));
			c.waitFor(mc -> mc.screen instanceof AbstractContainerScreen);
			c.waitTicks(5);
			schliesse();
			pruefe("Menü wie /markt wird nicht mitgezählt", summe("GOLD_BLOCK") == 0, summe("GOLD_BLOCK"));
			s.runCommand("setblock 0 101 -2 minecraft:air");
			c.waitTicks(5);

			// Deutsche Oberfläche
			var neuLaden = c.computeOnClient(mc -> {
				mc.getLanguageManager().setSelected("de_de");
				mc.options.languageCode = "de_de";
				return mc.reloadResourcePacks();
			});
			c.waitFor(mc -> neuLaden.isDone() && mc.getOverlay() == null, 2400);
			c.waitTicks(20);
			oeffne();
			bild("9_deutsch_offen");
			schliesse();
			c.getInput().pressKey(GLFW.GLFW_KEY_J);
			c.waitTicks(5);
			bild("10_deutsch_hinweis");
			s.runCommand("setblock 4 100 -2 minecraft:barrel[facing=up]");
			stelle(4.5, 0.5, "4.5 100.5 -1.5");
			c.getInput().pressKey(GLFW.GLFW_KEY_K);
			c.waitTicks(3);
			bild("11_deutsch_fass");
		}
		System.out.println("LAGERTEST ALLES OK, " + gut + " Prüfungen");
	}

	private void stelle(double x, double z, String ziel) {
		s.runCommand("execute as @a at @s anchored eyes run tp @s " + x + " 100 " + z + " facing " + ziel);
		c.waitTicks(10);
	}

	private void oeffne() {
		c.getInput().pressKey(o -> o.keyUse);
		c.waitFor(mc -> mc.screen instanceof AbstractContainerScreen);
		c.waitTicks(5);
	}

	private void schliesse() {
		c.runOnClient(mc -> mc.player.closeContainer());
		c.waitTicks(5);
	}

	private int anzahl() {
		return c.computeOnClient(mc -> LagerMod.get().lager().kisten().size());
	}

	private long summe(String ware) {
		return c.computeOnClient(mc -> LagerMod.get().lager().summe(false).getOrDefault(ware, 0L));
	}

	private Kiste kiste(int x, int y, int z) {
		return c.computeOnClient(mc -> LagerMod.get().lager().suche(Ort.an(mc.level, new BlockPos(x, y, z))));
	}

	private void bild(String name) {
		c.takeScreenshot(name);
	}

	private void pruefe(String was, boolean ok, Object... mehr) {
		System.out.println((ok ? "OK    " : "FEHLER ") + was + (ok || mehr.length == 0 ? "" : " -> " + mehr[0]));
		if (!ok) throw new AssertionError(was + (mehr.length == 0 ? "" : " -> " + mehr[0]));
		gut++;
	}
}
