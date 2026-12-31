package iped.rest.service;

import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;

/** Errors returned to the client as text/plain with the HTTP status. */
public final class ApiErrors {

    private ApiErrors() {
    }

    public static WebApplicationException badRequest(String message) {
        return error(Status.BAD_REQUEST, message);
    }

    public static WebApplicationException notFound(String message) {
        return error(Status.NOT_FOUND, message);
    }

    public static WebApplicationException unavailable(String message) {
        return error(Status.SERVICE_UNAVAILABLE, message);
    }

    private static WebApplicationException error(Status status, String message) {
        return new WebApplicationException(
                Response.status(status).type(MediaType.TEXT_PLAIN).entity(message).build());
    }
}
