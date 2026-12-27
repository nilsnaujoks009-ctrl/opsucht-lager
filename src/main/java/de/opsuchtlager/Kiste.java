package de.opsuchtlager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.core.BlockPos;

/** Eine von Hand markierte Kiste mit dem zuletzt gesehenen Inhalt. */
public final class Kiste {
	String welt = "";
	boolean ender;
	List<int[]> bloecke = new ArrayList<>();
	/** Zeitpunkt der letzten Zählung, 0 = noch nie geöffnet. */
	long zeit;
	Map<String, Long> waren = new TreeMap<>();
	Map<String, Long> besonderes = new TreeMap<>();

	void setzeOrt(Ort ort) {
		welt = ort.welt();
		ender = ort.ender();
		bloecke = new ArrayList<>();
		for (BlockPos p : ort.bloecke()) bloecke.add(new int[] {p.getX(), p.getY(), p.getZ()});
	}

	boolean trifft(Ort ort) {
		if (ender || ort.ender()) return ender && ort.ender();
		if (!welt.equals(ort.welt())) return false;
		for (BlockPos p : ort.bloecke()) if (hat(p)) return true;
		return false;
	}

	boolean hat(BlockPos p) {
		for (int[] b : bloecke) if (b[0] == p.getX() && b[1] == p.getY() && b[2] == p.getZ()) return true;
		return false;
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
