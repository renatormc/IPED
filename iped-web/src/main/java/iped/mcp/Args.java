package iped.mcp;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import iped.rest.model.ItemFilter;
import iped.rest.model.ItemRef;

/** Reads the arguments of a tool call. */
public final class Args {

    /** Reads arguments leniently, and writes results without null values (fewer tokens for the agent). */
    public static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY, true)
            .setDefaultPropertyInclusion(
                    JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_NULL));

    private Args() {
    }

    public static String string(JsonNode args, String name) {
        JsonNode v = args.get(name);
        return v == null || v.isNull() ? null : v.asText();
    }

    public static String requiredString(JsonNode args, String name) {
        String v = string(args, name);
        if (v == null || v.isBlank()) {
            throw new ToolException("missing argument: " + name);
        }
        return v;
    }

    public static boolean bool(JsonNode args, String name, boolean defaultValue) {
        JsonNode v = args.get(name);
        return v == null || v.isNull() ? defaultValue : v.asBoolean();
    }

    public static int integer(JsonNode args, String name, int defaultValue, int min, int max) {
        JsonNode v = args.get(name);
        if (v == null || v.isNull()) {
            return defaultValue;
        }
        if (!v.canConvertToInt() && !(v.isTextual() && v.asText().matches("-?\\d+"))) {
            throw new ToolException("invalid " + name + ": " + v + " (expected an integer)");
        }
        int i = v.isTextual() ? Integer.parseInt(v.asText()) : v.asInt();
        if (i < min || i > max) {
            throw new ToolException("invalid " + name + " " + i + " (expected " + min + ".." + max + ")");
        }
        return i;
    }

    public static long longValue(JsonNode args, String name, long defaultValue, long min, long max) {
        JsonNode v = args.get(name);
        if (v == null || v.isNull()) {
            return defaultValue;
        }
        long l = v.asLong(Long.MIN_VALUE);
        if (l == Long.MIN_VALUE || l < min || l > max) {
            throw new ToolException("invalid " + name + ": " + v + " (expected " + min + ".." + max + ")");
        }
        return l;
    }

    public static List<String> strings(JsonNode args, String name) {
        JsonNode v = args.get(name);
        List<String> list = new ArrayList<>();
        if (v == null || v.isNull()) {
            return list;
        }
        if (v.isArray()) {
            v.forEach(e -> list.add(e.asText()));
        } else {
            list.add(v.asText());
        }
        return list;
    }

    /** An item given as "sourceID/id" or {"sourceID": ..., "id": ...}. */
    public static ItemRef item(JsonNode v, String name) {
        if (v == null || v.isNull()) {
            throw new ToolException("missing argument: " + name);
        }
        if (v.isTextual()) {
            String s = v.asText().trim();
            int slash = s.lastIndexOf('/');
            if (slash > 0) {
                try {
                    return new ItemRef(s.substring(0, slash), Integer.parseInt(s.substring(slash + 1)));
                } catch (NumberFormatException e) {
                    // falls through to the error
                }
            }
            throw new ToolException("invalid item '" + s + "' (expected \"<sourceID>/<id>\")");
        }
        if (v.isObject() && v.hasNonNull("sourceID") && v.hasNonNull("id") && v.get("id").canConvertToInt()) {
            return new ItemRef(v.get("sourceID").asText(), v.get("id").asInt());
        }
        throw new ToolException("invalid item " + v + " (expected \"<sourceID>/<id>\" or {sourceID, id})");
    }

    public static ItemRef item(JsonNode args, String name, boolean required) {
        JsonNode v = args.get(name);
        if ((v == null || v.isNull()) && !required) {
            return null;
        }
        return item(v, name);
    }

    public static List<ItemRef> items(JsonNode args, String name) {
        JsonNode v = args.get(name);
        List<ItemRef> list = new ArrayList<>();
        if (v == null || v.isNull()) {
            return list;
        }
        if (v.isArray()) {
            v.forEach(e -> list.add(item(e, name)));
        } else {
            list.add(item(v, name));
        }
        return list;
    }

    /**
     * Converts the arguments to a filter class of the REST API (ItemFilter or a
     * subclass), accepting the parent as "sourceID/id".
     */
    public static <T extends ItemFilter> T filter(JsonNode args, Class<T> type) {
        ObjectNode copy = args.isObject() ? ((ObjectNode) args).deepCopy() : JsonNodeFactory.instance.objectNode();
        if (copy.hasNonNull("parent")) {
            ItemRef parent = item(copy.get("parent"), "parent");
            copy.set("parent", MAPPER.valueToTree(parent));
        }
        try {
            return MAPPER.convertValue(copy, type);
        } catch (IllegalArgumentException e) {
            throw new ToolException("invalid arguments: " + e.getMessage());
        }
    }

    /** True if the arguments select items by a filter (any filter property given). */
    public static boolean hasFilter(JsonNode args) {
        for (String p : new String[] { "q", "sourceID", "categories", "contentTypes", "types", "dateFrom", "dateTo",
                "parent", "containersOnly", "bookmarks", "checkedOnly" }) {
            if (args.hasNonNull(p)) {
                return true;
            }
        }
        return false;
    }
}
