# Container commands

Scripts that run the IPED jars inside a container. Extra arguments go to the
jar unchanged.

| Script | Runs |
|---|---|
| `iped` | `java -jar /opt/IPED/iped/iped.jar` |
| `iped-rest` | `java -jar /opt/IPED/iped/lib/iped-rest.jar` |
| `iped-mcp` | `java -jar /opt/IPED/iped/lib/iped-mcp.jar` |

Set `IPED_HOME` in the container if IPED is not in `/opt/IPED/iped`.

## run-docker.sh

`run-docker.sh`, at the repository root, mounts the scripts, the snapshot of
`target/release` and your storage folder, and runs a command in `/storage`.
Copy `.env.example` to `.env` and set `IPED_STORAGE` first.

```bash
./run-docker.sh iped -d pen.E01 -o pen --nogui
./run-docker.sh    # opens a shell
```

It changes `LocalConfig.txt` and `conf/GraphConfig.json` of the snapshot
(pt-BR locale, 8 threads, phone region BR, container paths).

## Without run-docker.sh

Mount each script in `/usr/local/bin`, which is on the `PATH`. Do not mount the
whole folder there: it would hide the tools the image has in it.

```bash
release="$PWD/target/release"
docker run --rm -it \
    --user "$(id -u):$(id -g)" \
    -v "$release/iped-4.4.0-SNAPSHOT:/opt/IPED/iped" \
    -v "$release/plugins:/opt/IPED/plugins" \
    -v "$PWD/docker/iped:/usr/local/bin/iped:ro" \
    -v "$PWD/docker/iped-rest:/usr/local/bin/iped-rest:ro" \
    -v "$PWD/docker/iped-mcp:/usr/local/bin/iped-mcp:ro" \
    -v /cases:/storage \
    ipeddocker/iped:dependencies \
    iped -d /storage/pen.E01 -o /storage/pen --nogui
```

- `iped-rest`: publish the port (`-p 127.0.0.1:8080:8080`) and pass
  `--host=0.0.0.0`, or the server is not reachable from the host. The API has no
  authentication. The case paths in the `--sources` JSON are container paths.
- `iped-mcp`: it talks over stdin/stdout, so use `docker run -i`, without `-t`.
