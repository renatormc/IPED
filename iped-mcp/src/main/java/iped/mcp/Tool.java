package iped.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A tool of the MCP server.
 *
 * @param name
 *            unique name, as the agent calls it
 * @param description
 *            what the tool does and when to use it, read by the agent
 * @param inputSchema
 *            JSON Schema of the arguments
 * @param readOnly
 *            true if the tool does not change the case or write files
 * @param destructive
 *            true if the tool may delete or overwrite data (e.g. a bookmark)
 * @param handler
 *            runs the tool with the arguments
 */
public record Tool(String name, String description, ObjectNode inputSchema, boolean readOnly, boolean destructive,
        Handler handler) {

    public Tool(String name, String description, ObjectNode inputSchema, boolean readOnly, Handler handler) {
        this(name, description, inputSchema, readOnly, false, handler);
    }

    @FunctionalInterface
    public interface Handler {
        /**
         * @return the result: a {@link ToolResult}, or any object, which is serialized
         *         as JSON text
         */
        Object call(JsonNode args) throws Exception;
    }
}
