package iped.rest.api;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import io.swagger.annotations.ApiResponse;
import io.swagger.annotations.ApiResponses;
import iped.engine.data.Category;
import iped.engine.data.IPEDSource;
import iped.engine.localization.CategoryLocalization;
import iped.rest.model.CategoryNode;
import iped.rest.service.CaseIndex;

@Api(value = "Categories")
@Path("api/categories")
public class CategoriesResource {

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "Category tree with item counts, as in the category panel of the analysis app",
            notes = "Only categories with items. Counts include subcategories. For counts restricted by a "
                    + "search, use /api/items/facets with field=category.")
    @ApiResponses({ @ApiResponse(code = 404, message = "source not found") })
    public CategoryNode tree(
            @ApiParam(value = "Restrict to this source (case). Empty: all loaded sources.") @DefaultValue("") @QueryParam("sourceID") String sourceID) {
        IPEDSource source = sourceID.isEmpty() ? CaseIndex.multi() : CaseIndex.source(sourceID);
        return toNode(source.getCategoryTree());
    }

    private static CategoryNode toNode(Category category) {
        CategoryNode node = new CategoryNode();
        node.name = category.getName();
        node.label = CategoryLocalization.getInstance().getLocalizedCategory(category.getName());
        node.count = Math.max(0, category.getNumItems());
        for (Category child : category.getChildren()) {
            node.children.add(toNode(child));
        }
        return node;
    }
}
