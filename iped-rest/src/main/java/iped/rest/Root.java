package iped.rest;

import java.net.URI;
import java.net.URISyntaxException;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.core.Response;

/** Redirects "/" to the Swagger UI. */
@Path("")
public class Root {
    @GET
    public static Response root() throws URISyntaxException {
        return Response.temporaryRedirect(new URI("." + Main.DOCS_PATH + "/")).build();
    }
}
