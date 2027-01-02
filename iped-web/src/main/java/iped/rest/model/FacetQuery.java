package iped.rest.model;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "Counts the values of one field among the items selected by a filter")
public class FacetQuery extends ItemFilter {

    @ApiModelProperty(value = "Field to count: a field with facetable=true in /api/fields", required = true)
    public String field;

    @ApiModelProperty(value = "For date fields: group by year, month or day instead of the exact value",
            allowableValues = "year,month,day")
    public String granularity;

    @ApiModelProperty(value = "Values to return, the most frequent first, 1 to 10000. Default 100. "
            + "Date facets are returned in date order.", example = "100")
    public Integer limit;
}
