package iped.mcp.tools;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.apache.lucene.document.Document;
import org.apache.lucene.util.BytesRef;

import com.fasterxml.jackson.databind.JsonNode;

import iped.data.IItem;
import iped.engine.webapi.Text;
import iped.io.SeekableInputStream;
import iped.mcp.Args;
import iped.mcp.CaseLoader;
import iped.mcp.Schema;
import iped.mcp.Tool;
import iped.mcp.ToolException;
import iped.mcp.ToolResult;
import iped.properties.BasicProps;
import iped.rest.model.ItemRef;
import iped.rest.service.CaseIndex;

/** Tools to read the content of items: extracted text, images and raw bytes. */
public final class ContentTools {

    private static final int DEFAULT_MAX_CHARS = 20000;
    private static final int MAX_CHARS = 200000;

    /** Text read by find_in_text per item. */
    private static final int MAX_SCAN_CHARS = 50_000_000;

    private static final int MAX_IMAGES = 16;

    /** Images bigger than this are not decoded (their thumbnail is used). */
    private static final long MAX_IMAGE_BYTES = 64L * 1024 * 1024;

    private static final int MAX_BYTES = 8192;

    private ContentTools() {
    }

    public static List<Tool> all() {
        return List.of(getText(), findInText(), viewImages(), readBytes());
    }

    // ---------------------------------------------------------------- text

