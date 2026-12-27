#!/bin/bash
# Baut die Mod, testet sie in einem echten Minecraft und legt alles im Branch "ergebnis" ab
set -o pipefail
aus=$(mktemp -d) || exit 1
stand="$aus/stand.txt"; touch "$stand"
export LIBGL_ALWAYS_SOFTWARE=1
ende=0
schritt() {
	local n=$1; shift
	echo "::group::$n"
	if "$@" 2>&1 | tee "$aus/$n.log"; then echo "$n: gut" >> "$stand"; else echo "$n: fehler" >> "$stand"; ende=1; fi
	echo "::endgroup::"
}
schritt bauen gradle build --stacktrace --console=plain
if [ $ende = 0 ]; then
	schritt spieltest xvfb-run -a -s "-screen 0 1280x960x24" gradle runClientGameTest --stacktrace --console=plain
	schritt fertigtest xvfb-run -a -s "-screen 0 1280x960x24" gradle runFertigTest --stacktrace --console=plain
fi
for j in build/libs/opsucht-lager-*.jar; do [ -f "$j" ] && cp "$j" "$aus/" && cp "$j" "$aus/opsucht-lager.jar"; done
for d in build/run run-fertig run; do
	[ -d "$d" ] || continue
	ziel="$aus/bilder/$(echo "$d" | tr / _)"; mkdir -p "$ziel"
	find "$d" -path "*screenshots*" -name "*.png" -exec cp {} "$ziel/" \;
	find "$d" -path "*crash-reports*" -name "*.txt" -exec cp {} "$aus/" \;
done
cat "$stand"
cd "$aus" && git init -q -b ergebnis && git add -A \
	&& git -c user.name=github-actions -c user.email=github-actions@users.noreply.github.com commit -qm "Ergebnis von ${GITHUB_SHA:0:7}" \
	&& git push -qf "https://x-access-token:${TOKEN}@github.com/${GITHUB_REPOSITORY}.git" ergebnis
exit $ende
