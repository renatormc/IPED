package iped.rest.model;

import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "A page of query results")
public class ItemPage {

    @ApiModelProperty(value = "Number of items matching the filter, regardless of the page")
    public int total;

    @ApiModelProperty(value = "Sum of the sizes (bytes) of all matching items")
    public long totalSize;

    public int offset;

    public List<ItemRow> rows;
}
