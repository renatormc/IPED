#!/usr/bin/env bash
#
# Useful commands for developing IPED (Linux version of manage.ps1).
#
# Usage: ./manage.sh <command> [options]
#
# Commands:
#   env                       Check Java 25 + JavaFX, JAVA_HOME and git
#   build   [-Clean] [-Tests] Full build (generates target/release), the web analyzer included
#   quick   <modules...>      Rebuild only the given modules + iped-app (offline, no tests); with
#                             web, the web analyzer is built first
#   deps    <modules...>      Rebuild the given modules + all modules depending on them
#   test    <module> [-Test <Class[#method]>]
#                             Run the tests of a module (optionally a single class/method)
#   process -Evidence <path> -Output <dir> [-Jdwp] [-Port 5005] [-- extra iped args]
#                             Process evidence using the snapshot in target/release
#   analyze -Output <dir> [-Jdwp] [-Port 5005]
#                             Open the analysis app of a processed case
#   webapi  (-Output <dir> | -Sources <json|url>) [-ApiHost 127.0.0.1] [-ApiPort 8080] [-Jdwp] [-Port 5005]
#                             Serve the web API of processed case(s), using the snapshot in target/release
#   web     (same options as webapi) [-ExportDir <dir>]
#                             Serve the web analyzer at /, the REST API with Swagger UI at /docs and MCP
#                             for AI agents at /mcp (module iped-web)
#   mcp     [-Output <dir>] [-ExportDir <dir>] [-Print]
#                             Open the window that sets up a case folder for Claude Code, opencode
#                             or Antigravity with the MCP server (iped-web); -Print prints the
#                             setup as text instead
#   front   [-ApiPort 8080]   Develop the web analyzer (iped-web/frontend, Vite) against a running 'web' server
#   front build               Build the web analyzer into iped-web/frontend/dist
#   release                   Open the snapshot folder in the file manager
#   clean                     Delete the build outputs (mvnw clean)
#   help                      Show this help
#
# Options are the same as in manage.ps1. They are case-insensitive and also
# accept two dashes: -Output, -output and --output are equivalent.
#
# Module names can be given with or without the "iped-" prefix:
#   ./manage.sh quick parsers engine
#
# -Jdwp starts IPED with the Java debug agent connecting to Eclipse, which must
# already be listening ("Remote Java Application", Socket Listen, connection
# limit 2). See ECLIPSE.md.

set -euo pipefail

ROOT="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"

CLEAN=false TESTS=false JDWP=false PRINT=false
TEST='' EVIDENCE='' OUTPUT='' SOURCES='' EXPORT_DIR=''
PORT=5005 API_HOST=127.0.0.1 API_PORT=8080
REST=()     # positional arguments and everything after --
MODULES=()  # set by resolve_modules
LAUNCH=()   # set by set_launch

color() { # <code> <message>
    if [[ -t 1 ]]; then printf '\033[%sm%s\033[0m\n' "$1" "$2"; else printf '%s\n' "$2"; fi
}
step() { color 36 "==> $*"; }
fail() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

show_help() { sed -n '3,/^$/{s/^# \{0,1\}//;p}' "$ROOT/manage.sh"; }

parse_args() {
    local opt
    while (($#)); do
        if [[ $1 == -- ]]; then
            shift
            REST+=("$@")
            return
        fi
        if [[ $1 != -* ]]; then
            REST+=("$1")
            shift
            continue
        fi
        opt="${1#-}"; opt="${opt#-}"; opt="${opt,,}"
        case "$opt" in
            clean) CLEAN=true; shift; continue ;;
            tests) TESTS=true; shift; continue ;;
            jdwp)  JDWP=true; shift; continue ;;
            print) PRINT=true; shift; continue ;;
            test|evidence|output|port|sources|apihost|apiport|exportdir) ;;
            *) fail "Unknown option: $1 (put extra arguments for IPED after --)" ;;
        esac
        [[ $# -ge 2 && -n $2 ]] || fail "Missing value for $1"
        case "$opt" in
            test)      TEST="$2" ;;
            evidence)  EVIDENCE="$2" ;;
            output)    OUTPUT="$2" ;;
            port)      PORT="$2" ;;
            sources)   SOURCES="$2" ;;
            apihost)   API_HOST="$2" ;;
            apiport)   API_PORT="$2" ;;
            exportdir) EXPORT_DIR="$2" ;;
        esac
        shift 2
    done
    [[ $PORT =~ ^[0-9]+$ ]] || fail "Invalid -Port: $PORT"
    [[ $API_PORT =~ ^[0-9]+$ ]] || fail "Invalid -ApiPort: $API_PORT"
}

