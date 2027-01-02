package iped.rest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.JSONValue;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CaseFoldersTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File newCase(String path) throws Exception {
        Path dir = tmp.getRoot().toPath().toAbsolutePath().normalize().resolve(path);
        for (String sub : new String[] { "index", "lib", "data" }) {
            Files.createDirectories(dir.resolve("iped").resolve(sub));
        }
        return dir.toFile();
    }

    @Test
    public void idIsTheFolderName() throws Exception {
        File a = newCase("a/pen");
        File b = newCase("b/pen");
        File c = newCase("phone");
        Map<String, File> ids = CaseFolders.ids(List.of(a, b, c, new File(a, "."), new File(c, "../a/pen")));
        assertEquals(List.of("pen", "pen_2", "phone"), new ArrayList<>(ids.keySet()));
        assertEquals(List.of(a, b, c), new ArrayList<>(ids.values()));
    }

    @Test
    public void rejectsOtherFolders() {
        assertThrows(IllegalArgumentException.class, () -> CaseFolders.ids(List.of(tmp.getRoot())));
    }

    @Test
    public void writesTheJsonOfSources() throws Exception {
        File dir = newCase("perícia 1");
        String file = CaseFolders.writeSources(CaseFolders.ids(List.of(dir)));
        JSONArray arr = (JSONArray) JSONValue.parseWithException(Files.readString(Path.of(file)));
        assertEquals(1, arr.size());
        assertEquals("perícia 1", ((JSONObject) arr.get(0)).get("id"));
        assertEquals(dir.getPath(), ((JSONObject) arr.get(0)).get("path"));
    }
}
