package iped.rest.api;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.HeaderParam;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.StreamingOutput;

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import io.swagger.annotations.ApiResponse;
import io.swagger.annotations.ApiResponses;
import iped.data.IItem;
import iped.io.SeekableInputStream;
import iped.rest.model.ItemRef;
import iped.rest.service.CaseIndex;

@Api(value = "Content")
@Path("api/sources/{sourceID}/items/{id}/content")
public class ContentResource {

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d*)-(\\d*)");

    private static final int BUFFER_SIZE = 64 * 1024;

    @GET
    @ApiOperation(value = "Raw content of an item, for viewers and downloads",
            notes = "Unlike /sources/{sourceID}/docs/{id}/content, it is shown inline by default (images, PDF, "
                    + "audio, video in the browser) and supports a single HTTP Range, so media players can seek.")
    @ApiResponses({ @ApiResponse(code = 206, message = "partial content (Range request)"),
            @ApiResponse(code = 404, message = "source or item not found"),
            @ApiResponse(code = 416, message = "range not satisfiable") })
    public Response content(@PathParam("sourceID") String sourceID, @PathParam("id") int id,
            @ApiParam(value = "Send as an attachment (browser download) instead of inline") @DefaultValue("false") @QueryParam("download") boolean download,
            @HeaderParam("Range") String range) throws IOException {
        int luceneId = CaseIndex.luceneId(new ItemRef(sourceID, id));
        IItem item = CaseIndex.multi().getItemByLuceneID(luceneId);

        String type = item.getMediaType() != null && !item.getMediaType().toString().isEmpty()
                ? item.getMediaType().toString()
                : MediaType.APPLICATION_OCTET_STREAM;
        String name = item.getName() == null ? "item" + id : item.getName();
        String disposition = (download ? "attachment" : "inline") + "; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        Long length = item.getLength();

        if (range != null && length != null && length > 0) {
            Matcher m = RANGE.matcher(range.trim());
            if (m.matches() && !(m.group(1).isEmpty() && m.group(2).isEmpty())) {
                long start;
                long end;
                if (m.group(1).isEmpty()) {
                    // suffix range: the last N bytes
                    long n = Long.parseLong(m.group(2));
                    start = Math.max(0, length - n);
                    end = length - 1;
                } else {
                    start = Long.parseLong(m.group(1));
                    end = m.group(2).isEmpty() ? length - 1 : Math.min(Long.parseLong(m.group(2)), length - 1);
                }
                if (start >= length || start > end) {
                    return Response.status(416).header("Content-Range", "bytes */" + length).build();
                }
                long count = end - start + 1;
                StreamingOutput body = out -> {
                    try (SeekableInputStream in = item.getSeekableInputStream()) {
                        in.seek(start);
                        copy(in, out, count);
                    }
                };
                return Response.status(206).type(type).entity(body).header(HttpHeaders.CONTENT_LENGTH, count)
                        .header("Content-Range", "bytes " + start + "-" + end + "/" + length)
                        .header("Accept-Ranges", "bytes").header("Content-Disposition", disposition).build();
            }
        }

        StreamingOutput body = out -> {
            try (InputStream in = item.getBufferedInputStream()) {
                copy(in, out, Long.MAX_VALUE);
            }
        };
        Response.ResponseBuilder builder = Response.ok(body).type(type).header("Accept-Ranges", "bytes")
                .header("Content-Disposition", disposition);
        if (length != null) {
            builder.header(HttpHeaders.CONTENT_LENGTH, length);
        }
        return builder.build();
    }

    private static void copy(InputStream in, OutputStream out, long count) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long remaining = count;
        while (remaining > 0) {
            int n = in.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (n < 0) {
                break;
            }
            out.write(buffer, 0, n);
            remaining -= n;
        }
    }
}
