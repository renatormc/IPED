package iped.rest.model;

import java.util.ArrayList;
import java.util.List;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "A category of the category tree")
public class CategoryNode {

    @ApiModelProperty(value = "Category name, as indexed: use it in ItemFilter.categories")
    public String name;

    @ApiModelProperty(value = "Category name in the server language, for display")
    public String label;

    @ApiModelProperty(value = "Items of this category and its subcategories")
    public int count;

    public List<CategoryNode> children = new ArrayList<>();
}
