package iped.mcp;

import static org.junit.Assert.assertEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

import org.glassfish.grizzly.http.server.HttpServer;
import org.glassfish.grizzly.http.server.NetworkListener;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The HTTP transport, without a case. */
public class McpHttpTest {

    private static final String PING = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

    /** HTTP/1.1, as the MCP clients: with the upgrade to HTTP/2 it tries, Grizzly leaves Content-Type out. */
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private HttpServer server;
    private URI uri;

    @Before
    public void start() throws Exception {
        server = new HttpServer();
        NetworkListener listener = new NetworkListener("test", "127.0.0.1", 0);
        server.addListener(listener);
        server.getServerConfiguration().addHttpHandler(new McpHttp.Handler(new McpServer("hello", Main.tools())),
                McpHttp.PATH);
        server.start();
        uri = URI.create("http://127.0.0.1:" + listener.getPort() + McpHttp.PATH);
    }

    @After
    public void stop() {
        server.shutdownNow();
    }

    private HttpResponse<String> post(String body, String... headers) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(uri).POST(BodyPublishers.ofString(body));
        boolean typed = false;
        for (int i = 0; i < headers.length; i += 2) {
            b.header(headers[i], headers[i + 1]);
            typed |= headers[i].equals("Content-Type");
        }
        if (!typed) {
            b.header("Content-Type", "application/json");
        }
        return CLIENT.send(b.build(), BodyHandlers.ofString());
    }

    @Test
    public void answersRequests() throws Exception {
        HttpResponse<String> r = post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        assertEquals(200, r.statusCode());
        assertEquals("application/json", r.headers().firstValue("Content-Type").orElse(""));
        assertEquals("iped", Args.MAPPER.readTree(r.body()).at("/result/serverInfo/name").asText());
        assertEquals(200, post(PING, "MCP-Protocol-Version", "2025-06-18").statusCode());
    }

    @Test
    public void acceptsNotifications() throws Exception {
        HttpResponse<String> r = post("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
        assertEquals(202, r.statusCode());
        assertEquals("", r.body());
    }

    @Test
    public void refusesOtherSites() throws Exception {
        assertEquals(403, post(PING, "Origin", "https://example.com").statusCode());
        assertEquals(403, post(PING, "Origin", "http://127.0.0.1.example.com").statusCode());
        assertEquals(403, post(PING, "Origin", "null").statusCode());
        assertEquals(200, post(PING, "Origin", "http://localhost:6274").statusCode());
    }

    @Test
    public void refusesBadRequests() throws Exception {
        assertEquals(415, post(PING, "Content-Type", "text/plain").statusCode());
        assertEquals(400, post(PING, "MCP-Protocol-Version", "1999").statusCode());
        assertEquals(400, post("{not json").statusCode());
        assertEquals(413, post("x".repeat((8 << 20) + 1)).statusCode());
        assertEquals(405, CLIENT.send(HttpRequest.newBuilder(uri).build(), BodyHandlers.ofString())
                .statusCode());
    }
}
