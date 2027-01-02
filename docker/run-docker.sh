#!/usr/bin/env bash
#
# Runs IPED in a container, in /storage. If the first argument is web or mcp, runs
# iped-web or iped-mcp; otherwise runs iped with all the arguments. See README.md.
#
#   docker/run-docker.sh -d /path/to/storage/mycase/pen.E01 -o /path/to/storage/mycase -profile fastmode --nogui
#   docker/run-docker.sh web --sources=sources.json
#   docker/run-docker.sh web -s case1 -s case2 --port=8080
#   docker/run-docker.sh mcp -s mycase
#
# To call it from any folder: ln -s "$PWD/docker/run-docker.sh" ~/.local/bin/iped
#
# IPED_STORAGE (in .env, at the root of the repository, or in the environment): host folder mounted in /storage.
# In "web" and "mcp", -s is the output folder of a processed case; repeat it for
# several. The source id is the folder name (name_2, name_3... if it repeats).
# -d and -o of iped, and -s, take host paths inside IPED_STORAGE, translated to /storage.
# Relative paths start at the current folder if it is inside IPED_STORAGE, otherwise
# at IPED_STORAGE. Container paths (/storage/...) also work.
# The container uses the network of the host: servers listen directly on its ports,
# without "-p". With --host=0.0.0.0, other machines can reach them.
# In "web" (analyzer and REST API, which also serves MCP at /mcp) and "mcp", --export-dir is a host folder,
# with the same path in the container. Default: IPED_STORAGE/IPED-exports.
# DOCKER_OPTS: extra options for "docker run", separated by spaces.

set -euo pipefail

script_dir="$(cd "$(dirname "$(realpath -- "${BASH_SOURCE[0]}")")" && pwd)"
root_dir="$(dirname "$script_dir")"
release="$root_dir/target/release"
iped="$release/iped-4.4.0-SNAPSHOT"

# A value already set in the environment takes precedence over .env
storage="${IPED_STORAGE:-}"
if [[ -z $storage && -f $root_dir/.env ]]; then
    storage="$(set +u; . "$root_dir/.env"; printf '%s' "${IPED_STORAGE:-}")"
fi
if [[ -z $storage ]]; then
    echo "ERROR: set IPED_STORAGE in $root_dir/.env, e.g. IPED_STORAGE=/path/to/storage" >&2
    exit 1
fi
if [[ $storage != /* || ! -d $storage ]]; then
    echo "ERROR: IPED_STORAGE must be the absolute path of an existing folder: $storage" >&2
    exit 1
fi

storage_real="$(realpath -- "$storage")"

# Sets container_path to the path in the container of the host path $1
to_container_path() {
    local path="$1" real
    if [[ $path == /storage || $path == /storage/* ]]; then
        container_path="$path"
        return
    fi
    if [[ $path == /* ]]; then
        real="$(realpath -m -- "$path")"
    else
        real="$(realpath -m -- "$PWD/$path")"
        if [[ $real != "$storage_real" && $real != "$storage_real"/* ]]; then
            real="$(realpath -m -- "$storage_real/$path")"
        fi
    fi
    if [[ $real != "$storage_real" && $real != "$storage_real"/* ]]; then
        echo "ERROR: path outside IPED_STORAGE ($storage), not visible in the container: $path" >&2
        exit 1
    fi
    container_path="/storage${real#"$storage_real"}"
}

# The command is iped unless the first argument names another one
case "${1:-}" in
    web | mcp) set -- "iped-$1" "${@:2}" ;;
    iped) ;;
    *) set -- iped "$@" ;;
esac

args=()
previous=""
for arg in "$@"; do
    case "$1 $previous" in
        "iped -d" | "iped -data" | "iped -o" | "iped -output" | "iped-web -s" | "iped-mcp -s")
            to_container_path "$arg"
            arg="$container_path"
            previous=""
            ;;
        *) previous="$arg" ;;
    esac
    args+=("$arg")
done
set -- "${args[@]}"

# The export folder of web and mcp keeps its host path in the container, so that
# the paths of the exported files that agents get are valid in the host
mounts=()
if [[ $1 != iped && " $* " != *" --help "* && " $* " != *" -h "* ]]; then
    export_dir="$storage_real/IPED-exports"
    args=()
    for arg in "$@"; do
        case "$arg" in
            --export-dir=/storage | --export-dir=/storage/*) export_dir="$storage_real${arg#--export-dir=/storage}" ;;
            --export-dir=*) export_dir="$(realpath -m -- "${arg#--export-dir=}")" ;;
            *) args+=("$arg") ;;
        esac
    done
    mkdir -p "$export_dir"
    mounts=(-v "$export_dir:$export_dir")
    set -- "${args[@]}" "--export-dir=$export_dir"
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

# A terminal only if there is one: iped-mcp talks over stdin/stdout, through pipes
tty=()
if [[ -t 0 && -t 1 ]]; then tty=(-t); fi

# shellcheck disable=SC2086 # DOCKER_OPTS is split on purpose
exec docker run --rm -i "${tty[@]}" ${DOCKER_OPTS:-} \
    --network host \
    -w /storage \
    --user "$(id -u):$(id -g)" \
    -v "$iped:/opt/IPED/iped" \
    -v "$release/plugins:/opt/IPED/plugins" \
    -v "$storage:/storage" \
    -v "$storage/ipedtmp:/mnt/ipedtmp" \
    "${mounts[@]}" \
    -v "$script_dir/iped:/usr/local/bin/iped:ro" \
    -v "$script_dir/iped-web:/usr/local/bin/iped-web:ro" \
    -v "$script_dir/iped-mcp:/usr/local/bin/iped-mcp:ro" \
    ipeddocker/iped:dependencies \
    "$@"
