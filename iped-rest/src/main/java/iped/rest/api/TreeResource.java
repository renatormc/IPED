package iped.rest.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.MediaType;

import org.apache.lucene.document.Document;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import io.swagger.annotations.ApiResponse;
import io.swagger.annotations.ApiResponses;
import iped.data.IItemId;
import iped.data.IMultiBookmarks;
import iped.engine.task.index.IndexItem;
import iped.properties.BasicProps;
import iped.rest.model.ItemDetails;
import iped.rest.model.ItemFilter;
import iped.rest.model.ItemRef;
import iped.rest.model.SortSpec;
import iped.rest.model.TreeNode;
import iped.rest.model.TreePage;
import iped.rest.service.ApiErrors;
import iped.rest.service.CaseIndex;

@Api(value = "Evidence tree")
@Path("api/sources/{sourceID}")
public class TreeResource {

    public static final int DEFAULT_LIMIT = 1000;
    public static final int MAX_LIMIT = 10000;

    private static final Set<String> NODE_FIELDS = new LinkedHashSet<>(Arrays.asList(BasicProps.ID, BasicProps.NAME,
            BasicProps.ISDIR, BasicProps.HASCHILD, BasicProps.CATEGORY, BasicProps.LENGTH));

    /** Stored fields that are not shown as properties or metadata. */
    private static final Set<String> NOT_SHOWN = Set.of(BasicProps.CONTENT, BasicProps.THUMB);

    private static final List<SortSpec> BY_NAME = List.of(new SortSpec(BasicProps.NAME, false));

    @ApiParam(value = "Source (case) id, as listed by /sources", required = true)
    @PathParam("sourceID")
    String sourceID;

    /** The resource of a source, for callers outside JAX-RS (e.g. the MCP server of iped-mcp). */
    public static TreeResource of(String sourceID) {
        TreeResource resource = new TreeResource();
        resource.sourceID = sourceID;
        return resource;
    }

    @GET
    @Path("tree")
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "Roots of the evidence tree of a source: one per evidence (image, folder, report...)")
    @ApiResponses({ @ApiResponse(code = 404, message = "source not found") })
    public TreePage roots() {
        int[] ids = CaseIndex.search(CaseIndex.source(sourceID), BasicProps.ISROOT + ":true", true);
        return page(CaseIndex.sort(ids, BY_NAME), 0, MAX_LIMIT);
    }

    @GET
    @Path("items/{id}/children")
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "Children of an item, in name order",
            notes = "With containersOnly=true (default) only folders and items with children, as in the evidence "
                    + "tree. To list all children with columns and sorting, use /api/items/query with parent.")
    @ApiResponses({ @ApiResponse(code = 400, message = "invalid page"),
            @ApiResponse(code = 404, message = "source or item not found") })
    public TreePage children(@PathParam("id") int id,
            @ApiParam(value = "Only folders and items with children") @DefaultValue("true") @QueryParam("containersOnly") boolean containersOnly,
            @ApiParam(value = "Nodes to skip") @DefaultValue("0") @QueryParam("offset") int offset,
            @ApiParam(value = "Nodes to return, 1 to " + MAX_LIMIT) @DefaultValue("" + DEFAULT_LIMIT) @QueryParam("limit") int limit) {
        if (offset < 0 || limit < 1 || limit > MAX_LIMIT) {
            throw ApiErrors.badRequest("invalid page: offset " + offset + ", limit " + limit);
        }
        ItemFilter filter = new ItemFilter();
        filter.parent = new ItemRef(sourceID, id);
        filter.containersOnly = containersOnly;
        int[] ids = CaseIndex.search(filter);
        return page(CaseIndex.sort(ids, BY_NAME), offset, limit);
    }

    @GET
    @Path("items/{id}")
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "All properties and metadata of an item, with its parent and ancestors",
            notes = "For the metadata panel, and to expand the evidence tree up to the item.")
    @ApiResponses({ @ApiResponse(code = 404, message = "source or item not found") })
    public ItemDetails details(@PathParam("id") int id) {
        ItemRef ref = new ItemRef(sourceID, id);
        int luceneId = CaseIndex.luceneId(ref);
        Document doc = CaseIndex.document(luceneId, null);

        ItemDetails details = new ItemDetails();
        details.sourceID = sourceID;
        details.id = id;
        Map<String, List<String>> properties = new HashMap<>();
        Map<String, List<String>> metadata = new HashMap<>();
        Set<String> names = new LinkedHashSet<>();
        doc.getFields().forEach(f -> names.add(f.name()));
        for (String name : names) {
            if (NOT_SHOWN.contains(name) || name.startsWith(IndexItem.GEO_SSDV_PREFIX)) {
                continue;
            }
            List<String> values = CaseIndex.values(doc, name);
            if (!values.isEmpty()) {
                (BasicProps.SET.contains(name) ? properties : metadata).put(name, values);
            }
        }
        details.properties = new TreeMap<>(properties);
        details.metadata = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        details.metadata.putAll(metadata);

        String parentId = first(properties.get(BasicProps.PARENTID));
        if (parentId != null) {
            details.parent = new ItemRef(sourceID, Integer.parseInt(parentId));
        }
        details.ancestors = new ArrayList<>();
        String parentIds = first(properties.get(BasicProps.PARENTIDs));
        if (parentIds != null && !parentIds.isBlank()) {
            for (String ancestor : parentIds.trim().split("\\s+")) {
                try {
                    int ancestorLuceneId = CaseIndex.luceneId(new ItemRef(sourceID, Integer.parseInt(ancestor)));
                    details.ancestors.add(node(ancestorLuceneId));
                } catch (WebApplicationException | NumberFormatException e) {
                    // ancestors not in the index (e.g. filtered out when processing) are skipped
                }
            }
            // parentIds is stored from the parent up to the root
            Collections.reverse(details.ancestors);
        }

        IItemId itemId = CaseIndex.itemId(luceneId);
        IMultiBookmarks bookmarks = CaseIndex.multi().getMultiBookmarks();
        details.checked = bookmarks.isChecked(itemId);
        details.bookmarks = bookmarks.getBookmarkList(itemId);
        return details;
    }

    private static TreePage page(int[] ids, int offset, int limit) {
        TreePage page = new TreePage();
        page.total = ids.length;
        page.offset = offset;
        page.nodes = new ArrayList<>();
        for (int i = offset; i < ids.length && i < offset + limit; i++) {
            page.nodes.add(node(ids[i]));
        }
        return page;
    }

    private static TreeNode node(int luceneId) {
        Document doc = CaseIndex.document(luceneId, NODE_FIELDS);
        ItemRef ref = CaseIndex.ref(luceneId);
        TreeNode node = new TreeNode();
        node.sourceID = ref.sourceID;
        node.id = ref.id;
        node.name = first(CaseIndex.values(doc, BasicProps.NAME));
        node.isDir = Boolean.parseBoolean(first(CaseIndex.values(doc, BasicProps.ISDIR)));
        node.hasChildren = Boolean.parseBoolean(first(CaseIndex.values(doc, BasicProps.HASCHILD)));
        node.category = first(CaseIndex.values(doc, BasicProps.CATEGORY));
        String size = first(CaseIndex.values(doc, BasicProps.LENGTH));
        node.size = size == null || size.isEmpty() ? null : Long.valueOf(size);
        return node;
    }

    private static String first(List<String> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }
}
