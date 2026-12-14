#!/bin/sh
# Checks the Kore jar beside this script against the latest release on GitHub, and downloads the newer one if you want
# it, checked against GitHub's SHA-256 for it. The jar it replaces is kept as kore-<version>.jar.old, to go back to.
#
#     ./update.sh          asks before downloading
#     ./update.sh --yes    doesn't, for running it from cron or another script
#
# It needs curl or wget, and sha256sum or shasum.
cd "$(dirname "$0")" || exit 1

RELEASES=https://api.github.com/repos/KoreMC/kore/releases/latest

yes=
case "$1" in
    -y|--yes) yes=1 ;;
    '') ;;
    *) echo "update.sh takes only --yes, to update without asking"; exit 1 ;;
esac

# Gets $1 to stdout, or to the file $2.
fetch() {
    if command -v curl > /dev/null 2>&1; then
        if [ -n "$2" ]; then curl -fsSL -A kore-update -o "$2" "$1"; else curl -fsSL -A kore-update "$1"; fi
    elif command -v wget > /dev/null 2>&1; then
        wget -q -U kore-update -O "${2:--}" "$1"
    else
        echo "update.sh needs curl or wget to reach GitHub" >&2
        return 1
    fi
}

sha256() {
    if command -v sha256sum > /dev/null 2>&1; then sha256sum "$1" | cut -d ' ' -f 1
    elif command -v shasum > /dev/null 2>&1; then shasum -a 256 "$1" | cut -d ' ' -f 1
    else return 1
    fi
}

# Whether version $1 is newer than $2: by their numbers, then a release over what came before it, like 0.3.0 over
# 0.3.0-SNAPSHOT.
newer() {
    a=${1%%-*} b=${2%%-*}
    for part in 1 2 3; do
        x=$(echo "$a" | cut -d . -f "$part") y=$(echo "$b" | cut -d . -f "$part")
        [ "$x" -gt "$y" ] && return 0
        [ "$x" -lt "$y" ] && return 1
    done
    [ "$1" = "$a" ] && [ "$2" != "$b" ]
}

is_version() {
    echo "$1" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+(-.+)?$'
}

# The jar start.sh runs: the newest, if there are a few.
jar=$(ls kore-*.jar 2> /dev/null | sort -V | tail -n 1)
current=
if [ -n "$jar" ]; then
    current=${jar#kore-}
    current=${current%.jar}
    is_version "$current" || { echo "Can't tell which version $jar is"; exit 1; }
fi

if ! release=$(fetch "$RELEASES" | tr -d '\r\n'); then
    echo "Couldn't reach GitHub to see the latest release"
    exit 1
fi
field() {
    printf '%s\n' "$release" | grep -o "\"$1\": *\"[^\"]*\"" | head -n 1 | sed 's/.*"\([^"]*\)"$/\1/'
}
latest=$(field tag_name)
page=$(field html_url)
published=$(field published_at | cut -c 1-10)
asset="kore-$latest.jar"
# Each asset's fields, from its name to the next one's: its SHA-256 is among them.
digest=$(printf '%s\n' "$release" | awk '{ gsub(/"name": *"/, "\n&"); print }' | grep "^\"name\": *\"$asset\"" |
    grep -o '"digest": *"sha256:[0-9a-f]*"' | head -n 1 | grep -o '[0-9a-f]\{64\}')
if ! is_version "$latest" || ! printf '%s\n' "$release" | grep -q "\"name\": *\"$asset\""; then
    echo "The latest release, $latest, has no Kore jar to download. See $page"
    exit 1
fi

if [ -n "$current" ]; then
    echo "Installed: Kore $current"
    echo "Latest:    Kore $latest, released $published"
    if ! newer "$latest" "$current"; then
        echo
        echo "You're up to date."
        exit 0
    fi
else
    echo "There's no Kore jar here. The latest is Kore $latest."
fi

echo
echo "What's new: $page"
if [ -z "$yes" ]; then
    printf 'Download Kore %s? [y/N] ' "$latest"
    read -r answer
    case "$answer" in
        y|Y|yes|Yes|YES) ;;
        *) echo "Nothing was changed."; exit 0 ;;
    esac
fi

download="$asset.download"
trap 'rm -f "$download"' EXIT
echo "Downloading $asset..."
if ! fetch "https://github.com/KoreMC/kore/releases/download/$latest/$asset" "$download"; then
    echo "The download failed. Nothing was changed."
    exit 1
fi

# GitHub gives each release file's SHA-256: a jar that doesn't match it is thrown away.
if [ -n "$digest" ]; then
    if ! hash=$(sha256 "$download"); then
        echo "There's no sha256sum or shasum to check the download with, so it was thrown away. Nothing was changed."
        exit 1
    fi
    if [ "$hash" != "$digest" ]; then
        echo "The download doesn't match GitHub's SHA-256 for it, so it was thrown away. Nothing was changed."
        exit 1
    fi
    echo "Checked against GitHub's SHA-256."
fi

if [ -n "$jar" ]; then
    rm -f kore-*.jar.old
    mv "$jar" "$jar.old" || { echo "Couldn't move $jar aside. Nothing was changed."; exit 1; }
fi
mv "$download" "$asset" || exit 1
trap - EXIT

echo
echo "Updated to Kore $latest. start.sh runs it."
[ -n "$jar" ] && echo "Kore $current is kept as $jar.old: to go back, delete $asset and take .old off its name."
# A running server goes on with the jar it started with, until it's restarted.
if command -v pgrep > /dev/null 2>&1 && pgrep -f "java .*kore-.*\.jar" > /dev/null 2>&1; then
    echo "A Kore server is running: restart it to run $latest."
fi
exit 0
