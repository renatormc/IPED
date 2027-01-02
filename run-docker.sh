#!/usr/bin/env bash
#
# Runs a command in the IPED container, in /storage. Without a command, opens a shell.
#
#   ./run-docker.sh iped -d mycase/pen.E01 -o mycase -profile fastmode --nogui
#   DOCKER_OPTS="-p 127.0.0.1:8080:8080" ./run-docker.sh iped-rest --sources=sources.json --host=0.0.0.0
#   ./run-docker.sh iped-mcp --case=mycase
#
# IPED_STORAGE (in .env or in the environment): host folder mounted in /storage.
# DOCKER_OPTS: extra options for "docker run", separated by spaces.

set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")"
release="$PWD/target/release"
iped="$release/iped-4.4.0-SNAPSHOT"

# A value already set in the environment takes precedence over .env
storage="${IPED_STORAGE:-}"
if [[ -z $storage && -f .env ]]; then
    storage="$(set +u; . ./.env; printf '%s' "${IPED_STORAGE:-}")"
fi
if [[ -z $storage ]]; then
    echo "ERROR: set IPED_STORAGE in $PWD/.env, e.g. IPED_STORAGE=/path/to/storage" >&2
    exit 1
fi
if [[ $storage != /* || ! -d $storage ]]; then
    echo "ERROR: IPED_STORAGE must be the absolute path of an existing folder: $storage" >&2
    exit 1
fi

mkdir -p "$storage/ipedtmp"

sed -i \
    -e 's|^locale =.*|locale = pt-BR|' \
    -e 's|^indexTemp =.*|indexTemp = /mnt/ipedtmp|' \
    -e 's|^indexTempOnSSD =.*|indexTempOnSSD = true|' \
    -e 's|^outputOnSSD =.*|outputOnSSD = false|' \
    -e 's|^numThreads =.*|numThreads = 8|' \
    -e 's|^#\?tskJarPath =.*|tskJarPath = /usr/share/java/sleuthkit-4.15.0.jar|' \
    -e 's|^hashesDB =|#hashesDB =|' \
    "$iped/LocalConfig.txt"

sed -i -e 's|"phone-region":.*|"phone-region":"BR",|' "$iped/conf/GraphConfig.json"

if (($# == 0)); then set -- bash; fi

# A terminal only if there is one: iped-mcp talks over stdin/stdout, through pipes
tty=()
if [[ -t 0 && -t 1 ]]; then tty=(-t); fi

# shellcheck disable=SC2086 # DOCKER_OPTS is split on purpose
exec docker run --rm -i "${tty[@]}" ${DOCKER_OPTS:-} \
    -w /storage \
    --user "$(id -u):$(id -g)" \
    -v "$iped:/opt/IPED/iped" \
    -v "$release/plugins:/opt/IPED/plugins" \
    -v "$storage:/storage" \
    -v "$storage/ipedtmp:/mnt/ipedtmp" \
    -v "$PWD/docker/iped:/usr/local/bin/iped:ro" \
    -v "$PWD/docker/iped-rest:/usr/local/bin/iped-rest:ro" \
    -v "$PWD/docker/iped-mcp:/usr/local/bin/iped-mcp:ro" \
    ipeddocker/iped:dependencies \
    "$@"
