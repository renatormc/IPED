package iped.mcp.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import iped.mcp.Args;
import iped.mcp.CaseLoader;
import iped.mcp.Schema;
import iped.mcp.Tool;
import iped.rest.api.ItemsResource;
import iped.rest.api.TreeResource;
import iped.rest.model.FacetQuery;
import iped.rest.model.ItemDetails;
import iped.rest.model.ItemPage;
import iped.rest.model.ItemQuery;
import iped.rest.model.ItemRef;
import iped.rest.model.ItemRow;
import iped.rest.model.TreeNode;
import iped.rest.model.TreePage;

/** Tools to search, count and navigate the items. */
public final class SearchTools {

    static final int DEFAULT_LIMIT = 50;

    private static final int DEFAULT_MAX_VALUE_LENGTH = 2000;

    private SearchTools() {
    }

    public static List<Tool> all() {
        return List.of(searchItems(), countValues(), getItem(), listChildren());
    }

    /** "sourceID/id", the compact item reference shown to the agent. */
    static String ref(String sourceID, int id) {
        return sourceID + "/" + id;
    }

    private static Tool searchItems() {
        ObjectNode sortItem = JsonNodeFactory.instance.objectNode().put("type", "object");
        ObjectNode sortProps = sortItem.putObject("properties");
        sortProps.putObject("field").put("type", "string");
        sortProps.putObject("desc").put("type", "boolean");
        sortItem.putArray("required").add("field");
        ObjectNode sort = JsonNodeFactory.instance.objectNode().put("type", "array")
                .put("description", "Sort keys, up to 5, e.g. [{\"field\": \"modified\", \"desc\": true}]. "
                        + "Only sortable fields (list_fields). Default: index order.");
        sort.set("items", sortItem);

        Schema s = Schema.filter(Schema.object())
                .stringArray("fields", "Fields to return for each item (list_fields). Default: name, type, "
                        + "size, category, modified, path.")
                .property("sort", sort)
                .integer("offset", "Items to skip, for paging. Default: 0")
                .integer("limit", "Items to return, 1 to " + ItemsResource.MAX_LIMIT + ". Default: " + DEFAULT_LIMIT);
        return new Tool("search_items",
                "Search the items of the case and return a page of results with the chosen fields. Combines a "
                        + "full-text/field query (q) with structured filters (categories, types, dates, bookmarks, "
                        + "parent...). Returns the total count, the total size and the items, each with its "
                        + "reference \"sourceID/id\" used by the other tools.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    ItemQuery query = Args.filter(args, ItemQuery.class);
                    if (query.limit == null) {
                        query.limit = DEFAULT_LIMIT;
                    }
                    ItemPage page = new ItemsResource().query(query);
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("total", page.total);
                    result.put("totalSize", page.totalSize);
                    result.put("offset", page.offset);
                    result.put("items", rows(page.rows));
                    if (page.offset + page.rows.size() < page.total) {
                        result.put("nextOffset", page.offset + page.rows.size());
                    }
                    return result;
                });
    }

    static List<Map<String, Object>> rows(List<ItemRow> rows) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (ItemRow row : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item", ref(row.sourceID, row.id));
            row.values.forEach((k, v) -> m.put(k, v.size() == 1 ? v.get(0) : v));
            if (row.checked) {
                m.put("checked", true);
            }
            if (row.bookmarks != null && !row.bookmarks.isEmpty()) {
                m.put("bookmarks", row.bookmarks);
            }
            list.add(m);
        }
        return list;
    }

    private static Tool countValues() {
        Schema s = Schema.filter(Schema.object())
                .string("field", "Field to count (must be facetable, see list_fields): e.g. category, type, "
                        + "contentType, deleted, or a metadata field")
                .enumeration("granularity", "Group a date field by year, month or day (a histogram)", "year",
                        "month", "day")
                .integer("limit", "Values to return, 1 to 10000. Default: 100")
                .required("field");
        return new Tool("count_values",
                "Count the distinct values of a field among the items selected by a filter (a facet), most "
                        + "frequent first; with granularity, a date histogram in date order. Use it to profile "
                        + "the case: file types, categories, senders, devices, activity over time.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    FacetQuery query = Args.filter(args, FacetQuery.class);
                    return new ItemsResource().facets(query);
                });
    }

    private static Tool getItem() {
        Schema s = Schema.object().property("item", Schema.itemRef("The item."))
                .integer("maxValueLength", "Truncate longer values to this length. Default: "
                        + DEFAULT_MAX_VALUE_LENGTH + ", 0 for no limit")
                .required("item");
        return new Tool("get_item",
                "All the properties and metadata of an item (name, path, dates, hashes, EXIF/GPS, e-mail headers, "
                        + "chat participants...), its parent and ancestors, whether it is checked and its bookmarks.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    ItemRef ref = Args.item(args, "item", true);
                    int max = Args.integer(args, "maxValueLength", DEFAULT_MAX_VALUE_LENGTH, 0, Integer.MAX_VALUE);
                    ItemDetails d = TreeResource.of(ref.sourceID).details(ref.id);
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("item", ref(d.sourceID, d.id));
                    if (d.parent != null) {
                        result.put("parent", ref(d.parent.sourceID, d.parent.id));
                    }
                    List<String> path = new ArrayList<>();
                    for (TreeNode n : d.ancestors) {
                        path.add(ref(n.sourceID, n.id) + " " + n.name);
                    }
                    result.put("ancestors", path);
                    result.put("properties", compact(d.properties, max));
                    result.put("metadata", compact(d.metadata, max));
                    if (d.checked) {
                        result.put("checked", true);
                    }
                    if (d.bookmarks != null && !d.bookmarks.isEmpty()) {
                        result.put("bookmarks", d.bookmarks);
                    }
                    return result;
                });
    }

    private static Map<String, Object> compact(Map<String, List<String>> values, int max) {
        Map<String, Object> map = new LinkedHashMap<>();
        values.forEach((k, v) -> {
            List<String> truncated = new ArrayList<>(v.size());
            for (String s : v) {
                truncated.add(max > 0 && s.length() > max
                        ? s.substring(0, max) + "... [" + (s.length() - max) + " more chars]"
                        : s);
            }
            map.put(k, truncated.size() == 1 ? truncated.get(0) : truncated);
        });
        return map;
    }

    private static Tool listChildren() {
        Schema s = Schema.object()
                .string("sourceID", "Source whose evidence roots to list, when item is not given")
                .property("item", Schema.itemRef("Item whose children to list. Omit to list the evidence roots."))
                .bool("containersOnly", "Only folders and items with children (the evidence tree). Default: false")
                .integer("offset", "Children to skip. Default: 0")
                .integer("limit", "Children to return, 1 to " + TreeResource.MAX_LIMIT + ". Default: 200");
        return new Tool("list_children",
                "Navigate the evidence tree: without item, the roots of a source (one per evidence: disk image, "
                        + "phone extraction, folder...); with item, its children in name order (files of a "
                        + "folder, entries of an archive, attachments of an e-mail...). For children with other "
                        + "fields or sorting, use search_items with parent.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    ItemRef ref = Args.item(args, "item", false);
                    TreePage page;
                    if (ref == null) {
                        String sourceID = Args.string(args, "sourceID");
                        if (sourceID == null) {
                            if (iped.engine.webapi.Sources.sourceStringToInt.size() != 1) {
                                throw new iped.mcp.ToolException("give sourceID (several sources are open)");
                            }
                            sourceID = iped.engine.webapi.Sources.sourceStringToInt.keySet().iterator().next();
                        }
                        page = TreeResource.of(sourceID).roots();
                    } else {
                        page = TreeResource.of(ref.sourceID).children(ref.id,
                                Args.bool(args, "containersOnly", false), Args.integer(args, "offset", 0, 0,
                                        Integer.MAX_VALUE),
                                Args.integer(args, "limit", 200, 1, TreeResource.MAX_LIMIT));
                    }
                    List<Map<String, Object>> nodes = new ArrayList<>();
                    for (TreeNode n : page.nodes) {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("item", ref(n.sourceID, n.id));
                        m.put("name", n.name);
                        if (n.isDir) {
                            m.put("isDir", true);
                        }
                        if (n.hasChildren) {
                            m.put("hasChildren", true);
                        }
                        m.put("category", n.category);
                        m.put("size", n.size);
                        nodes.add(m);
                    }
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("total", page.total);
                    result.put("offset", page.offset);
                    result.put("children", nodes);
                    if (page.offset + page.nodes.size() < page.total) {
                        result.put("nextOffset", page.offset + page.nodes.size());
                    }
                    return result;
                });
    }
}
