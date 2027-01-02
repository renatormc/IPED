package iped.mcp;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.ws.rs.WebApplicationException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import iped.engine.Version;

/**
 * MCP server over stdio: newline-delimited JSON-RPC 2.0 messages on stdin and
 * stdout (https://modelcontextprotocol.io/specification). It offers tools only.
 * {@link McpHttp} serves the same messages over HTTP.
 * <p>
 * Requests are handled one at a time, in order. Nothing but protocol messages
 * may be written to {@code out}: {@link Main} sends everything else printed to
 * System.out to stderr.
 */
public class McpServer {

    private static final Logger LOGGER = Logger.getLogger(McpServer.class.getName());

    /** Protocol versions supported, latest first. */
    static final List<String> PROTOCOL_VERSIONS = List.of("2025-06-18", "2025-03-26", "2024-11-05");

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final PrintStream out;
    private final String instructions;

    /** For {@link #handleLine(String)} only, without stdio. */
    McpServer(String instructions, List<Tool> tools) {
        this(null, instructions, tools);
    }

    public McpServer(PrintStream out, String instructions, List<Tool> tools) {
        this.out = out;
        this.instructions = instructions;
        for (Tool t : tools) {
            if (this.tools.put(t.name(), t) != null) {
                throw new IllegalArgumentException("duplicated tool: " + t.name());
            }
        }
    }

    /** Reads and answers messages until stdin is closed. */
    public void run(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.isBlank()) {
                continue;
            }
            JsonNode response = handleLine(line);
            if (response != null) {
                send(response);
            }
        }
    }

    /** Answers one line: a message or a batch. Returns null when there is nothing to answer. */
    JsonNode handleLine(String line) {
        JsonNode message;
        try {
            message = Args.MAPPER.readTree(line);
        } catch (JsonProcessingException e) {
            return error(F.nullNode(), -32700, "parse error: " + e.getOriginalMessage());
        }
        if (message.isArray()) {
            ArrayNode responses = F.arrayNode();
            message.forEach(m -> {
                JsonNode r = handle(m);
                if (r != null) {
                    responses.add(r);
                }
            });
            return responses.isEmpty() ? null : responses;
        }
        return handle(message);
    }

    private JsonNode handle(JsonNode message) {
        JsonNode id = message.get("id");
        String method = message.path("method").asText(null);
        if (method == null) {
            // a response to a request of the server: the server sends none
            return null;
        }
        boolean notification = id == null || id.isNull();
        JsonNode params = message.path("params");
        try {
            JsonNode result = dispatch(method, params);
            if (notification) {
                return null;
            }
            ObjectNode response = F.objectNode();
            response.put("jsonrpc", "2.0");
            response.set("id", id);
            response.set("result", result);
            return response;
        } catch (RpcException e) {
            return notification ? null : error(id, e.code, e.getMessage());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "error handling " + method, e);
            return notification ? null : error(id, -32603, "internal error: " + e);
        }
    }

    private JsonNode dispatch(String method, JsonNode params) {
        switch (method) {
            case "initialize":
                return initialize(params);
            case "ping":
                return F.objectNode();
            case "tools/list":
                return listTools();
            case "tools/call":
                return callTool(params);
            case "resources/list":
                return F.objectNode().set("resources", F.arrayNode());
            case "prompts/list":
                return F.objectNode().set("prompts", F.arrayNode());
            default:
                if (method.startsWith("notifications/")) {
                    return F.nullNode();
                }
                throw new RpcException(-32601, "method not found: " + method);
        }
    }

    private JsonNode initialize(JsonNode params) {
        String requested = params.path("protocolVersion").asText("");
        ObjectNode result = F.objectNode();
        result.put("protocolVersion", PROTOCOL_VERSIONS.contains(requested) ? requested : PROTOCOL_VERSIONS.get(0));
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);
        ObjectNode info = result.putObject("serverInfo");
        info.put("name", "iped");
        info.put("title", "IPED forensic case analysis");
        info.put("version", Version.APP_VERSION);
        if (instructions != null) {
            result.put("instructions", instructions);
        }
        return result;
    }

    private JsonNode listTools() {
        ArrayNode list = F.arrayNode();
        for (Tool t : tools.values()) {
            ObjectNode node = list.addObject();
            node.put("name", t.name());
            node.put("description", t.description());
            node.set("inputSchema", t.inputSchema());
            ObjectNode annotations = node.putObject("annotations");
            annotations.put("readOnlyHint", t.readOnly());
            annotations.put("destructiveHint", t.destructive());
            annotations.put("openWorldHint", false);
        }
        return F.objectNode().set("tools", list);
    }

    private JsonNode callTool(JsonNode params) {
        String name = params.path("name").asText(null);
        Tool tool = name == null ? null : tools.get(name);
        if (tool == null) {
            throw new RpcException(-32602, "unknown tool: " + name);
        }
        JsonNode args = params.path("arguments");
        if (!args.isObject()) {
            args = F.objectNode();
        }
        ObjectNode result = F.objectNode();
        try {
            Object value = tool.handler().call(args);
            ToolResult content = value instanceof ToolResult r ? r : new ToolResult().text(toJson(value));
            result.set("content", content.toJson());
            result.put("isError", false);
        } catch (ToolException e) {
            result.set("content", new ToolResult().text(e.getMessage()).toJson());
            result.put("isError", true);
        } catch (WebApplicationException e) {
            // errors of the iped.rest services: 400 and 404 with a text message
            Object entity = e.getResponse() == null ? null : e.getResponse().getEntity();
            String message = entity instanceof String s ? s : e.getMessage();
            result.set("content", new ToolResult().text(message).toJson());
            result.put("isError", true);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "error in tool " + name, e);
            result.set("content", new ToolResult().text("error in " + name + ": " + e).toJson());
            result.put("isError", true);
        }
        return result;
    }

    static String toJson(Object value) {
        if (value instanceof String s) {
            return s;
        }
        try {
            return Args.MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    private synchronized void send(JsonNode message) {
        // one message per line: the JSON text of Jackson has no raw line breaks
        out.print(message.toString());
        out.print('\n');
        out.flush();
    }

    static ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode response = F.objectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null ? F.nullNode() : id);
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        return response;
    }

    private static class RpcException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final int code;

        RpcException(int code, String message) {
            super(message);
            this.code = code;
        }
    }
}
