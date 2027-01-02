package iped.rest.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.ws.rs.Consumes;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.MediaType;

import org.apache.lucene.document.Document;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import io.swagger.annotations.ApiResponse;
import io.swagger.annotations.ApiResponses;
import iped.data.IItemId;
import iped.data.IMultiBookmarks;
import iped.properties.BasicProps;
import iped.rest.model.FacetQuery;
import iped.rest.model.FacetResult;
import iped.rest.model.ItemPage;
import iped.rest.model.ItemQuery;
import iped.rest.model.ItemRef;
import iped.rest.model.ItemRow;
import iped.rest.service.ApiErrors;
import iped.rest.service.CaseIndex;
import iped.rest.service.FieldCatalog;

@Api(value = "Items")
@Path("api/items")
public class ItemsResource {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 1000;

    /** Columns of the result table when the query does not choose them. */
    public static final List<String> DEFAULT_FIELDS = Arrays.asList(BasicProps.NAME, BasicProps.TYPE,
            BasicProps.LENGTH, BasicProps.CATEGORY, BasicProps.MODIFIED, BasicProps.PATH);

    @POST
    @Path("query")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "Query items: filter, sort and page the result table",
            notes = "The filter combines the search query with structured criteria (categories, dates, parent, "
                    + "bookmarks...). Sorting by a field for the first time loads its sort keys for the whole "
                    + "index, so it is slower than the next sorts.")
    @ApiResponses({ @ApiResponse(code = 400, message = "invalid query, filter, field, sort or page"),
            @ApiResponse(code = 404, message = "source or parent item not found") })
    public ItemPage query(@ApiParam(required = true) ItemQuery query) {
        if (query == null) {
            throw ApiErrors.badRequest("missing request body");
        }
        int offset = query.offset == null ? 0 : query.offset;
        int limit = query.limit == null ? DEFAULT_LIMIT : query.limit;
        if (offset < 0) {
            throw ApiErrors.badRequest("invalid offset " + offset + " (expected 0 or greater)");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw ApiErrors.badRequest("invalid limit " + limit + " (expected 1.." + MAX_LIMIT + ")");
        }
        List<String> fields = query.fields == null || query.fields.isEmpty() ? DEFAULT_FIELDS : query.fields;
        for (String field : fields) {
            FieldCatalog.field(field);
        }
        if (query.sort != null) {
            query.sort.forEach(s -> FieldCatalog.field(s == null ? null : s.field));
        }

        int[] ids = CaseIndex.search(query);
        ItemPage page = new ItemPage();
        page.total = ids.length;
        page.totalSize = CaseIndex.totalSize(ids);
        page.offset = offset;
        ids = CaseIndex.sort(ids, query.sort);

        Set<String> fieldSet = new LinkedHashSet<>(fields);
        IMultiBookmarks bookmarks = CaseIndex.multi().getMultiBookmarks();
        page.rows = new ArrayList<>();
        for (int i = offset; i < ids.length && i < offset + limit; i++) {
            int luceneId = ids[i];
            IItemId itemId = CaseIndex.itemId(luceneId);
            ItemRef ref = CaseIndex.ref(luceneId);
            Document doc = CaseIndex.document(luceneId, fieldSet);
            ItemRow row = new ItemRow();
            row.sourceID = ref.sourceID;
            row.id = ref.id;
            row.values = CaseIndex.values(doc, fields);
            row.checked = bookmarks.isChecked(itemId);
            row.bookmarks = bookmarks.getBookmarkList(itemId);
            page.rows.add(row);
        }
        return page;
    }

    @POST
    @Path("facets")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "Count the values of a field among the items selected by a filter",
            notes = "For the filter panels (categories, extensions, content types...) and date histograms "
                    + "(granularity year, month or day). Category counts are per leaf category, as indexed: "
                    + "add them up the tree of /api/categories to get the parent counts.")
    @ApiResponses({ @ApiResponse(code = 400, message = "invalid filter, field, granularity or limit"),
            @ApiResponse(code = 404, message = "source or parent item not found") })
    public FacetResult facets(@ApiParam(required = true) FacetQuery query) {
        if (query == null) {
            throw ApiErrors.badRequest("missing request body");
        }
        FieldCatalog.field(query.field);
        int limit = query.limit == null ? DEFAULT_LIMIT : query.limit;
        int[] ids = CaseIndex.search(query);
        return FieldCatalog.facet(ids, query.field, query.granularity, limit);
    }
}
