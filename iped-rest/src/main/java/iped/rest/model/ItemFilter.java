package iped.rest.model;

import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "Selects items. All given criteria must match (AND); values of one list match with OR.")
public class ItemFilter {

    @ApiModelProperty(value = "Search query, same syntax as the analysis app: terms, AND/OR/NOT, phrases, wildcards, "
            + "field:value and /regex/. Empty matches all items.")
    public String q;

    @ApiModelProperty(value = "Restrict to this source (case). Empty: all loaded sources.")
    public String sourceID;

    @ApiModelProperty(value = "Categories (whole name). A parent category also matches its subcategories.")
    public List<String> categories;

    @ApiModelProperty(value = "MIME content types (exact value)")
    public List<String> contentTypes;

    @ApiModelProperty(value = "Item types / extensions as indexed (e.g. jpg, pdf). Leading dot optional.")
    public List<String> types;

    @ApiModelProperty(value = "Date field of dateFrom/dateTo", allowableValues = "modified,accessed,created,changed")
    public String dateField;

    @ApiModelProperty(value = "Only items with dateField on or after this date (YYYY-MM-DD, UTC)")
    public String dateFrom;

    @ApiModelProperty(value = "Only items with dateField on or before this date (YYYY-MM-DD, UTC)")
    public String dateTo;

    @ApiModelProperty(value = "Only the direct children of this item (evidence tree navigation). "
            + "Restricts the search to the item's source.")
    public ItemRef parent;

    @ApiModelProperty(value = "Only folders and items with children, as shown in the evidence tree")
    public Boolean containersOnly;

    @ApiModelProperty(value = "Only items in any of these bookmarks")
    public List<String> bookmarks;

    @ApiModelProperty(value = "Only checked items")
    public Boolean checkedOnly;
}
