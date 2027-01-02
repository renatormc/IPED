package iped.rest.model;

import java.util.List;
import java.util.Map;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "One row of the result table")
public class ItemRow {

    public String sourceID;

    public int id;

    @ApiModelProperty(value = "Values of the requested fields, as stored in the index (dates in ISO-8601 UTC). "
            + "Fields without value are omitted.")
    public Map<String, List<String>> values;

    @ApiModelProperty(value = "Whether the item is checked")
    public boolean checked;

    @ApiModelProperty(value = "Bookmarks of the item")
    public List<String> bookmarks;
}
