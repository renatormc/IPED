package iped.rest.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.lucene.index.DocValuesType;
import org.apache.lucene.index.FieldInfos;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.MultiDocValues;
import org.apache.lucene.index.SortedDocValues;
import org.apache.lucene.index.SortedSetDocValues;

import iped.engine.search.DocValuesSortKeys;
import iped.engine.task.index.IndexItem;
import iped.properties.BasicProps;
import iped.rest.model.FacetResult;
import iped.rest.model.FacetResult.FacetValue;
import iped.rest.model.FieldInfo;

/** The indexed fields of the loaded cases, and the value counts (facets) of a field. */
public final class FieldCatalog {

    public static final int MAX_FACET_VALUES = 10000;

    private static final Set<String> DATE_BASIC = Set.of(BasicProps.CREATED, BasicProps.ACCESSED, BasicProps.MODIFIED,
            BasicProps.CHANGED, BasicProps.TIMESTAMP);

    private static final Set<String> INTEGER_BASIC = Set.of(BasicProps.ID, BasicProps.PARENTID, BasicProps.LENGTH,
            BasicProps.SUBITEMID, BasicProps.OFFSET);

    private static final Set<String> BOOLEAN_BASIC = Set.of(BasicProps.ISDIR, BasicProps.ISROOT, BasicProps.HASCHILD,
            BasicProps.DELETED, BasicProps.CARVED, BasicProps.SUBITEM, BasicProps.TIMEOUT, IndexItem.HAS_PREVIEW);

    /** Internal fields: big, binary or meaningless as a column. */
    private static final Set<String> HIDDEN = Set.of(BasicProps.CONTENT, BasicProps.THUMB);

    private static volatile Map<String, FieldInfo> fields;

    private FieldCatalog() {
    }

    /** The fields of the index, by name, in name order (basic properties first). */
    public static Map<String, FieldInfo> fields() {
        Map<String, FieldInfo> result = fields;
        if (result == null) {
            synchronized (FieldCatalog.class) {
                result = fields;
                if (result == null) {
                    fields = result = load(CaseIndex.reader());
                }
            }
        }
        return result;
    }

    public static FieldInfo field(String name) {
        FieldInfo info = name == null ? null : fields().get(name);
        if (info == null) {
            throw ApiErrors.badRequest("unknown field: " + name);
        }
        return info;
    }

    private static Map<String, FieldInfo> load(IndexReader reader) {
        List<FieldInfo> list = new ArrayList<>();
        for (org.apache.lucene.index.FieldInfo fi : FieldInfos.getMergedFieldInfos(reader)) {
            String name = fi.name;
            if (HIDDEN.contains(name) || name.startsWith(IndexItem.GEO_SSDV_PREFIX) || fi.getVectorDimension() > 0
                    || fi.getDocValuesType() == DocValuesType.BINARY) {
                continue;
            }
            FieldInfo info = new FieldInfo();
            info.name = name;
            info.basic = BasicProps.SET.contains(name);
            info.type = typeOf(name);
            DocValuesSortKeys.Type dvType = DocValuesSortKeys.getType(reader, name);
            info.sortable = dvType != DocValuesSortKeys.Type.NONE;
            info.facetable = dvType == DocValuesSortKeys.Type.SORTED || dvType == DocValuesSortKeys.Type.SORTED_SET;
            list.add(info);
        }
        list.sort(Comparator.comparing((FieldInfo f) -> !f.basic).thenComparing(f -> f.name.toLowerCase()));
        Map<String, FieldInfo> map = new LinkedHashMap<>();
        for (FieldInfo info : list) {
            map.put(info.name, info);
        }
        return Collections.unmodifiableMap(map);
    }

    private static String typeOf(String field) {
        if (DATE_BASIC.contains(field)) {
            return "date";
        }
        if (INTEGER_BASIC.contains(field)) {
            return "integer";
        }
        if (BOOLEAN_BASIC.contains(field)) {
            return "boolean";
        }
        Class<?> type = IndexItem.getMetadataTypes().get(field);
        if (type == null) {
            return "string";
        }
        if (type == java.util.Date.class) {
            return "date";
        }
        if (type == Boolean.class) {
            return "boolean";
        }
        if (IndexItem.isIntegerNumber(field)) {
            return "integer";
        }
        if (IndexItem.isRealNumber(field)) {
            return "real";
        }
        return "string";
    }

