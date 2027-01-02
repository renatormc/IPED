package iped.rest.model;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "Reference to an item: the source (case) id and the item id in that source")
public class ItemRef {

    @ApiModelProperty(value = "Source (case) id, as listed by /sources", required = true)
    public String sourceID;

    @ApiModelProperty(value = "Item id in the source", required = true)
    public int id;

    public ItemRef() {
    }

    public ItemRef(String sourceID, int id) {
        this.sourceID = sourceID;
        this.id = id;
    }
}
