package iped.rest.model;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "One sort key")
public class SortSpec {

    @ApiModelProperty(value = "Field to sort by: a field with sortable=true in /api/fields", required = true)
    public String field;

    @ApiModelProperty(value = "Descending order")
    public boolean desc;

    public SortSpec() {
    }

    public SortSpec(String field, boolean desc) {
        this.field = field;
        this.desc = desc;
    }
}
