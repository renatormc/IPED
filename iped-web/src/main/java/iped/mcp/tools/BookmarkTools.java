package iped.mcp.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import com.fasterxml.jackson.databind.JsonNode;

import iped.data.IItemId;
import iped.data.IMultiBookmarks;
import iped.mcp.Args;
import iped.mcp.CaseLoader;
import iped.mcp.Schema;
import iped.mcp.Tool;
import iped.mcp.ToolException;
import iped.rest.service.BookmarkLock;
import iped.rest.service.CaseIndex;

/**
 * Tools to classify items: bookmarks and checked items, the same ones as in the
 * analysis app, saved in the case.
 */
public final class BookmarkTools {

    private static final int DEFAULT_LIMIT = 10000;
    private static final int MAX_LIMIT = 1_000_000;

    private BookmarkTools() {
    }

    public static List<Tool> all() {
        return List.of(listBookmarks(), locked(createBookmark()), locked(addToBookmark()),
                locked(removeFromBookmark()), locked(renameBookmark()), locked(deleteBookmark()),
                locked(setChecked()));
    }

    /** The tool, holding the lock of the changes made by the web API. */
    private static Tool locked(Tool t) {
        return new Tool(t.name(), t.description(), t.inputSchema(), t.readOnly(), t.destructive(), args -> {
            BookmarkLock.LOCK.lock();
            try {
                return t.handler().call(args);
            } finally {
                BookmarkLock.LOCK.unlock();
            }
        });
    }

    /**
     * Saves at once; or, when shared with the REST server, in the thread that saves
     * the changes of the web API: it replaces the file, and could undo a direct save.
     */
    private static void save(IMultiBookmarks mb) {
        mb.saveState(!CaseLoader.shared());
    }

    private static IMultiBookmarks bookmarks() {
        CaseLoader.await();
        return CaseIndex.multi().getMultiBookmarks();
    }

    private static String existing(IMultiBookmarks mb, String name) {
        if (!mb.getBookmarkSet().contains(name)) {
            throw new ToolException("bookmark not found: " + name + " (existing: " + new TreeSet<>(mb.getBookmarkSet())
                    + ")");
        }
        return name;
    }

    private static Tool listBookmarks() {
        return new Tool("list_bookmarks", "Bookmarks of the case with their item counts and comments.",
                Schema.object().build(), true, args -> {
                    IMultiBookmarks mb = bookmarks();
                    List<Map<String, Object>> list = new ArrayList<>();
                    for (String name : new TreeSet<>(mb.getBookmarkSet())) {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("name", name);
                        m.put("count", mb.getBookmarkCount(name));
                        String comment = mb.getBookmarkComment(name);
                        if (comment != null && !comment.isBlank()) {
                            m.put("comment", comment);
                        }
                        list.add(m);
                    }
                    return Map.of("bookmarks", list, "checkedItems", mb.getTotalChecked());
                });
    }

    private static Tool createBookmark() {
        return new Tool("create_bookmark",
                "Create a bookmark, or change the comment of an existing one. The comment should say what the "
                        + "bookmark holds and why (it goes to the report).",
                Schema.object().string("name", "Bookmark name").string("comment", "Description of the bookmark")
                        .required("name").build(),
                false, args -> {
                    IMultiBookmarks mb = bookmarks();
                    String name = Args.requiredString(args, "name").trim();
                    boolean created = !mb.getBookmarkSet().contains(name);
                    if (created) {
                        mb.newBookmark(name);
                    }
                    String comment = Args.string(args, "comment");
                    if (comment != null) {
                        mb.setBookmarkComment(name, comment);
                    }
                    save(mb);
                    return (created ? "created bookmark: " : "updated bookmark: ") + name;
                });
    }

