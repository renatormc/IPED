package iped.rest;

import java.net.URI;
import java.net.URISyntaxException;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

/** Serves the web analyzer at "/", or redirects to the Swagger UI if it is not in the build. */
@Path("")
public class Root {
    @GET
    public static Response root() throws URISyntaxException {
        if (Main.hasWebAnalyzer()) {
            // not cached: the page names the assets of its build
            return Response.ok(Root.class.getClassLoader().getResourceAsStream(Main.WEB_RESOURCES + "index.html"))
                    .type(MediaType.TEXT_HTML_TYPE.withCharset("utf-8"))
                    .header(HttpHeaders.CACHE_CONTROL, "no-cache").build();
        }
        return Response.temporaryRedirect(new URI("." + Main.DOCS_PATH + "/")).build();
    }
}
