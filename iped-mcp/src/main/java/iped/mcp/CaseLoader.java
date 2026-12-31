package iped.mcp;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import iped.engine.data.IPEDSource;
import iped.engine.webapi.Sources;

/**
 * Opens the processed cases in the background, with
 * {@link Sources#init(String)} as the REST server does, so that the MCP
 * handshake is answered at once and the tools wait for the index.
 */
public final class CaseLoader {

    private static volatile CompletableFuture<Void> loading;

    private CaseLoader() {
    }

    /** Case folder to source id: its folder name, made unique. */
    public static Map<String, File> ids(List<File> cases) {
        Map<String, File> map = new LinkedHashMap<>();
        Set<String> used = new HashSet<>();
        for (File c : cases) {
            String base = c.getName().isEmpty() ? "case" : c.getName();
            String id = base;
            for (int n = 2; !used.add(id); n++) {
                id = base + "_" + n;
            }
            map.put(id, c);
        }
        return map;
    }

    /** Starts opening the cases, given as folders, or as a JSON sources file or URL. */
    public static synchronized void start(List<File> cases, String sourcesFileOrUrl) {
        if (loading != null) {
            throw new ToolException("a case is already open; restart the MCP server to open other cases");
        }
        List<File> dirs = new ArrayList<>();
        for (File c : cases) {
            File dir = c.getAbsoluteFile();
            if (!IPEDSource.checkIfIsCaseFolder(dir)) {
                throw new ToolException("not a processed IPED case (no iped/index inside): " + dir);
            }
            dirs.add(dir);
        }
        loading = CompletableFuture.runAsync(() -> {
            try {
                String sources = sourcesFileOrUrl != null ? sourcesFileOrUrl : writeSources(ids(dirs));
                Sources.init(sources);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    public static boolean started() {
        return loading != null;
    }

    /** Waits until the cases are open. */
    public static void await() {
        CompletableFuture<Void> f = loading;
        if (f == null) {
            throw new ToolException("no case is open: call open_case with the folder of a processed IPED case");
        }
        try {
            f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolException("interrupted while opening the case");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            while (cause.getCause() != null && cause instanceof RuntimeException) {
                cause = cause.getCause();
            }
            throw new ToolException("could not open the case: " + cause);
        }
    }

    private static String writeSources(Map<String, File> ids) throws IOException {
        ArrayNode arr = JsonNodeFactory.instance.arrayNode();
        ids.forEach((id, dir) -> arr.addObject().put("id", id).put("path", dir.getPath()));
        File file = File.createTempFile("iped-mcp-sources", ".json");
        file.deleteOnExit();
        Files.writeString(file.toPath(), arr.toString(), StandardCharsets.UTF_8);
        return file.getPath();
    }
}
