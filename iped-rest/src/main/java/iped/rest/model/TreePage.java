package iped.rest.model;

import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "Nodes of the evidence tree, in name order")
public class TreePage {

    @ApiModelProperty(value = "Number of nodes, regardless of the page")
    public int total;

    public int offset;

    public List<TreeNode> nodes;
}
