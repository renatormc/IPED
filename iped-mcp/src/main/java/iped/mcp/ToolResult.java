package iped.mcp;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** The content blocks of a tool result: text and images. */
public final class ToolResult {

    private final List<ObjectNode> content = new ArrayList<>();

    public ToolResult text(String text) {
        ObjectNode block = JsonNodeFactory.instance.objectNode();
        block.put("type", "text");
        block.put("text", text);
        content.add(block);
        return this;
    }

    public ToolResult image(byte[] data, String mimeType) {
        ObjectNode block = JsonNodeFactory.instance.objectNode();
        block.put("type", "image");
        block.put("data", Base64.getEncoder().encodeToString(data));
        block.put("mimeType", mimeType);
        content.add(block);
        return this;
    }

    ArrayNode toJson() {
        ArrayNode array = JsonNodeFactory.instance.arrayNode();
        content.forEach(array::add);
        return array;
    }
}
