package iped.mcp.tools;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.document.Document;

import iped.data.IItem;
import iped.mcp.Args;
import iped.mcp.CaseLoader;
import iped.mcp.Schema;
import iped.mcp.Tool;
import iped.mcp.ToolException;
import iped.properties.BasicProps;
import iped.rest.api.ItemsResource;
import iped.rest.model.ItemQuery;
import iped.rest.model.ItemRef;
import iped.rest.service.CaseIndex;
import iped.rest.service.FieldCatalog;

/**
 * Tools that write files: the content of items and CSV tables. Files are only
 * written inside the export folder ({@code --export-dir}).
 */
public final class ExportTools {

    private static final int DEFAULT_FILES = 1000;
    private static final int MAX_FILES = 100_000;
    private static final int MAX_ROWS = 1_000_000;

    private static final List<String> MANIFEST_FIELDS = List.of(BasicProps.NAME, BasicProps.PATH, BasicProps.LENGTH,
            BasicProps.CATEGORY, BasicProps.MODIFIED, BasicProps.HASH, BasicProps.DELETED);

    private static volatile Path exportRoot = Path.of(System.getProperty("user.home"), "IPED-exports");

    private ExportTools() {
    }

    public static void setExportRoot(Path root) {
        exportRoot = root.toAbsolutePath().normalize();
    }

    public static Path exportRoot() {
        return exportRoot;
    }

    public static List<Tool> all() {
        return List.of(exportFiles(), exportTable());
    }

    /** A path inside the export root: relative to it, or absolute inside it. */
    static Path resolve(String destination, String defaultName) {
        Path root = exportRoot;
        Path p = destination == null || destination.isBlank() ? root.resolve(defaultName)
                : root.resolve(destination).normalize();
        if (!p.toAbsolutePath().normalize().startsWith(root)) {
            throw new ToolException("destination must be inside the export folder " + root
                    + " (give a path relative to it)");
        }
        return p.toAbsolutePath().normalize();
    }