    private static Tool getText() {
        Schema s = Schema.object().property("item", Schema.itemRef("The item."))
                .integer("offset", "Characters to skip, to read the next part. Default: 0")
                .integer("maxChars", "Characters to return, 1 to " + MAX_CHARS + ". Default: " + DEFAULT_MAX_CHARS)
                .required("item");
        return new Tool("get_text",
                "Text extracted from an item during processing: documents, PDFs, e-mails, chats (the "
                        + "conversation with dates and senders), web pages, OCR of images if enabled, audio "
                        + "transcriptions... Long texts are returned in parts: call again with nextOffset.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    ItemRef ref = Args.item(args, "item", true);
                    long offset = Args.longValue(args, "offset", 0, 0, Long.MAX_VALUE);
                    int maxChars = Args.integer(args, "maxChars", DEFAULT_MAX_CHARS, 1, MAX_CHARS);
                    CaseIndex.luceneId(ref);
                    // one more char tells whether the text goes on
                    String text = text(ref, offset, maxChars + 1L);
                    boolean more = text.codePointCount(0, text.length()) > maxChars;
                    if (more) {
                        text = text.substring(0, text.offsetByCodePoints(0, maxChars));
                    }
                    StringBuilder header = new StringBuilder();
                    header.append("[item ").append(SearchTools.ref(ref.sourceID, ref.id)).append(", chars ")
                            .append(offset).append('-').append(offset + text.codePointCount(0, text.length()));
                    if (more) {
                        header.append(", more text: call again with offset=").append(offset + maxChars);
                    } else {
                        header.append(", end of text");
                    }
                    header.append("]\n");
                    if (text.isEmpty() && offset == 0) {
                        return header + "(no text extracted from this item)";
                    }
                    return header + text;
                });
    }

    /** The extracted text, with Text of the web API: the cache of the processing, else parsed again. */
    static String text(ItemRef ref, long offset, long maxChars) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Text.content(ref.sourceID, ref.id, String.valueOf(offset), maxChars > 0 ? String.valueOf(maxChars) : null)
                .write(out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static Tool findInText() {
        Schema s = Selection.schema(Schema.object(), "search in")
                .stringArray("terms", "Words or phrases to find. Case and accents are ignored.")
                .bool("regex", "Terms are Java regular expressions (case ignored). Default: false")
                .integer("contextChars", "Characters of context on each side of a hit, 0 to 1000. Default: 150")
                .integer("maxHitsPerItem", "Hits to return per item, 1 to 100. Default: 10")
                .integer("limit", "Maximum items to scan, 1 to 200. Default: 20")
                .required("terms");
        return new Tool("find_in_text",
                "Find where terms occur in the extracted text of items and return the snippets around each "
                        + "hit, with its position (use get_text with offset to read more around it). Faster than "
                        + "reading whole texts: search_items finds the items, this shows why they matched.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    List<String> terms = Args.strings(args, "terms");
                    if (terms.isEmpty()) {
                        throw new ToolException("missing argument: terms");
                    }
                    boolean regex = Args.bool(args, "regex", false);
                    int context = Args.integer(args, "contextChars", 150, 0, 1000);
                    int maxHits = Args.integer(args, "maxHitsPerItem", 10, 1, 100);
                    int limit = Args.integer(args, "limit", 20, 1, 200);
                    List<Pattern> patterns = new ArrayList<>();
                    for (String t : terms) {
                        try {
                            patterns.add(regex ? Pattern.compile(t, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                                    : Pattern.compile(Pattern.quote(fold(t))));
                        } catch (PatternSyntaxException e) {
                            throw new ToolException("invalid regex '" + t + "': " + e.getDescription());
                        }
                    }
                    int[] ids = Selection.luceneIds(args, Integer.MAX_VALUE);
                    List<Map<String, Object>> results = new ArrayList<>();
                    int scanned = 0;
                    for (int luceneId : ids) {
                        if (scanned == limit) {
                            break;
                        }
                        scanned++;
                        ItemRef ref = CaseIndex.ref(luceneId);
                        String text = text(ref, 0, MAX_SCAN_CHARS);
                        String searched = regex ? text : fold(text);
                        List<Map<String, Object>> hits = new ArrayList<>();
                        int total = 0;
                        for (int p = 0; p < patterns.size(); p++) {
                            Matcher m = patterns.get(p).matcher(searched);
                            while (m.find()) {
                                total++;
                                if (hits.size() < maxHits) {
                                    Map<String, Object> hit = new LinkedHashMap<>();
                                    hit.put("term", terms.get(p));
                                    hit.put("offset", text.codePointCount(0, m.start()));
                                    int from = Math.max(0, m.start() - context);
                                    int to = Math.min(text.length(), m.end() + context);
                                    hit.put("snippet", (from > 0 ? "..." : "")
                                            + text.substring(from, to).replaceAll("\\s+", " ")
                                            + (to < text.length() ? "..." : ""));
                                    hits.add(hit);
                                }
                                if (m.end() == m.start() && m.end() >= searched.length()) {
                                    break;
                                }
                            }
                        }
                        if (total > 0) {
                            Map<String, Object> r = new LinkedHashMap<>();
                            r.put("item", SearchTools.ref(ref.sourceID, ref.id));
                            r.put("name", CaseIndex.storedValue(luceneId, BasicProps.NAME));
                            r.put("hits", total);
                            r.put("snippets", hits);
                            results.add(r);
                        }
                    }
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("selectedItems", ids.length);
                    result.put("scannedItems", scanned);
                    result.put("itemsWithHits", results.size());
                    if (scanned < ids.length) {
                        result.put("note", "only the first " + scanned + " items were scanned: raise limit "
                                + "or narrow the selection");
                    }
                    result.put("results", results);
                    return result;
                });
    }

    /**
     * Lower case without accents, keeping the length of the text, so positions
     * match the original text.
     */
    static String fold(String s) {
        char[] chars = new char[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x80 && !Character.isSurrogate(c)) {
                String d = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
                c = d.charAt(0);
            }
            chars[i] = Character.toLowerCase(c);
        }
        return new String(chars);
    }

    // ---------------------------------------------------------------- images

    private static Tool viewImages() {
        Schema s = Schema.object()
                .property("items", Schema.itemRefs("Items to view, 1 to " + MAX_IMAGES + ": images, or videos and "
                        + "other items with a thumbnail in the case (the gallery thumbnail is used)."))
                .integer("maxSize", "Maximum width and height in pixels, 64 to 2048. Default: 768")
                .required("items");
        return new Tool("view_images",
                "Look at images of the case: returns the pictures themselves (resized), so you can describe "
                        + "them, read text in them or compare them. Videos show their thumbnail frames.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    List<ItemRef> refs = Args.items(args, "items");
                    if (refs.isEmpty() || refs.size() > MAX_IMAGES) {
                        throw new ToolException("give 1 to " + MAX_IMAGES + " items");
                    }
                    int maxSize = Args.integer(args, "maxSize", 768, 64, 2048);
                    ToolResult result = new ToolResult();
                    for (ItemRef ref : refs) {
                        int luceneId = CaseIndex.luceneId(ref);
                        String label = SearchTools.ref(ref.sourceID, ref.id) + " "
                                + CaseIndex.storedValue(luceneId, BasicProps.NAME);
                        byte[] jpeg;
                        try {
                            jpeg = image(luceneId, maxSize);
                        } catch (Exception | OutOfMemoryError e) {
                            jpeg = null;
                        }
                        if (jpeg == null) {
                            result.text(label + ": no image or thumbnail available");
                        } else {
                            result.text(label);
                            result.image(jpeg, "image/jpeg");
                        }
                    }
                    return result;
                });
    }

    /** The image of an item as JPEG, at most maxSize wide and high, or null. */
    private static byte[] image(int luceneId, int maxSize) throws IOException {
        IItem item = CaseIndex.multi().getItemByLuceneID(luceneId);
        BufferedImage img = null;
        String type = item.getMediaType() == null ? "" : item.getMediaType().toString();
        Long length = item.getLength();
        if (type.startsWith("image/") && (length == null || length <= MAX_IMAGE_BYTES)) {
            try (InputStream in = item.getBufferedInputStream()) {
                img = read(in, maxSize);
            } catch (IOException | RuntimeException e) {
                img = null;
            }
        }
        if (img == null) {
            Document doc = CaseIndex.document(luceneId, Set.of(BasicProps.THUMB));
            BytesRef thumb = doc.getBinaryValue(BasicProps.THUMB);
            if (thumb != null && thumb.length > 0) {
                img = read(new ByteArrayInputStream(thumb.bytes, thumb.offset, thumb.length), maxSize);
            }
        }
        if (img == null) {
            return null;
        }
        return jpeg(resize(img, maxSize));
    }

    /** Decodes an image, subsampled when it is much bigger than maxSize, to save memory. */
    private static BufferedImage read(InputStream in, int maxSize) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(in)) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                ImageReadParam param = reader.getDefaultReadParam();
                int step = Math.max(1, Math.min(w, h) > 0 ? Math.max(w, h) / (maxSize * 2) : 1);
                if (step > 1) {
                    param.setSourceSubsampling(step, step, 0, 0);
                }
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage resize(BufferedImage img, int maxSize) {
        double scale = Math.min(1.0, (double) maxSize / Math.max(img.getWidth(), img.getHeight()));
        int w = Math.max(1, (int) Math.round(img.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(img.getHeight() * scale));
        BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.drawImage(img, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return rgb;
    }

    private static byte[] jpeg(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "jpg", out)) {
            throw new IOException("no JPEG writer");
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- bytes

    private static Tool readBytes() {
        Schema s = Schema.object().property("item", Schema.itemRef("The item."))
                .integer("offset", "First byte. Default: 0")
                .integer("length", "Bytes to read, 1 to " + MAX_BYTES + ". Default: 512")
                .required("item");
        return new Tool("read_bytes",
                "Hex dump of the raw content of an item (offset, hex, ASCII), to check file signatures, headers "
                        + "or data that has no extracted text.",
                s.build(), true, args -> {
                    CaseLoader.await();
                    ItemRef ref = Args.item(args, "item", true);
                    long offset = Args.longValue(args, "offset", 0, 0, Long.MAX_VALUE);
                    int length = Args.integer(args, "length", 512, 1, MAX_BYTES);
                    IItem item = CaseIndex.multi().getItemByLuceneID(CaseIndex.luceneId(ref));
                    byte[] buf = new byte[length];
                    int n = 0;
                    try (SeekableInputStream in = item.getSeekableInputStream()) {
                        if (offset > 0) {
                            in.seek(offset);
                        }
                        int r;
                        while (n < length && (r = in.read(buf, n, length - n)) > 0) {
                            n += r;
                        }
                    }
                    StringBuilder sb = new StringBuilder();
                    sb.append("[item ").append(SearchTools.ref(ref.sourceID, ref.id)).append(", size ")
                            .append(item.getLength()).append(", bytes ").append(offset).append('-')
                            .append(offset + n).append("]\n");
                    hexDump(buf, n, offset, sb);
                    return sb.toString();
                });
    }

    static void hexDump(byte[] buf, int n, long base, StringBuilder sb) {
        for (int i = 0; i < n; i += 16) {
            sb.append(String.format(Locale.ROOT, "%08x  ", base + i));
            for (int j = 0; j < 16; j++) {
                if (i + j < n) {
                    sb.append(String.format(Locale.ROOT, "%02x ", buf[i + j] & 0xff));
                } else {
                    sb.append("   ");
                }
                if (j == 7) {
                    sb.append(' ');
                }
            }
            sb.append(" |");
            for (int j = 0; j < 16 && i + j < n; j++) {
                int c = buf[i + j] & 0xff;
                sb.append(c >= 0x20 && c < 0x7f ? (char) c : '.');
            }
            sb.append("|\n");
        }
    }
}
