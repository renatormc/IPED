package iped.mcp.tools;

import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import iped.data.IItemId;
import iped.mcp.Args;
import iped.mcp.Schema;
import iped.mcp.ToolException;
import iped.rest.model.ItemFilter;
import iped.rest.model.ItemRef;
import iped.rest.service.CaseIndex;

/**
 * The items a tool acts on: an explicit list ("items") or all the items of a
 * filter, as in search_items.
 */
final class Selection {

    private Selection() {
    }

    /** Adds "items" and the filter properties to a schema. */
    static Schema schema(Schema s, String what) {
        s.property("items", Schema.itemRefs("Items to " + what + ". Give either items or filter properties "
                + "(q, categories, bookmarks...), not both."));
        return Schema.filter(s);
    }

    /** Lucene ids of the selected items, in index order for a filter. */
    static int[] luceneIds(JsonNode args, int max) {
        List<ItemRef> refs = Args.items(args, "items");
        boolean filter = Args.hasFilter(args);
        if (!refs.isEmpty() && filter) {
            throw new ToolException("give either items or filter properties, not both");
        }
        int[] ids;
        if (!refs.isEmpty()) {
            ids = refs.stream().mapToInt(CaseIndex::luceneId).distinct().toArray();
        } else if (filter) {
            ids = CaseIndex.search(Args.filter(args, ItemFilter.class));
        } else {
            throw new ToolException("select the items: give items, or filter properties such as q, categories "
                    + "or bookmarks (use q=\"*:*\" for all items)");
        }
        if (ids.length > max) {
            throw new ToolException(ids.length + " items selected, more than the limit of " + max
                    + " for this tool: narrow the filter or raise the limit argument");
        }
        return ids;
    }

    static List<IItemId> itemIds(int[] luceneIds) {
        return java.util.Arrays.stream(luceneIds).mapToObj(CaseIndex::itemId).toList();
    }
}
