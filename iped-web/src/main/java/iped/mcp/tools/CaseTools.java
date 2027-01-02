package iped.mcp.tools;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;

import iped.data.IIPEDSource;
import iped.data.IMultiBookmarks;
import iped.engine.data.IPEDSource;
import iped.engine.webapi.CaseSummary;
import iped.engine.webapi.Sources;
import iped.mcp.Args;
import iped.mcp.CaseLoader;
import iped.mcp.Schema;
import iped.mcp.Tool;
import iped.rest.api.CategoriesResource;
import iped.rest.model.FieldInfo;
import iped.rest.service.CaseIndex;
import iped.rest.service.FieldCatalog;

/** Tools to open a case and get an overview of it. */
public final class CaseTools {

    private static final int MAX_KEYWORDS = 200;

    private CaseTools() {
    }

    public static List<Tool> all() {
        return List.of(openCase(), caseInfo(), listFields(), listCategories());
    }

    private static Tool openCase() {
        return new Tool("open_case",
                "Open a processed IPED case (the output folder of the processing, which has an 'iped' subfolder). "
                        + "Only needed when the server was started without --case. Only one call per server run.",
                Schema.object().stringArray("paths", "Folders of the processed cases to open together")
                        .required("paths").build(),
                true, args -> {
                    List<File> dirs = new ArrayList<>();
                    for (String p : Args.strings(args, "paths")) {
                        dirs.add(new File(p));
                    }
                    if (dirs.isEmpty()) {
                        throw new iped.mcp.ToolException("missing argument: paths");
                    }
                    CaseLoader.start(dirs, null);
                    CaseLoader.await();
                    return caseInfo(Args.MAPPER.createObjectNode());
                });
    }

    private static Tool caseInfo() {
        return new Tool("case_info",
                "Overview of the open case: sources (cases) and their ids, total items, item counts of the top "
                        + "categories, period of the modified dates, bookmarks with counts and comments, and the "
                        + "keyword lists searched during processing. Call it first.",
                Schema.object().string("sourceID", "Only this source. Empty: all loaded sources.")
                        .integer("topCategories", "Number of categories to list, 1 to 256. Default: 40").build(),
                true, CaseTools::caseInfo);
    }

    static Object caseInfo(JsonNode args) throws Exception {
        CaseLoader.await();
        String sourceID = Args.string(args, "sourceID");
        int top = Args.integer(args, "topCategories", 40, 1, 256);
        Map<String, Object> result = new LinkedHashMap<>();

        List<Map<String, Object>> sources = new ArrayList<>();
        for (IIPEDSource s : CaseIndex.multi().getAtomicSources()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sourceID", Sources.sourceIntToString.get(s.getSourceId()));
            m.put("path", s.getCaseDir().getPath());
            m.put("totalItems", s.getTotalItems());
            sources.add(m);
        }
        result.put("sources", sources);
        result.put("summary",
                new CaseSummary().summary(sourceID == null ? "" : sourceID, String.valueOf(top)).getEntity());

        IMultiBookmarks mb = CaseIndex.multi().getMultiBookmarks();
        List<Map<String, Object>> bookmarks = new ArrayList<>();
        for (String name : new TreeSet<>(mb.getBookmarkSet())) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", name);
            m.put("count", mb.getBookmarkCount(name));
            String comment = mb.getBookmarkComment(name);
            if (comment != null && !comment.isBlank()) {
                m.put("comment", comment);
            }
            bookmarks.add(m);
        }
        result.put("bookmarks", bookmarks);
        result.put("checkedItems", mb.getTotalChecked());

        IPEDSource scope = sourceID == null || sourceID.isEmpty() ? CaseIndex.multi() : CaseIndex.source(sourceID);
        List<String> keywords = new ArrayList<>(scope.getKeywords());
        if (!keywords.isEmpty()) {
            result.put("processingKeywords",
                    keywords.size() > MAX_KEYWORDS ? keywords.subList(0, MAX_KEYWORDS) : keywords);
        }
        return result;
    }

    private static Tool listFields() {
        return new Tool("list_fields",
                "Indexed fields (properties and metadata) with their type (string, integer, real, date, boolean), "
                        + "and whether they can be sorted (sort in search_items) or counted (count_values). There "
                        + "are hundreds: filter by part of the name, e.g. 'whatsapp', 'gps', 'exif', 'Communication'.",
                Schema.object().string("contains", "Only fields whose name contains this text (case ignored)")
                        .bool("basicOnly", "Only the basic properties of every item (name, path, size, dates...)")
                        .build(),
                true, args -> {
                    CaseLoader.await();
                    String contains = Args.string(args, "contains");
                    String needle = contains == null ? null : contains.toLowerCase(Locale.ROOT);
                    boolean basicOnly = Args.bool(args, "basicOnly", false);
                    List<FieldInfo> list = new ArrayList<>();
                    for (FieldInfo f : FieldCatalog.fields().values()) {
                        if ((!basicOnly || f.basic)
                                && (needle == null || f.name.toLowerCase(Locale.ROOT).contains(needle))) {
                            list.add(f);
                        }
                    }
                    return list;
                });
    }

    private static Tool listCategories() {
        return new Tool("list_categories",
                "Category tree of the case with item counts (including subcategories): documents, images, "
                        + "e-mails, chats, contacts, call logs, browser history, GPS... Use the 'name' values in "
                        + "the categories filter.",
                Schema.object().string("sourceID", "Only this source. Empty: all loaded sources.").build(), true,
                args -> {
                    CaseLoader.await();
                    String sourceID = Args.string(args, "sourceID");
                    return new CategoriesResource().tree(sourceID == null ? "" : sourceID);
                });
    }
}
