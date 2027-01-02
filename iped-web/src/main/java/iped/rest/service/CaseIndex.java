package iped.rest.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.lucene.document.Document;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.IndexableField;
import org.apache.lucene.index.MultiDocValues;
import org.apache.lucene.index.NumericDocValues;
import org.apache.lucene.index.Term;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.RegexpQuery;
import org.apache.lucene.util.automaton.TooComplexToDeterminizeException;

import iped.data.IItemId;
import iped.data.IMultiBookmarks;
import iped.engine.data.IPEDMultiSource;
import iped.engine.data.IPEDSource;
import iped.engine.data.ItemId;
import iped.engine.search.DocValuesSortKeys;
import iped.engine.search.DocValuesSortKeys.DocRanks;
import iped.engine.search.IPEDSearcher;
import iped.engine.search.QueryBuilder;
import iped.engine.webapi.Sources;
import iped.properties.BasicProps;
import iped.rest.model.ItemFilter;
import iped.rest.model.ItemRef;
import iped.rest.model.SortSpec;

/**
 * Access to the index of the loaded cases, shared by the resources of the REST
 * API.
 * <p>
 * Results are handled as Lucene ids of the multi-source reader
 * ({@link Sources#multiSource}), the same for one or several cases, so that
 * sorting and facets work the same way for both.
 */
public final class CaseIndex {

    /** Date fields accepted by {@link ItemFilter#dateField}. */
    public static final List<String> DATE_FIELDS = Arrays.asList(BasicProps.MODIFIED, BasicProps.ACCESSED,
            BasicProps.CREATED, BasicProps.CHANGED);

    public static final int MAX_SORT_KEYS = 5;

    private static final int MAX_REGEX_LENGTH = 128;

    /** A /regex/ span of the query, after the slashes are escaped (see prepareQ). */
    private static final Pattern REGEX_SPAN = Pattern
            .compile("(?:(?<![^\\s(:+\\-!&|])|\\G(?!^))\\\\/([^\\\\/\\s]+)\\\\/(?=$|[\\s)^&|]|\\\\/)");

    /** Sort ranks of all documents, per field, computed on the first sort by it. */
    private static final Map<String, DocRanks> ranksCache = new ConcurrentHashMap<>();

    private CaseIndex() {
    }

    public static IPEDMultiSource multi() {
        IPEDMultiSource multi = Sources.multiSource;
        if (multi == null) {
            throw ApiErrors.unavailable("no case loaded");
        }
        return multi;
    }

    public static IndexReader reader() {
        return multi().getReader();
    }

    // ---------------------------------------------------------------- ids

    /** Index of a source in the multi-source, or 404. */
    public static int sourceIndex(String sourceID) {
        Integer index = sourceID == null ? null : Sources.sourceStringToInt.get(sourceID);
        if (index == null) {
            throw ApiErrors.notFound("source not found: " + sourceID);
        }
        return index;
    }

    public static IPEDSource source(String sourceID) {
        return multi().getAtomicSourceBySourceId(sourceIndex(sourceID));
    }

    /** Lucene id in the multi-source reader of an item, or 404. */
    public static int luceneId(ItemRef ref) {
        if (ref == null) {
            throw ApiErrors.badRequest("missing item reference");
        }
        int sourceIndex = sourceIndex(ref.sourceID);
        IPEDSource source = multi().getAtomicSourceBySourceId(sourceIndex);
        int luceneId;
        try {
            luceneId = source.getLuceneId(ref.id);
        } catch (IndexOutOfBoundsException e) {
            luceneId = -1;
        }
        if (luceneId < 0) {
            throw ApiErrors.notFound("item not found: " + ref.sourceID + "/" + ref.id);
        }
        return luceneId + multi().getBaseLuceneId(source);
    }

    public static IItemId itemId(int luceneId) {
        return multi().getItemId(luceneId);
    }

    public static ItemRef ref(int luceneId) {
        IItemId itemId = itemId(luceneId);
        return new ItemRef(Sources.sourceIntToString.get(itemId.getSourceId()), itemId.getId());
    }

    // ---------------------------------------------------------------- search

