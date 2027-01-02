package iped.mcp.tools;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

import iped.mcp.ToolException;

public class HelpersTest {

    @Test
    public void foldKeepsPositions() {
        String text = "Ação São PAULO";
        String folded = ContentTools.fold(text);
        assertEquals(text.length(), folded.length());
        assertEquals("acao sao paulo", folded);
    }

    @Test
    public void safeFileNames() {
        assertEquals("a_b_c.txt", ExportTools.safe("a/b:c.txt"));
        assertEquals("_con.txt", ExportTools.safe("con.txt"));
        assertEquals("name_", ExportTools.safe("name. "));
        String longName = "x".repeat(300) + ".pdf";
        String safe = ExportTools.safe(longName);
        assertEquals(150, safe.length());
        assertTrue(safe.endsWith(".pdf"));
    }

    @Test
    public void exportPathsStayInTheRoot() {
        Path root = Path.of(System.getProperty("java.io.tmpdir"), "iped-mcp-test-root").toAbsolutePath();
        Path previous = ExportTools.exportRoot();
        ExportTools.setExportRoot(root);
        try {
            assertEquals(root.resolve("a").resolve("b"), ExportTools.resolve("a/b", "x"));
            assertEquals(root.resolve("x"), ExportTools.resolve(null, "x"));
            assertEquals(root.resolve("c"), ExportTools.resolve(root.resolve("c").toString(), "x"));
            for (String bad : new String[] { "../a", "a/../../b", Path.of("/elsewhere").toAbsolutePath().toString() }) {
                try {
                    ExportTools.resolve(bad, "x");
                    throw new AssertionError("accepted " + bad);
                } catch (ToolException expected) {
                    // ok
                }
            }
        } finally {
            ExportTools.setExportRoot(previous);
        }
    }

    @Test
    public void csvQuoting() throws Exception {
        StringWriter w = new StringWriter();
        ExportTools.csvLine(w, List.of("a", "b,c", "d\"e", ""));
        assertEquals("a,\"b,c\",\"d\"\"e\",\r\n", w.toString());
    }

    @Test
    public void hexDump() {
        StringBuilder sb = new StringBuilder();
        ContentTools.hexDump("AB\n".getBytes(), 3, 16, sb);
        assertTrue(sb.toString(), sb.toString().startsWith("00000010  41 42 0a "));
        assertTrue(sb.toString().endsWith("|AB.|\n"));
    }
}
