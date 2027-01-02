package iped.rest.model;

import java.util.List;
import java.util.Map;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "All the properties and metadata of an item")
public class ItemDetails {

    public String sourceID;

    public int id;

    @ApiModelProperty(value = "Parent item, null for evidence roots")
    public ItemRef parent;

    @ApiModelProperty(value = "Path from the evidence root to the parent, root first (for breadcrumbs and to expand the tree)")
    public List<TreeNode> ancestors;

    @ApiModelProperty(value = "Basic properties (name, path, size, dates, hash...) as stored in the index")
    public Map<String, List<String>> properties;

    @ApiModelProperty(value = "Other metadata extracted from the item (EXIF, e-mail headers, document properties...)")
    public Map<String, List<String>> metadata;

    public boolean checked;

    public List<String> bookmarks;
}
