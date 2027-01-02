package iped.mcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import iped.rest.model.ItemQuery;
import iped.rest.model.ItemRef;

/** The protocol and the argument parsing, without a case. */
public class McpServerTest {

    private final McpServer server = new McpServer(new PrintStream(new ByteArrayOutputStream()), "hello",
            Main.tools());

    private JsonNode call(String json) {
        return server.handleLine(json);
    }

    @Test
    public void initializeNegotiatesTheVersion() {
        JsonNode r = call("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
                + "{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{}}}");
        assertEquals(1, r.get("id").asInt());
        assertEquals("2025-03-26", r.at("/result/protocolVersion").asText());
        assertEquals("iped", r.at("/result/serverInfo/name").asText());
        assertEquals("hello", r.at("/result/instructions").asText());

        r = call("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"1999\"}}");
        assertEquals(McpServer.PROTOCOL_VERSIONS.get(0), r.at("/result/protocolVersion").asText());
    }

    @Test
    public void notificationsHaveNoAnswer() {
        assertNull(call("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
    }

    @Test
    public void listsToolsWithSchemas() {
        JsonNode tools = call("{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"tools/list\"}").at("/result/tools");
        assertTrue(tools.size() > 15);
        for (JsonNode t : tools) {
            assertEquals("object", t.at("/inputSchema/type").asText());
            assertFalse(t.get("description").asText().isEmpty());
        }
    }

    @Test
    public void errors() {
        assertEquals(-32700, call("{not json").at("/error/code").asInt());
        assertEquals(-32601, call("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"nope\"}").at("/error/code").asInt());
        assertEquals(-32602, call("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"nope\"}}")
                .at("/error/code").asInt());
    }

    @Test
    public void toolWithoutCaseReturnsAToolError() {
        JsonNode r = call("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\",\"params\":"
                + "{\"name\":\"search_items\",\"arguments\":{\"q\":\"x\"}}}");
        assertTrue(r.at("/result/isError").asBoolean());
        assertTrue(r.at("/result/content/0/text").asText().contains("open_case"));
    }

    @Test
    public void batch() {
        JsonNode r = call("[{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"},"
                + "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}]");
        assertEquals(1, r.size());
    }

    @Test
    public void itemReferences() throws Exception {
        ItemRef ref = Args.item(Args.MAPPER.readTree("\"case-1/949\""), "item");
        assertEquals("case-1", ref.sourceID);
        assertEquals(949, ref.id);
        ref = Args.item(Args.MAPPER.readTree("{\"sourceID\":\"a/b\",\"id\":7}"), "item");
        assertEquals("a/b", ref.sourceID);
        assertEquals(7, ref.id);
    }

    @Test(expected = ToolException.class)
    public void invalidItemReference() throws Exception {
        Args.item(Args.MAPPER.readTree("\"949\""), "item");
    }

    @Test
    public void filterAcceptsParentAsText() throws Exception {
        ItemQuery q = Args.filter(Args.MAPPER.readTree(
                "{\"q\":\"x\",\"types\":\"pdf\",\"parent\":\"c/5\",\"sort\":[{\"field\":\"size\",\"desc\":true}],\"other\":1}"),
                ItemQuery.class);
        assertEquals("x", q.q);
        assertEquals(List.of("pdf"), q.types);
        assertEquals(5, q.parent.id);
        assertTrue(q.sort.get(0).desc);
    }

    @Test
    public void protocolOutputIsOneLinePerMessage() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        McpServer s = new McpServer(new PrintStream(bytes, true, StandardCharsets.UTF_8), "line1\nline2",
                Main.tools());
        s.run(new java.io.ByteArrayInputStream(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}\n\n{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}\n"
                        .getBytes(StandardCharsets.UTF_8)));
        String[] lines = bytes.toString(StandardCharsets.UTF_8).split("\n");
        assertEquals(2, lines.length);
        assertEquals(2, Args.MAPPER.readTree(lines[1]).get("id").asInt());
    }
}