    private static String timestamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
    }

    // ---------------------------------------------------------------- files

    private static Tool exportFiles() {
        Schema s = Selection.schema(Schema.object(), "export")
                .string("destination", "Folder to create, relative to the export folder. Default: "
                        + "export-<date>-<time>")
                .bool("keepPaths", "Recreate the folders of the evidence path instead of one flat folder. "
                        + "Default: false")
                .bool("includeText", "Also write the extracted text of each item, as <file>.txt. Default: false")
                .integer("limit", "Refuse if more items are selected, 1 to " + MAX_FILES + ". Default: "
                        + DEFAULT_FILES);
        return new Tool("export_files",
                "Export the content of items (original files, attachments, carved files...) to a folder on "
                        + "disk, with a manifest.csv (item, name, path, size, hash, exported file). The export "
                        + "folder of this server is " + exportRoot + "; the result gives the full paths.",
                s.build(), false, args -> {
                    CaseLoader.await();
                    int[] ids = Selection.luceneIds(args, Args.integer(args, "limit", DEFAULT_FILES, 1, MAX_FILES));
                    Path dest = resolve(Args.string(args, "destination"), "export-" + timestamp());
                    boolean keepPaths = Args.bool(args, "keepPaths", false);
                    boolean includeText = Args.bool(args, "includeText", false);
                    Files.createDirectories(dest);

                    int exported = 0;
                    long bytes = 0;
                    List<String> errors = new ArrayList<>();
                    Set<String> used = new LinkedHashSet<>();
                    try (Writer manifest = Files.newBufferedWriter(dest.resolve("manifest.csv"),
                            StandardCharsets.UTF_8)) {
                        manifest.write('\ufeff');
                        List<String> header = new ArrayList<>();
                        header.add("item");
                        header.addAll(MANIFEST_FIELDS);
                        header.add("exportedFile");
                        header.add("textFile");
                        header.add("error");
                        csvLine(manifest, header);
                        for (int luceneId : ids) {
                            ItemRef ref = CaseIndex.ref(luceneId);
                            Document doc = CaseIndex.document(luceneId, new LinkedHashSet<>(MANIFEST_FIELDS));
                            List<String> row = new ArrayList<>();
                            row.add(SearchTools.ref(ref.sourceID, ref.id));
                            for (String f : MANIFEST_FIELDS) {
                                row.add(String.join(" | ", CaseIndex.values(doc, f)));
                            }
                            String file = "";
                            String textFile = "";
                            String error = "";
                            try {
                                IItem item = CaseIndex.multi().getItemByLuceneID(luceneId);
                                Path target = target(dest, ref, item, keepPaths, used);
                                Files.createDirectories(target.getParent());
                                if (!item.isDir()) {
                                    try (InputStream in = item.getBufferedInputStream()) {
                                        bytes += Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                                    }
                                    file = dest.relativize(target).toString();
                                    exported++;
                                }
                                if (includeText) {
                                    String text = ContentTools.text(ref, 0, -1);
                                    if (!text.isEmpty()) {
                                        Path t = target.resolveSibling(target.getFileName() + ".txt");
                                        Files.writeString(t, text, StandardCharsets.UTF_8);
                                        textFile = dest.relativize(t).toString();
                                    }
                                }
                            } catch (Exception e) {
                                error = e.toString();
                                if (errors.size() < 20) {
                                    errors.add(SearchTools.ref(ref.sourceID, ref.id) + ": " + e);
                                }
                            }
                            row.add(file);
                            row.add(textFile);
                            row.add(error);
                            csvLine(manifest, row);
                        }
                    }
                    Map<String, Object> result = new LinkedHashMap<>();
                    result.put("folder", dest.toString());
                    result.put("selectedItems", ids.length);
                    result.put("exportedFiles", exported);
                    result.put("bytes", bytes);
                    result.put("manifest", dest.resolve("manifest.csv").toString());
                    if (!errors.isEmpty()) {
                        result.put("errors", errors);
                    }
                    return result;
                });
    }

    private static Path target(Path dest, ItemRef ref, IItem item, boolean keepPaths, Set<String> used) {
        String name = safe(item.getName() == null || item.getName().isEmpty() ? "item" : item.getName());
        Path dir = dest;
        if (keepPaths && item.getPath() != null) {
            String[] parts = item.getPath().replace('\\', '/').split("/");
            // the last part is the item itself
            for (int i = 0; i < parts.length - 1; i++) {
                if (!parts[i].isEmpty()) {
                    dir = dir.resolve(safe(parts[i]));
                }
            }
        }
        // the id keeps names unique: items with the same name in the same folder are common
        String file = keepPaths ? name : ref.sourceID + "_" + ref.id + "_" + name;
        Path target = dir.resolve(file);
        if (!used.add(target.toString().toLowerCase())) {
            target = dir.resolve(ref.sourceID + "_" + ref.id + "_" + name);
            used.add(target.toString().toLowerCase());
        }
        return target;
    }

    /** A valid file name on Windows and Linux. */
    static String safe(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        // Windows does not accept names ending with dots or spaces, nor reserved device names
        s = s.replaceAll("[. ]+$", "_");
        if (s.isEmpty() || s.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")) {
            s = "_" + s;
        }
        if (s.length() > 150) {
            int dot = s.lastIndexOf('.');
            String ext = dot > 0 && s.length() - dot <= 10 ? s.substring(dot) : "";
            s = s.substring(0, 150 - ext.length()) + ext;
        }
        return s;
    }

    // ---------------------------------------------------------------- table

    private static Tool exportTable() {
        Schema s = Schema.filter(Schema.object())
                .stringArray("fields", "Columns (list_fields). Default: name, type, size, category, modified, path")
                .property("sort", Args.MAPPER.createObjectNode().put("type", "array")
                        .put("description", "Sort keys, as in search_items"))
                .string("destination", "CSV file to write, relative to the export folder. Default: "
                        + "table-<date>-<time>.csv")
                .integer("limit", "Refuse if more items are selected, 1 to " + MAX_ROWS + ". Default: 100000");
        return new Tool("export_table",
                "Write the items of a filter to a CSV file (UTF-8, opens in Excel) with the chosen columns, for "
                        + "the user to review or for the report. Same filter and sort as search_items.",
                s.build(), false, args -> {
                    CaseLoader.await();
                    ItemQuery query = Args.filter(args, ItemQuery.class);
                    List<String> fields = query.fields == null || query.fields.isEmpty() ? ItemsResource.DEFAULT_FIELDS
                            : query.fields;
                    fields.forEach(FieldCatalog::field);
                    int limit = Args.integer(args, "limit", 100_000, 1, MAX_ROWS);
                    int[] ids = CaseIndex.search(query);
                    if (ids.length > limit) {
                        throw new ToolException(ids.length + " items selected, more than the limit of " + limit);
                    }
                    ids = CaseIndex.sort(ids, query.sort);
                    String name = Args.string(args, "destination");
                    Path file = resolve(name, "table-" + timestamp() + ".csv");
                    if (!file.getFileName().toString().toLowerCase().endsWith(".csv")) {
                        file = file.resolveSibling(file.getFileName() + ".csv");
                    }
                    Files.createDirectories(file.getParent());
                    Set<String> fieldSet = new LinkedHashSet<>(fields);
                    try (BufferedWriter w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                        w.write('\ufeff');
                        List<String> header = new ArrayList<>();
                        header.add("item");
                        header.addAll(fields);
                        csvLine(w, header);
                        for (int luceneId : ids) {
                            ItemRef ref = CaseIndex.ref(luceneId);
                            Document doc = CaseIndex.document(luceneId, fieldSet);
                            List<String> row = new ArrayList<>();
                            row.add(SearchTools.ref(ref.sourceID, ref.id));
                            for (String f : fields) {
                                row.add(String.join(" | ", CaseIndex.values(doc, f)));
                            }
                            csvLine(w, row);
                        }
                    }
                    return Map.of("file", file.toString(), "rows", ids.length, "columns", header(fields));
                });
    }

    private static List<String> header(List<String> fields) {
        List<String> h = new ArrayList<>(Arrays.asList("item"));
        h.addAll(fields);
        return h;
    }

    static void csvLine(Writer w, List<String> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                w.write(',');
            }
            String v = values.get(i) == null ? "" : values.get(i);
            if (v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0) {
                v = '"' + v.replace("\"", "\"\"") + '"';
            }
            w.write(v);
        }
        w.write("\r\n");
    }
}
