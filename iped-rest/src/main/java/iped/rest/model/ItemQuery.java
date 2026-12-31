package iped.rest.model;

import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "A page of the items selected by a filter, sorted, with the chosen columns")
public class ItemQuery extends ItemFilter {

    @ApiModelProperty(value = "Sort keys in priority order (ties keep index order). Empty: index order.")
    public List<SortSpec> sort;

    @ApiModelProperty(value = "Fields (columns) returned in each row. Empty: name, type, size, category, modified, path.")
    public List<String> fields;

    @ApiModelProperty(value = "Rows to skip, 0 or greater", example = "0")
    public Integer offset;

    @ApiModelProperty(value = "Rows to return, 1 to 1000. Default 100.", example = "100")
    public Integer limit;
}
