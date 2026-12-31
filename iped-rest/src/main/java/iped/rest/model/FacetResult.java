package iped.rest.model;

import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "Value counts of a field")
public class FacetResult {

    public String field;

    @ApiModelProperty(value = "Number of items matching the filter")
    public int total;

    @ApiModelProperty(value = "Matching items without a value in the field")
    public int missing;

    @ApiModelProperty(value = "Distinct values (or date groups) left out by the limit")
    public int otherValues;

    public List<FacetValue> values;

    @ApiModel(description = "A value and the number of items with it")
    public static class FacetValue {
        public String value;
        public int count;

        public FacetValue() {
        }

        public FacetValue(String value, int count) {
            this.value = value;
            this.count = count;
        }
    }
}