    private static Tool addToBookmark() {
        Schema s = Selection.schema(Schema.object(), "add")
                .string("bookmark", "Bookmark name")
                .bool("create", "Create the bookmark if it does not exist. Default: true")
                .integer("limit", "Refuse if more items are selected, 1 to " + MAX_LIMIT + ". Default: "
                        + DEFAULT_LIMIT)
                .required("bookmark");
        return new Tool("add_to_bookmark",
                "Add items to a bookmark: a list of items, or all the items of a filter (e.g. every result of a "
                        + "query). Saved in the case, visible in the analysis app.",
                s.build(), false, args -> {
                    IMultiBookmarks mb = bookmarks();
                    String name = Args.requiredString(args, "bookmark").trim();
                    boolean create = !mb.getBookmarkSet().contains(name);
                    if (create && !Args.bool(args, "create", true)) {
                        existing(mb, name);
                    }
                    // the selection is checked before the bookmark is created
                    int[] ids = Selection.luceneIds(args, Args.integer(args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT));
                    if (create) {
                        mb.newBookmark(name);
                    }
                    mb.addBookmark(Selection.itemIds(ids), name);
                    save(mb);
                    return "added " + ids.length + " items to bookmark '" + name + "', which now has "
                            + mb.getBookmarkCount(name) + " items";
                });
    }

    private static Tool removeFromBookmark() {
        Schema s = Selection.schema(Schema.object(), "remove")
                .string("bookmark", "Bookmark name")
                .integer("limit", "Refuse if more items are selected, 1 to " + MAX_LIMIT + ". Default: "
                        + DEFAULT_LIMIT)
                .required("bookmark");
        return new Tool("remove_from_bookmark", "Remove items from a bookmark (the items stay in the case).",
                s.build(), false, args -> {
                    IMultiBookmarks mb = bookmarks();
                    String name = existing(mb, Args.requiredString(args, "bookmark").trim());
                    int[] ids = Selection.luceneIds(args, Args.integer(args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT));
                    mb.removeBookmark(Selection.itemIds(ids), name);
                    save(mb);
                    return "removed " + ids.length + " items from bookmark '" + name + "', which now has "
                            + mb.getBookmarkCount(name) + " items";
                });
    }

    private static Tool renameBookmark() {
        return new Tool("rename_bookmark", "Rename a bookmark.",
                Schema.object().string("name", "Current name").string("newName", "New name")
                        .required("name", "newName").build(),
                false, args -> {
                    IMultiBookmarks mb = bookmarks();
                    String name = existing(mb, Args.requiredString(args, "name").trim());
                    String newName = Args.requiredString(args, "newName").trim();
                    if (mb.getBookmarkSet().contains(newName)) {
                        throw new ToolException("a bookmark named '" + newName + "' already exists");
                    }
                    mb.renameBookmark(name, newName);
                    save(mb);
                    return "renamed bookmark '" + name + "' to '" + newName + "'";
                });
    }

    private static Tool deleteBookmark() {
        return new Tool("delete_bookmark",
                "Delete a bookmark (its items stay in the case). Ask the user before deleting a bookmark you "
                        + "did not create.",
                Schema.object().string("name", "Bookmark name").required("name").build(), false, true, args -> {
                    IMultiBookmarks mb = bookmarks();
                    String name = existing(mb, Args.requiredString(args, "name").trim());
                    int count = mb.getBookmarkCount(name);
                    mb.delBookmark(name);
                    save(mb);
                    return "deleted bookmark '" + name + "' (" + count + " items)";
                });
    }

    private static Tool setChecked() {
        Schema s = Selection.schema(Schema.object(), "check or uncheck")
                .bool("checked", "true to check, false to uncheck. Default: true")
                .integer("limit", "Refuse if more items are selected, 1 to " + MAX_LIMIT + ". Default: "
                        + DEFAULT_LIMIT);
        return new Tool("set_checked",
                "Check or uncheck items (the check boxes of the analysis app, used to select items to export "
                        + "or report). Filter checked items with checkedOnly.",
                s.build(), false, args -> {
                    IMultiBookmarks mb = bookmarks();
                    boolean value = Args.bool(args, "checked", true);
                    int[] ids = Selection.luceneIds(args, Args.integer(args, "limit", DEFAULT_LIMIT, 1, MAX_LIMIT));
                    for (IItemId id : Selection.itemIds(ids)) {
                        mb.setChecked(value, id);
                    }
                    save(mb);
                    return (value ? "checked " : "unchecked ") + ids.length + " items; " + mb.getTotalChecked()
                            + " items are checked";
                });
    }
}
