package iped.mcp;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Builds the JSON Schema of the arguments of a tool. */
public final class Schema {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private final ObjectNode root = F.objectNode();
    private final ObjectNode properties = F.objectNode();
    private final ArrayNode required = F.arrayNode();

    private Schema() {
        root.put("type", "object");
        root.set("properties", properties);
    }

    public static Schema object() {
        return new Schema();
    }

    public Schema string(String name, String description) {
        properties.set(name, prop("string", description));
        return this;
    }

    public Schema integer(String name, String description) {
        properties.set(name, prop("integer", description));
        return this;
    }

    public Schema bool(String name, String description) {
        properties.set(name, prop("boolean", description));
        return this;
    }

    public Schema stringArray(String name, String description) {
        ObjectNode p = prop("array", description);
        p.set("items", F.objectNode().put("type", "string"));
        properties.set(name, p);
        return this;
    }

    public Schema enumeration(String name, String description, String... values) {
        ObjectNode p = prop("string", description);
        ArrayNode e = p.putArray("enum");
        for (String v : values) {
            e.add(v);
        }
        properties.set(name, p);
        return this;
    }

    /** A property with a schema built elsewhere. */
    public Schema property(String name, ObjectNode schema) {
        properties.set(name, schema);
        return this;
    }

    public Schema required(String... names) {
        for (String n : names) {
            required.add(n);
        }
        return this;
    }

    public ObjectNode build() {
        if (!required.isEmpty()) {
            root.set("required", required);
        }
        return root;
    }

    private static ObjectNode prop(String type, String description) {
        ObjectNode p = F.objectNode();
        p.put("type", type);
        p.put("description", description);
        return p;
    }

    // ---------------------------------------------------------------- shared schemas

    /** An item: "sourceID/id" or {"sourceID": ..., "id": ...}. */
    public static ObjectNode itemRef(String description) {
        ObjectNode p = F.objectNode();
        p.put("description", description + " An item is \"<sourceID>/<id>\" (e.g. \"case1/949\") or "
                + "{\"sourceID\": \"case1\", \"id\": 949}.");
        ArrayNode any = p.putArray("anyOf");
        any.add(F.objectNode().put("type", "string"));
        ObjectNode obj = F.objectNode().put("type", "object");
        ObjectNode props = obj.putObject("properties");
        props.set("sourceID", F.objectNode().put("type", "string"));
        props.set("id", F.objectNode().put("type", "integer"));
        obj.putArray("required").add("sourceID").add("id");
        any.add(obj);
        return p;
    }

    public static ObjectNode itemRefs(String description) {
        ObjectNode p = F.objectNode();
        p.put("type", "array");
        p.put("description", description);
        p.set("items", itemRef("An item."));
        return p;
    }

    /** The properties of iped.rest.model.ItemFilter, the filter shared by search, facets, bookmarks and export. */
    public static Schema filter(Schema s) {
        return s.string("q", "Search query in the syntax of the IPED analysis app (Lucene): terms, \"phrases\", "
                + "AND/OR/NOT, wildcards (*, ?), fuzzy (~), field:value, ranges field:[a TO b], /regex/. "
                + "Without field, it searches the name and the extracted text. name and path are split into "
                + "words (name:invoice*, path:downloads; use ext:txt for extensions). Field names with ':' "
                + "need a backslash (fs\\:ownerID:*). Empty: all items.")
                .string("sourceID", "Only items of this source (case). Empty: all loaded sources.")
                .stringArray("categories", "Category names (as in list_categories). A parent category also "
                        + "matches its subcategories.")
                .stringArray("contentTypes", "MIME types, exact value (e.g. application/pdf)")
                .stringArray("types", "File types as indexed (e.g. jpg, pdf, docx)")
                .enumeration("dateField", "Date field of dateFrom/dateTo. Default: modified", "modified", "accessed",
                        "created", "changed")
                .string("dateFrom", "Only items with dateField on or after this date (YYYY-MM-DD, UTC)")
                .string("dateTo", "Only items with dateField on or before this date (YYYY-MM-DD, UTC)")
                .property("parent", itemRef("Only the direct children of this item (a folder, an archive, an "
                        + "e-mail with attachments, a chat...)."))
                .bool("containersOnly", "Only folders and items with children")
                .stringArray("bookmarks", "Only items in any of these bookmarks")
                .bool("checkedOnly", "Only checked items");
    }
}
