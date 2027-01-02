package iped.mcp;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import iped.engine.webapi.Sources;
import iped.rest.CaseFolders;

/**
 * Opens the processed cases in the background, with
 * {@link Sources#init(String)} as the REST server does, so that the MCP
 * handshake is answered at once and the tools wait for the index.
 */
public final class CaseLoader {

    private static volatile CompletableFuture<Void> loading;

    private static volatile boolean shared;

    private CaseLoader() {
    }

    /** Starts opening the cases, given as folders, or as a JSON sources file or URL. */
    public static synchronized void start(List<File> cases, String sourcesFileOrUrl) {
        if (loading != null) {
            throw new ToolException("a case is already open; restart the MCP server to open other cases");
        }
        Map<String, File> ids;
        try {
            ids = CaseFolders.ids(cases);
        } catch (IllegalArgumentException e) {
            throw new ToolException(e.getMessage());
        }
        loading = CompletableFuture.runAsync(() -> {
            try {
                String sources = sourcesFileOrUrl != null ? sourcesFileOrUrl : CaseFolders.writeSources(ids);
                Sources.init(sources);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /** Uses the cases already open in {@link Sources} by the REST server, in the same process. */
    public static synchronized void useOpenCases() {
        shared = true;
        loading = CompletableFuture.completedFuture(null);
    }

    /** Whether the cases are shared with the REST server. */
    public static boolean shared() {
        return shared;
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
}