    /**
     * Lucene ids (multi-source reader) of the items selected by the filter, in
     * index order.
     */
    public static int[] search(ItemFilter filter) {
        IPEDSource scope = multi();
        boolean treeQuery = false;
        List<String> clauses = new ArrayList<>();

        String q = filter.q == null ? "" : filter.q.trim();
        if (!q.isEmpty()) {
            clauses.add(prepareQ(q));
        }
        addTermClause(clauses, BasicProps.CATEGORY, filter.categories, false);
        addTermClause(clauses, BasicProps.CONTENTTYPE, filter.contentTypes, false);
        addTermClause(clauses, BasicProps.TYPE, filter.types, true);
        String dateClause = dateClause(filter.dateField, filter.dateFrom, filter.dateTo);
        if (dateClause != null) {
            clauses.add(dateClause);
        }

        if (filter.sourceID != null && !filter.sourceID.isEmpty()) {
            scope = source(filter.sourceID);
        }
        if (filter.parent != null) {
            if (filter.sourceID != null && !filter.sourceID.isEmpty() && !filter.sourceID.equals(filter.parent.sourceID)) {
                throw ApiErrors.badRequest("parent belongs to another source than sourceID");
            }
            // the same query of the evidence tree of the analysis app (TreeViewModel)
            int parentLuceneId = luceneId(filter.parent);
            String uuid = storedValue(parentLuceneId, BasicProps.EVIDENCE_UUID);
            scope = source(filter.parent.sourceID);
            clauses.add(BasicProps.PARENTID + ":" + filter.parent.id + " && " + BasicProps.EVIDENCE_UUID + ":" + uuid);
            // virtual tree nodes (e.g. folders added to the tree) are children too
            treeQuery = true;
        }
        if (Boolean.TRUE.equals(filter.containersOnly)) {
            clauses.add(BasicProps.ISDIR + ":true || " + BasicProps.HASCHILD + ":true");
            treeQuery = true;
        }

        String text = clauses.isEmpty() ? "" : "(" + String.join(") AND (", clauses) + ")";
        int[] ids = search(scope, text, treeQuery);

        boolean checkedOnly = Boolean.TRUE.equals(filter.checkedOnly);
        Set<String> bookmarks = nonEmpty(filter.bookmarks);
        if (checkedOnly || bookmarks != null) {
            IMultiBookmarks mb = multi().getMultiBookmarks();
            if (bookmarks != null) {
                for (String b : bookmarks) {
                    if (!mb.getBookmarkSet().contains(b)) {
                        throw ApiErrors.badRequest("bookmark not found: " + b);
                    }
                }
            }
            ids = Arrays.stream(ids).filter(id -> {
                IItemId itemId = itemId(id);
                return (!checkedOnly || mb.isChecked(itemId)) && (bookmarks == null || mb.hasBookmark(itemId, bookmarks));
            }).toArray();
        }
        return ids;
    }

    /**
     * Runs a query given in the syntax of the analysis app on a source, returning
     * Lucene ids of the multi-source reader in index order.
     */
    public static int[] search(IPEDSource scope, String text, boolean treeQuery) {
        Query query;
        try {
            query = text.isEmpty() ? new MatchAllDocsQuery() : new QueryBuilder(scope).getQuery(text);
        } catch (Exception e) {
            throw ApiErrors.badRequest("invalid query: " + text);
        }
        IPEDSearcher searcher = new IPEDSearcher(scope, query);
        searcher.setNoScoring(true);
        searcher.setTreeQuery(treeQuery);
        int[] ids;
        try {
            ids = searcher.luceneSearch().getLuceneIds().clone();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (scope != multi()) {
            int base = multi().getBaseLuceneId(scope);
            for (int i = 0; i < ids.length; i++) {
                ids[i] += base;
            }
        }
        Arrays.sort(ids);
        return ids;
    }

    /**
     * Escapes every '/' of q and restores balanced /pattern/ spans, so the parser
     * builds a regex query for them, as in the analysis app. Same as the web API
     * search (iped.engine.webapi.Search#prepareQ).
     */
    static String prepareQ(String q) {
        String escaped = q.replaceAll("/", "\\\\/");
        Matcher matcher = REGEX_SPAN.matcher(escaped);
        if (!matcher.find()) {
            return escaped;
        }
        StringBuilder out = new StringBuilder(escaped.length());
        int last = 0;
        do {
            String pattern = matcher.group(1);
            if (pattern.length() > MAX_REGEX_LENGTH) {
                throw ApiErrors.badRequest("invalid regex in q: /" + pattern + "/ exceeds " + MAX_REGEX_LENGTH
                        + " characters");
            }
            try {
                new RegexpQuery(new Term(BasicProps.CONTENT, pattern));
            } catch (IllegalArgumentException | TooComplexToDeterminizeException e) {
                throw ApiErrors.badRequest("invalid regex in q: /" + pattern + "/ (" + e.getMessage() + ")");
            }
            out.append(escaped, last, matcher.start()).append('/').append(pattern).append('/');
            last = matcher.end();
        } while (matcher.find());
        out.append(escaped, last, escaped.length());
        return out.toString();
    }

    private static void addTermClause(List<String> clauses, String field, List<String> values, boolean stripDot) {
        if (values == null) {
            return;
        }
        List<String> terms = new ArrayList<>();
        for (String value : values) {
            if (value == null) {
                continue;
            }
            value = value.trim();
            if (stripDot && value.startsWith(".")) {
                value = value.substring(1).trim();
            }
            if (!value.isEmpty()) {
                terms.add(field + ":\"" + QueryBuilder.escape(value) + "\"");
            }
        }
        if (!terms.isEmpty()) {
            clauses.add(String.join(" OR ", terms));
        }
    }

    private static String dateClause(String field, String from, String to) {
        boolean hasFrom = from != null && !from.trim().isEmpty();
        boolean hasTo = to != null && !to.trim().isEmpty();
        if (!hasFrom && !hasTo) {
            return null;
        }
        if (field == null || field.isEmpty()) {
            field = BasicProps.MODIFIED;
        } else if (!DATE_FIELDS.contains(field)) {
            throw ApiErrors.badRequest("invalid dateField '" + field + "' (expected one of " + DATE_FIELDS + ")");
        }
        LocalDate fromDate = hasFrom ? parseDate("dateFrom", from.trim()) : null;
        LocalDate toDate = hasTo ? parseDate("dateTo", to.trim()) : null;
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw ApiErrors.badRequest("dateFrom is after dateTo");
        }
        // items without the date have an empty value, which an open lower bound would match
        String lower = fromDate == null ? "0000-01-01T00:00:00Z" : fromDate + "T00:00:00Z";
        String upper = toDate == null ? "*" : toDate + "T23:59:59Z";
        return field + ":[" + lower + " TO " + upper + "]";
    }