    // ---------------------------------------------------------------- facets

    /**
     * Counts the values of a field among the items.
     *
     * @param sortedIds
     *            Lucene ids of the multi-source reader, in index order
     * @param granularity
     *            year, month or day to group a date field, or null
     */
    public static FacetResult facet(int[] sortedIds, String field, String granularity, int limit) {
        FieldInfo info = field(field);
        if (!info.facetable) {
            throw ApiErrors.badRequest("field is not facetable: " + field);
        }
        int prefix = 0;
        if (granularity != null && !granularity.isEmpty()) {
            if (!"date".equals(info.type)) {
                throw ApiErrors.badRequest("granularity is only valid for date fields");
            }
            switch (granularity) {
                case "year":
                    prefix = 4;
                    break;
                case "month":
                    prefix = 7;
                    break;
                case "day":
                    prefix = 10;
                    break;
                default:
                    throw ApiErrors.badRequest("invalid granularity '" + granularity + "' (expected year, month or day)");
            }
        }
        if (limit < 1 || limit > MAX_FACET_VALUES) {
            throw ApiErrors.badRequest("invalid limit " + limit + " (expected 1.." + MAX_FACET_VALUES + ")");
        }

        FacetResult result = new FacetResult();
        result.field = field;
        result.total = sortedIds.length;
        Map<String, Integer> counts = new HashMap<>();
        try {
            IndexReader reader = CaseIndex.reader();
            Map<Long, int[]> ordCounts = new HashMap<>();
            if (DocValuesSortKeys.getType(reader, field) == DocValuesSortKeys.Type.SORTED) {
                SortedDocValues dv = MultiDocValues.getSortedValues(reader, field);
                for (int id : sortedIds) {
                    if (dv != null && dv.advanceExact(id)) {
                        ordCounts.computeIfAbsent((long) dv.ordValue(), k -> new int[1])[0]++;
                    } else {
                        result.missing++;
                    }
                }
                for (Map.Entry<Long, int[]> e : ordCounts.entrySet()) {
                    counts.merge(group(dv.lookupOrd(e.getKey().intValue()).utf8ToString(), prefix), e.getValue()[0],
                            Integer::sum);
                }
            } else {
                SortedSetDocValues dv = MultiDocValues.getSortedSetValues(reader, field);
                for (int id : sortedIds) {
                    if (dv != null && dv.advanceExact(id)) {
                        for (int i = 0; i < dv.docValueCount(); i++) {
                            ordCounts.computeIfAbsent(dv.nextOrd(), k -> new int[1])[0]++;
                        }
                    } else {
                        result.missing++;
                    }
                }
                for (Map.Entry<Long, int[]> e : ordCounts.entrySet()) {
                    counts.merge(group(dv.lookupOrd(e.getKey()).utf8ToString(), prefix), e.getValue()[0],
                            Integer::sum);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // empty strings are stored for items without the value (e.g. dates)
        Integer empty = counts.remove("");
        if (empty != null) {
            result.missing += empty;
        }

        List<FacetValue> values = new ArrayList<>(counts.size());
        counts.forEach((v, c) -> values.add(new FacetValue(v, c)));
        if (prefix > 0) {
            values.sort(Comparator.comparing(v -> v.value));
        } else {
            values.sort(Comparator.comparingInt((FacetValue v) -> -v.count).thenComparing(v -> v.value));
        }
        result.otherValues = Math.max(0, values.size() - limit);
        result.values = values.size() > limit ? new ArrayList<>(values.subList(0, limit)) : values;
        return result;
    }

    private static String group(String value, int prefix) {
        return prefix > 0 && value.length() >= prefix ? value.substring(0, prefix) : value;
    }
}
