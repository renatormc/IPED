package iped.rest.model;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "An indexed field, usable as a column, sort key or facet")
public class FieldInfo {

    public String name;

    @ApiModelProperty(value = "Value type", allowableValues = "string,integer,real,date,boolean")
    public String type;

    @ApiModelProperty(value = "Whether the field is one of the basic properties of every item")
    public boolean basic;

    @ApiModelProperty(value = "Whether /api/items/query can sort by it")
    public boolean sortable;

    @ApiModelProperty(value = "Whether /api/items/facets can count its values")
    public boolean facetable;
}
