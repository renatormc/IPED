package iped.mcp;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.glassfish.grizzly.http.server.HttpHandler;
import org.glassfish.grizzly.http.server.HttpServer;
import org.glassfish.grizzly.http.server.Request;
import org.glassfish.grizzly.http.server.Response;

import com.fasterxml.jackson.databind.JsonNode;

import iped.mcp.tools.ExportTools;

/**
 * The MCP server at {@value #PATH} of the REST server, over the Streamable
 * HTTP transport of MCP, working on the cases that server has open. It answers
 * with plain JSON: it has no sessions and sends no messages of its own, so it
 * offers no event stream (GET).
 */
public final class McpHttp {

    public static final String PATH = "/mcp";

    private static final String EXPORT_DIR = "--export-dir=";

    private McpHttp() {
    }

    /** Handles a command line option of the REST server. Returns false if it is not of MCP. */
    public static boolean option(String arg) {
        if (!arg.startsWith(EXPORT_DIR)) {
            return false;
        }
        ExportTools.setExportRoot(Path.of(arg.substring(EXPORT_DIR.length())));
        return true;
    }

    /** Adds the endpoint to the server, which has the cases already open. */
    public static void register(HttpServer server) throws IOException {
        CaseLoader.useOpenCases();
        // the cases are the ones of the server
        List<Tool> tools = Main.tools().stream().filter(t -> !t.name().equals("open_case")).toList();
        server.getServerConfiguration().addHttpHandler(new Handler(new McpServer(Main.instructions(), tools)), PATH);
    }

    static class Handler extends HttpHandler {

        private static final int MAX_BODY = 8 << 20;

        private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1", "[::1]");

        private final McpServer mcp;

        Handler(McpServer mcp) {
            this.mcp = mcp;
        }

        @Override
        public void service(Request request, Response response) throws Exception {
            // browsers send Origin: pages of other sites must not use the tools (also against DNS rebinding)
            String origin = request.getHeader("Origin");
            if (origin != null && !isLocal(origin)) {
                reply(response, 403, McpServer.error(null, -32600, "origin not allowed"));
                return;
            }
            if (!"POST".equals(request.getMethod().getMethodString())) {
                response.setHeader("Allow", "POST");
                response.setStatus(405);
                return;
            }
            String type = request.getContentType();
            if (type == null || !type.split(";")[0].trim().equalsIgnoreCase("application/json")) {
                reply(response, 415, McpServer.error(null, -32600, "Content-Type must be application/json"));
                return;
            }
            String version = request.getHeader("MCP-Protocol-Version");
            if (version != null && !McpServer.PROTOCOL_VERSIONS.contains(version)) {
                reply(response, 400, McpServer.error(null, -32600, "unsupported protocol version: " + version));
                return;
            }
            // not read past its length: with an "Upgrade: h2c" header (Java's HttpClient), Grizzly
            // would wait for more until it times out
            long length = request.getContentLengthLong();
            int max = length >= 0 ? (int) Math.min(length, MAX_BODY + 1) : MAX_BODY + 1;
            byte[] body = length > MAX_BODY ? new byte[0] : request.getInputStream().readNBytes(max);
            if (length > MAX_BODY || body.length > MAX_BODY) {
                reply(response, 413, McpServer.error(null, -32600, "message too large"));
                return;
            }
            JsonNode answer;
            // one message at a time, as over stdio
            synchronized (mcp) {
                answer = mcp.handleLine(new String(body, StandardCharsets.UTF_8));
            }
            if (answer == null) {
                response.setStatus(202);
            } else {
                reply(response, answer.at("/error/code").asInt() == -32700 ? 400 : 200, answer);
            }
        }

        private static boolean isLocal(String origin) {
            try {
                String host = URI.create(origin).getHost();
                return host != null && LOCAL.contains(host.toLowerCase());
            } catch (IllegalArgumentException e) {
                return false;
            }
        }

        private static void reply(Response response, int status, JsonNode json) throws IOException {
            byte[] bytes = json.toString().getBytes(StandardCharsets.UTF_8);
            response.setStatus(status);
            response.setContentType("application/json");
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
        }
    }
}
