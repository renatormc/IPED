# IPED in Docker

Runs the IPED built in this repository inside a container that already has its
dependencies (Java, Sleuthkit, Python...), so they don't have to be installed
in the host.

| File | What it is |
|---|---|
| `run-docker.sh` | The command to use, in the host: starts the container and runs IPED in it |
| `iped`, `iped-web`, `iped-mcp` | Small scripts that `run-docker.sh` mounts in the container; each one starts a jar |

## Setup

1. Build IPED: `./manage.sh build` (creates `target/release`).
2. Copy `.env.example` to `.env`, both at the root of the repository, and set
   `IPED_STORAGE`: the host folder with the evidence and the cases. Only files
   inside it are visible in the container.
3. Optional: link the script, to call it as `iped` from any folder.

```bash
ln -s "$PWD/docker/run-docker.sh" ~/.local/bin/iped
```

The examples below use this link. Without it, use `docker/run-docker.sh`.

## Commands

The first argument chooses what runs:

| Command | Runs |
|---|---|
| `iped <options>` | IPED processing (`iped.jar`) |
| `iped web <options>` | The server of [iped-web](../iped-web/README.md): web analyzer, REST API and MCP |
| `iped mcp <options>` | Only the MCP server, over stdin/stdout, started by an AI agent |

```bash
# process an image
iped -d pen.E01 -o pen --nogui

# open the case in the browser: http://127.0.0.1:8080/
iped web -s pen

# several cases, another port
iped web -s case1 -s case2 --port=9090

# connect an AI agent to the running server
claude mcp add --transport http iped http://127.0.0.1:8080/mcp
```

`-s` is the output folder of a processed case (the one with `iped` inside). The
id of the case is the folder name; if it repeats, the next ones get `_2`, `_3`...
Use `--help` after each command for its other options.

## How it works

Each call starts a new container, removed when the command ends
(`docker run --rm`), from the image `ipeddocker/iped:dependencies`.

| Host | Container |
|---|---|
| `target/release/iped-4.4.0-SNAPSHOT` | `/opt/IPED/iped` |
| `target/release/plugins` | `/opt/IPED/plugins` |
| `IPED_STORAGE` | `/storage`, the current folder |
| `IPED_STORAGE/ipedtmp` | `/mnt/ipedtmp`, temporary files of the processing |
| Export folder (`web` and `mcp`) | The same path as in the host |
| `docker/iped`, `docker/iped-web`, `docker/iped-mcp` | `/usr/local/bin` |

- **Paths**: `-d` and `-o` of `iped`, and `-s` of `web` and `mcp`, take host paths,
  which the script translates to `/storage`. They must be inside `IPED_STORAGE`,
  also after following symbolic links. Relative paths start at the current folder
  if it is inside `IPED_STORAGE`, otherwise at `IPED_STORAGE`. Container paths
  (`/storage/...`) also work. Paths in other options, and inside the JSON of
  `--sources`, are not translated.
- **User**: the command runs as your user, so the files it creates are yours.
- **Network**: the container uses the network of the host (`--network host`).
  `web` listens on `127.0.0.1:8080`, without publishing ports. `--host=0.0.0.0`
  opens it to other machines, and it has no authentication.
- **Exports**: files exported by AI agents go to `IPED_STORAGE/IPED-exports`, or to
  the host folder of `--export-dir=<dir>`, which may be outside `IPED_STORAGE`.
- **Configuration**: each call changes `LocalConfig.txt` and
  `conf/GraphConfig.json` of the snapshot: pt-BR locale, 8 threads, phone region
  BR, and the paths of the container. Edit the script to change them.

| Variable | Meaning |
|---|---|
| `IPED_STORAGE` | The storage folder. In the environment, it takes precedence over `.env` |
| `DOCKER_OPTS` | Extra options for `docker run`, separated by spaces |

## Without run-docker.sh

Mount each script in `/usr/local/bin`, which is on the `PATH`. Do not mount the
whole folder there: it would hide the tools the image has in it. In the
container, `IPED_HOME` is the folder of IPED, if it is not `/opt/IPED/iped`.

```bash
release="$PWD/target/release"
docker run --rm -it \
    --user "$(id -u):$(id -g)" \
    -v "$release/iped-4.4.0-SNAPSHOT:/opt/IPED/iped" \
    -v "$release/plugins:/opt/IPED/plugins" \
    -v "$PWD/docker/iped:/usr/local/bin/iped:ro" \
    -v "$PWD/docker/iped-web:/usr/local/bin/iped-web:ro" \
    -v "$PWD/docker/iped-mcp:/usr/local/bin/iped-mcp:ro" \
    -v /cases:/storage \
    ipeddocker/iped:dependencies \
    iped -d /storage/pen.E01 -o /storage/pen --nogui
```

- All paths are container paths, and `LocalConfig.txt` must have the
  `tskJarPath` of the image (`/usr/share/java/sleuthkit-4.15.0.jar`).
- `iped-web`: add `--network host`; or publish the port
  (`-p 127.0.0.1:8080:8080`) and pass `--host=0.0.0.0`.
- `iped-mcp`: it talks over stdin/stdout, so use `docker run -i`, without `-t`.
