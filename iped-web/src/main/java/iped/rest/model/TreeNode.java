package iped.rest.model;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;

@ApiModel(description = "A node of the evidence tree")
public class TreeNode {

    public String sourceID;

    public int id;

    public String name;

    public boolean isDir;

    @ApiModelProperty(value = "Whether the item has children (folders, containers, archives, e-mails with attachments...)")
    public boolean hasChildren;

    public String category;

    @ApiModelProperty(value = "Size in bytes, null when unknown")
    public Long size;
}
