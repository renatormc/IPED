package iped.rest.api;

import java.util.ArrayList;
import java.util.List;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.MediaType;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import iped.rest.model.FieldInfo;
import iped.rest.service.FieldCatalog;

@Api(value = "Fields")
@Path("api/fields")
public class FieldsResource {

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @ApiOperation(value = "List the indexed fields, for the column chooser, sorting and facets",
            notes = "Basic properties first, then the other metadata in name order.")
    public List<FieldInfo> list() {
        return new ArrayList<>(FieldCatalog.fields().values());
    }
}