iped_version() {
    # The first <version> after the artifactId of the root project
    sed -n '/<artifactId>iped-parent</,/<version>/s:.*<version>\(.*\)</version>.*:\1:p' "$ROOT/pom.xml"
}

release_dir() { printf '%s\n' "$ROOT/target/release/iped-$(iped_version)"; }

java_version() { # <java home>: read from the JDK "release" file
    local v=''
    if [[ -f $1/release ]]; then v="$(sed -n 's/^JAVA_VERSION="\{0,1\}\([^"]*\).*/\1/p' "$1/release")"; fi
    printf '%s\n' "${v:-unknown}"
}

javafx_count() { # <java home>
    "$1/bin/java" --list-modules 2>/dev/null | grep -c '^javafx\.' || true
}

# Sets JAVA_HOME for this run if it is missing: looks for a JDK 25, preferring one with
# JavaFX (Liberica Full), then the java of the PATH.
init_java() {
    if [[ -z ${JAVA_HOME:-} || ! -x $JAVA_HOME/bin/java ]]; then
        local dir first='' full='' path_home=''
        if command -v java >/dev/null; then
            # Ask the JVM: java may be a shim (asdf, mise, jenv) instead of a link
            path_home="$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java\.home = //p' || true)"
        fi
        for dir in "$path_home" /usr/lib/jvm/* /opt/* "$HOME"/.sdkman/candidates/java/* \
            "$HOME"/.asdf/installs/java/* "$HOME"/.local/share/mise/installs/java/* "$HOME"/.jdks/*; do
            [[ -x $dir/bin/java && -x $dir/bin/javac && $(java_version "$dir") =~ ^25(\.|$) ]] || continue
            [[ -n $first ]] || first="$dir"
            if [[ $(javafx_count "$dir") != 0 ]]; then full="$dir"; break; fi
        done
        export JAVA_HOME="${full:-$first}"
        [[ -n $JAVA_HOME ]] ||
            fail "JAVA_HOME is not set and no JDK 25 was found. Install Liberica JDK 25 Full: https://bell-sw.com/pages/downloads/"
        color 33 "JAVA_HOME not set, using $JAVA_HOME for this run"
    fi
    export JAVA_HOME
    export PATH="$JAVA_HOME/bin:$PATH"
    JAVA="$JAVA_HOME/bin/java"
}

resolve_modules() {
    local n names=()
    IFS=', ' read -r -a names <<<"${REST[*]}"
    ((${#names[@]})) || fail "Give at least one module, e.g. parsers, engine, app"
    for n in "${names[@]}"; do
        [[ -n $n ]] || continue
        [[ $n == iped-* ]] || n="iped-$n"
        [[ -f $ROOT/$n/pom.xml ]] || fail "Unknown module: $n"
        MODULES+=("$n")
    done
    ((${#MODULES[@]})) || fail "Give at least one module, e.g. parsers, engine, app"
}

join_modules() { local IFS=,; printf '%s\n' "${MODULES[*]}"; }

mvn_run() {
    init_java
    step "mvnw $*"
    local code=0
    (cd "$ROOT" && ./mvnw "$@") || code=$?
    ((code == 0)) || fail "Maven failed (exit code $code)"
}

# Runs java in the given folder, replacing this script: Ctrl+C and the exit code are java's.
java_exec() { # <dir> <args...>
    local dir="$1"
    shift
    if $JDWP; then
        set -- "-agentlib:jdwp=transport=dt_socket,server=n,suspend=n,address=$PORT" "$@"
    fi
    step "java $*"
    cd "$dir"
    exec "$JAVA" "$@"
}

# Java runs in the snapshot folder, so relative paths are made absolute first
abs_path() { realpath -ms -- "$1"; }

web_jar() { printf '%s\n' "$(release_dir)/lib/iped-web.jar"; }

# Sets LAUNCH to the java arguments that run a server jar of the snapshot. The Sleuthkit jar
# of the system goes first in the classpath, if there is one: the one of IPED has no Linux library.
set_launch() { # <jar> <main class>
    local tsk
    tsk="$(sed -n 's/^tskJarPath *= *//p' "$(release_dir)/LocalConfig.txt" 2>/dev/null | tr -d '\r' | head -n 1)" || tsk=''
    if [[ ! -f $tsk ]]; then tsk="$(compgen -G '/usr/share/java/sleuthkit-[0-9]*.jar' | head -n 1)" || tsk=''; fi
    if [[ -n $tsk ]]; then LAUNCH=(-cp "$tsk:$1" "$2"); else LAUNCH=(-jar "$1"); fi
}

require_jar() { [[ -f $1 ]] || fail "Snapshot not found: $1 (run: ./manage.sh build)"; }

require_case() { [[ -d $1/iped/index ]] || fail "Not a processed case: $1/iped/index not found"; }

json_string() {
    local s="$1"
    s="${s//\\/\\\\}"
    s="${s//\"/\\\"}"
    s="${s//$'\t'/\\t}"
    s="${s//$'\n'/\\n}"
    printf '"%s"' "$s"
}

json_array() {
    local sep='' s
    printf '['
    for s in "$@"; do
        printf '%s' "$sep"
        json_string "$s"
        sep=', '
    done
    printf ']'
}

cmd_env() {
    init_java
    local ok=true version fx rel
    echo "JAVA_HOME : $JAVA_HOME"
    version="$(java_version "$JAVA_HOME")"
    echo "Java      : $version"
    if [[ ! $version =~ ^25(\.|$) ]]; then color 31 "  Java 25 is required"; ok=false; fi
    fx="$(javafx_count "$JAVA_HOME")"
    if [[ $fx != 0 ]]; then
        echo "JavaFX    : OK ($fx modules)"
    else
        color 31 "JavaFX    : MISSING - install the 'Full JDK' package of Liberica"
        ok=false
    fi
    if command -v git >/dev/null; then
        echo "Git       : $(git --version)"
    else
        color 31 "Git       : MISSING"
        ok=false
    fi
    echo "Version   : $(iped_version)"
    rel="$(release_dir)"
    if [[ -d $rel ]]; then
        echo "Snapshot  : $rel"
    else
        color 33 "Snapshot  : not built yet (run: ./manage.sh build)"
    fi
    $ok
}

# Builds the web analyzer into iped-web/frontend/dist, which the iped-web jar serves at /.
build_frontend() {
    command -v npm >/dev/null || fail "npm not found: install Node.js (https://nodejs.org); the web analyzer is built with it"
    (
        cd "$ROOT/iped-web/frontend" || exit 1
        if [[ ! -d node_modules ]]; then
            step "npm install (iped-web/frontend)"
            npm install || fail "npm install failed"
        fi
        step "npm run build (iped-web/frontend)"
        npm run build || fail "build of the web analyzer failed"
    ) || exit 1
}

cmd_build() {
    build_frontend
    local a=()
    if $CLEAN; then a+=(clean); fi
    a+=(install)
    if ! $TESTS; then a+=(-DskipTests); fi
    mvn_run "${a[@]}"
    color 32 "Snapshot: $(release_dir)"
}

cmd_quick() {
    resolve_modules
    # iped-app assembles target/release, so it is always rebuilt
    [[ " ${MODULES[*]} " == *' iped-app '* ]] || MODULES+=(iped-app)
    if [[ " ${MODULES[*]} " == *' iped-web '* ]]; then build_frontend; fi
    mvn_run install -o -DskipTests -pl "$(join_modules)"
}

cmd_deps() {
    resolve_modules
    mvn_run install -o -DskipTests -pl "$(join_modules)" -amd
}

cmd_test() {
    resolve_modules
    local a=(test -o -pl "$(join_modules)")
    if [[ -n $TEST ]]; then a+=("-Dtest=$TEST" -Dsurefire.failIfNoSpecifiedTests=false); fi
    mvn_run "${a[@]}"
}

cmd_process() {
    [[ -n $EVIDENCE ]] || fail "Missing -Evidence <path>"
    [[ -n $OUTPUT ]] || fail "Missing -Output <dir>"
    init_java
    local rel
    rel="$(release_dir)"
    require_jar "$rel/iped.jar"
    java_exec "$rel" -jar "$rel/iped.jar" -d "$(abs_path "$EVIDENCE")" -o "$(abs_path "$OUTPUT")" "${REST[@]}"
}

cmd_analyze() {
    [[ -n $OUTPUT ]] || fail "Missing -Output <case dir>"
    init_java
    local jar
    jar="$(abs_path "$OUTPUT")/iped/lib/iped-search-app.jar"
    [[ -f $jar ]] || fail "Not a processed case: $jar not found"
    java_exec "$PWD" -jar "$jar" "${REST[@]}"
}

# Serves processed case(s) with one of the API servers of the snapshot:
# iped-webapi.jar (original web API) or iped-web (web analyzer, REST API with Swagger UI and MCP).
cmd_webapi() { # <jar> <main class> <page>
    [[ -n $OUTPUT || -n $SOURCES ]] || fail "Missing -Output <case dir> or -Sources <json file|url>"
    [[ -z $OUTPUT || -z $SOURCES ]] || fail "Use -Output or -Sources, not both"
    if [[ -n $EXPORT_DIR ]]; then
        [[ $2 == iped.web.Main ]] || fail "-ExportDir is an option of web and mcp"
        REST=("--export-dir=$(abs_path "$EXPORT_DIR")" "${REST[@]}")
    fi
    init_java
    local rel jar case_dir id
    rel="$(release_dir)"
    jar="$1"
    require_jar "$jar"

    if [[ -n $OUTPUT ]]; then
        case_dir="$(abs_path "$OUTPUT")"
        require_case "$case_dir"
        # The web API reads its cases from a JSON list: [{"id": ..., "path": ...}]
        id="$(basename "$case_dir")"
        SOURCES="${XDG_RUNTIME_DIR:-${TMPDIR:-/tmp}}/iped-webapi-sources-$id.json"
        printf '[{"id": %s, "path": %s}]\n' "$(json_string "$id")" "$(json_string "$case_dir")" >"$SOURCES"
        echo "Sources   : $SOURCES (source id: $id)"
    elif [[ -f $SOURCES ]]; then
        SOURCES="$(abs_path "$SOURCES")"
    fi

    color 32 "Open      : http://$API_HOST:$API_PORT$3"
    echo "Press Ctrl+C to stop the server."
    set_launch "$jar" "$2"
    java_exec "$rel" "${LAUNCH[@]}" "--sources=$SOURCES" "--host=$API_HOST" "--port=$API_PORT" "${REST[@]}"
}

# The web analyzer (iped-web/frontend): a React + Vite client of the 'web' server.
cmd_front() {
    if [[ " ${REST[*]} " == *' build '* ]]; then
        build_frontend
        return
    fi
    command -v npm >/dev/null || fail "npm not found: install Node.js (https://nodejs.org)"
    cd "$ROOT/iped-web/frontend"
    if [[ ! -d node_modules ]]; then
        step "npm install"
        npm install || fail "npm install failed"
    fi
    export IPED_API="http://$API_HOST:$API_PORT"
    step "npm run dev (API: $IPED_API)"
    color 33 "Start the API first in another terminal: ./manage.sh web -Output <case> -ApiPort $API_PORT"
    exec npm run dev
}

# The MCP server (iped-web) is started by the AI agent's client, over stdio. This opens
# its setup window (iped-web mcp --gui), which writes the agent's configuration in the folder of
# a case, or with -Print prints the command line and the client configuration.
cmd_mcp() {
    init_java
    local jar case_dir log quoted args
    jar="$(web_jar)"
    require_jar "$jar"
    set_launch "$jar" iped.web.Main
    args=("${LAUNCH[@]}" mcp)
    if [[ -n $OUTPUT ]]; then
        case_dir="$(abs_path "$OUTPUT")"
        require_case "$case_dir"
        args+=("--case=$case_dir")
    fi
    if [[ -n $EXPORT_DIR ]]; then args+=("--export-dir=$(abs_path "$EXPORT_DIR")"); fi

    if ! $PRINT; then
        [[ -n ${DISPLAY:-} ]] || fail "No graphical display (DISPLAY is not set): use -Print"
        # Detached: the window stays open after this script and its terminal end
        log="${XDG_RUNTIME_DIR:-${TMPDIR:-/tmp}}/iped-mcp-gui.log"
        step "Opening the IPED Web window (log: $log)"
        nohup "$JAVA" "${args[@]}" --gui </dev/null >"$log" 2>&1 &
        return
    fi

    printf -v quoted '%q ' "$JAVA" "${args[@]}"
    quoted="${quoted% }"
    step "Command (the client starts it; it talks MCP on stdin/stdout)"
    printf '%s\n' "$quoted"
    if [[ -z $OUTPUT ]]; then
        color 33 "No -Output: the agent opens a case with the open_case tool (give it the case folder)."
    fi

    step "Claude Code (run in the folder of your project, or add --scope user)"
    printf '%s\n' "claude mcp add iped -- $quoted"

    step 'opencode (opencode.json, key "mcp")'
    cat <<JSON
{
  "\$schema": "https://opencode.ai/config.json",
  "mcp": {
    "iped": {
      "type": "local",
      "command": $(json_array "$JAVA" "${args[@]}"),
      "enabled": true
    }
  }
}
JSON

    step "Claude Desktop, Cursor, VS Code... (mcpServers)"
    cat <<JSON
{
  "mcpServers": {
    "iped": {
      "command": $(json_string "$JAVA"),
      "args": $(json_array "${args[@]}")
    }
  }
}
JSON
}

cmd_release() {
    local rel
    rel="$(release_dir)"
    [[ -d $rel ]] || fail "Snapshot not built yet: $rel"
    command -v xdg-open >/dev/null || fail "xdg-open not found. Snapshot folder: $rel"
    xdg-open "$rel"
}

COMMAND="${1:-help}"
if (($#)); then shift; fi
COMMAND="${COMMAND,,}"
case "$COMMAND" in
    help|-h|-help|--help) show_help; exit 0 ;;
esac
parse_args "$@"

case "$COMMAND" in
    env)     cmd_env ;;
    build)   cmd_build ;;
    quick)   cmd_quick ;;
    deps)    cmd_deps ;;
    test)    cmd_test ;;
    process) cmd_process ;;
    analyze) cmd_analyze ;;
    webapi)  cmd_webapi "$(release_dir)/lib/iped-webapi.jar" iped.engine.webapi.Main /swagger.json ;;
    web)     cmd_webapi "$(web_jar)" iped.web.Main / ;;
    mcp)     cmd_mcp ;;
    front)   cmd_front ;;
    release) cmd_release ;;
    clean)   mvn_run clean ;;
    *)       color 31 "Unknown command: $COMMAND"; show_help; exit 1 ;;
esac
