package iped.mcp.gui;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.List;

import org.glassfish.grizzly.http.server.HttpServer;

import iped.engine.webapi.Sources;
import iped.mcp.McpHttp;
import iped.mcp.tools.ExportTools;
import iped.rest.CaseFolders;

/**
 * The IPED Web server (web analyzer, REST API and MCP at {@value McpHttp#PATH})
 * of one case, run inside the setup window's process, on the loopback address
 * only.
 */
final class WebServer {

    static final String HOST = "127.0.0.1";
    static final int FIRST_PORT = 8080;
    private static final int PORTS_TO_TRY = 50;

    private HttpServer server;
    private String baseUrl;

    /** Starts the server of the case: it takes a while, since the case is opened. Returns the base URL. */
    synchronized String start(File caseDir, File exportDir) throws Exception {
        if (server != null) {
            return baseUrl;
        }
        ExportTools.setExportRoot(Path.of(exportDir.getAbsolutePath()));
        String sources = CaseFolders.writeSources(CaseFolders.ids(List.of(caseDir)));
        int port = freePort();
        server = iped.rest.Main.startServer(HOST, port, sources);
        baseUrl = "http://" + HOST + ":" + port;
        return baseUrl;
    }

    synchronized void stop() {
        if (server == null) {
            return;
        }
        server.shutdownNow();
        server = null;
        baseUrl = null;
        // releases the index files of the case, so that another one can be opened
        if (Sources.multiSource != null) {
            Sources.multiSource.close();
        }
    }

    synchronized boolean isRunning() {
        return server != null;
    }

    /** The first free port from {@link #FIRST_PORT}. */
    private static int freePort() throws IOException {
        InetAddress address = InetAddress.getByName(HOST);
        for (int port = FIRST_PORT; port < FIRST_PORT + PORTS_TO_TRY; port++) {
            try (ServerSocket socket = new ServerSocket(port, 1, address)) {
                return port;
            } catch (IOException e) {
                // in use
            }
        }
        throw new IOException("no free port in " + FIRST_PORT + "-" + (FIRST_PORT + PORTS_TO_TRY - 1));
    }
}
