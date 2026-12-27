package de.opsuchtlager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;

/** Eine von Hand ausgewählte Kiste mit dem zuletzt gesehenen Inhalt. Listen werden immer ersetzt und nie verändert, damit im Hintergrund gespeichert werden kann. */
public final class Kiste {
	String welt = "";
	boolean ender;
	List<int[]> bloecke = List.of();
	/** Zeitpunkt der letzten Zählung, 0 = noch nie geöffnet. */
	long zeit;
	Map<String, Long> waren = Map.of();
	Map<String, Long> besonderes = Map.of();

	Kiste kopie() {
		Kiste k = new Kiste();
		k.welt = welt;
		k.ender = ender;
		k.bloecke = bloecke;
		k.zeit = zeit;
		k.waren = waren;
		k.besonderes = besonderes;
		return k;
	}

	void setzeOrt(Ort ort) {
		welt = ort.welt();
		ender = ort.ender();
		List<int[]> neu = new ArrayList<>(2);
		for (BlockPos p : ort.bloecke()) neu.add(new int[] {p.getX(), p.getY(), p.getZ()});
		bloecke = neu;
	}

	public long stueck() {
		long n = 0;
		for (long v : waren.values()) n += v;
		for (long v : besonderes.values()) n += v;
		return n;
	}

	public Map<String, Long> waren() {
		return waren;
	}

	public Map<String, Long> besonderes() {
		return besonderes;
	}

	public long zeit() {
		return zeit;
	}
}
