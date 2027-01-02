# Container commands

Scripts that run the IPED jars inside a container. Extra arguments go to the
jar unchanged.

| Script | Runs |
|---|---|
| `iped` | `java -jar /opt/IPED/iped/iped.jar` |
| `iped-rest` | `java -jar /opt/IPED/iped/lib/iped-rest.jar` |
| `iped-mcp` | `java -jar /opt/IPED/iped/lib/iped-mcp.jar` |

Set `IPED_HOME` in the container if IPED is not in `/opt/IPED/iped`.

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