    private static LocalDate parseDate(String param, String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw ApiErrors.badRequest("invalid " + param + " '" + value + "' (expected YYYY-MM-DD)");
        }
    }

    private static Set<String> nonEmpty(Collection<String> values) {
        if (values == null) {
            return null;
        }
        Set<String> set = new HashSet<>();
        for (String v : values) {
            if (v != null && !v.isEmpty()) {
                set.add(v);
            }
        }
        return set.isEmpty() ? null : set;
    }

    // ---------------------------------------------------------------- sort

    /** Returns the ids sorted by the keys, ties in the given order. */
    public static int[] sort(int[] ids, List<SortSpec> sort) {
        if (sort == null || sort.isEmpty() || ids.length < 2) {
            return ids;
        }
        if (sort.size() > MAX_SORT_KEYS) {
            throw ApiErrors.badRequest("at most " + MAX_SORT_KEYS + " sort keys");
        }
        int[][] keys = new int[sort.size()][];
        boolean[] desc = new boolean[sort.size()];
        for (int k = 0; k < sort.size(); k++) {
            SortSpec spec = sort.get(k);
            if (spec == null || spec.field == null || spec.field.isEmpty()) {
                throw ApiErrors.badRequest("sort key without field");
            }
            keys[k] = ranks(spec.field).get(ids);
            desc[k] = spec.desc;
        }
        int[] order = DocValuesSortKeys.sortRows(keys, desc);
        int[] sorted = new int[ids.length];
        for (int i = 0; i < order.length; i++) {
            sorted[i] = ids[order[i]];
        }
        return sorted;
    }

    private static DocRanks ranks(String field) {
        DocRanks ranks = ranksCache.get(field);
        if (ranks == null) {
            try {
                ranks = DocValuesSortKeys.loadDocRanks(reader(), field);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            if (ranks == null) {
                throw ApiErrors.badRequest("field is not sortable: " + field);
            }
            ranksCache.put(field, ranks);
        }
        return ranks;
    }

    /** Sum of the sizes of the items; ids must be in index order. */
    public static long totalSize(int[] sortedIds) {
        long total = 0;
        try {
            NumericDocValues sizes = MultiDocValues.getNumericValues(reader(), BasicProps.LENGTH);
            if (sizes == null) {
                return 0;
            }
            for (int id : sortedIds) {
                if (sizes.advanceExact(id)) {
                    total += sizes.longValue();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return total;
    }

    // ---------------------------------------------------------------- stored fields

    public static Document document(int luceneId, Set<String> fields) {
        try {
            return fields == null ? multi().storedFields().document(luceneId)
                    : multi().storedFields().document(luceneId, fields);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String storedValue(int luceneId, String field) {
        List<String> values = values(document(luceneId, Set.of(field)), field);
        return values.isEmpty() ? null : values.get(0);
    }

    /** Values of a field as text: strings as they are, numbers converted, binary ones left out. */
    public static List<String> values(Document doc, String field) {
        List<String> values = new ArrayList<>();
        for (IndexableField f : doc.getFields(field)) {
            if (f.stringValue() != null) {
                values.add(f.stringValue());
            } else if (f.numericValue() != null) {
                values.add(f.numericValue().toString());
            }
        }
        return values;
    }

    /** Values of the given fields, in the given order, leaving out the ones without value. */
    public static Map<String, List<String>> values(Document doc, Collection<String> fields) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (String field : fields) {
            List<String> values = values(doc, field);
            if (!values.isEmpty()) {
                map.put(field, values);
            }
        }
        return map;
    }
}
