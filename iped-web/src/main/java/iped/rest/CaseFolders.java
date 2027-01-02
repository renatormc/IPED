package iped.rest;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

import iped.engine.data.IPEDSource;
import iped.engine.webapi.Sources;

/**
 * Processed cases given as folders (the {@code -s} option), instead of the JSON
 * list that {@link Sources#init(String)} reads.
 */
public final class CaseFolders {

    private CaseFolders() {
    }

    /**
     * Source id to case folder. The id is the folder name, made unique with a
     * suffix (_2, _3...). A folder given more than once is used once.
     *
     * @throws IllegalArgumentException
     *             if a folder is not a processed case
     */
    public static Map<String, File> ids(List<File> folders) {
        Set<File> dirs = new LinkedHashSet<>();
        for (File folder : folders) {
            // normalized, so that "." has the name of the folder
            File dir = folder.toPath().toAbsolutePath().normalize().toFile();
            if (!IPEDSource.checkIfIsCaseFolder(dir)) {
                throw new IllegalArgumentException("not a processed IPED case (no iped/index inside): " + dir);
            }
            dirs.add(dir);
        }
        Map<String, File> ids = new LinkedHashMap<>();
        for (File dir : dirs) {
            String base = dir.getName().isEmpty() ? "case" : dir.getName();
            String id = base;
            for (int n = 2; ids.containsKey(id); n++) {
                id = base + "_" + n;
            }
            ids.put(id, dir);
        }
        return ids;
    }

    /** Writes the cases to a temporary JSON file, deleted on exit, and returns its path. */
    @SuppressWarnings("unchecked")
    public static String writeSources(Map<String, File> ids) throws IOException {
        JSONArray arr = new JSONArray();
        ids.forEach((id, dir) -> {
            JSONObject source = new JSONObject();
            source.put("id", id);
            source.put("path", dir.getPath());
            arr.add(source);
        });
        File file = File.createTempFile("iped-sources", ".json");
        file.deleteOnExit();
        Files.writeString(file.toPath(), arr.toJSONString(), StandardCharsets.UTF_8);
        return file.getPath();
    }
}
