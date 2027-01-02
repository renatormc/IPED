package iped.mcp;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import iped.engine.data.IPEDSource;
import iped.mcp.gui.SetupWindow;
import iped.mcp.tools.BookmarkTools;
import iped.mcp.tools.CaseTools;
import iped.mcp.tools.ContentTools;
import iped.mcp.tools.ExportTools;
import iped.mcp.tools.SearchTools;

/**
 * MCP server of processed IPED cases, for AI agents (Claude Code, opencode,
 * Claude Desktop...). The agent's client starts it and talks MCP on its stdin
 * and stdout:
 *
 * <pre>
 * java -jar iped-web.jar mcp -s D:\cases\case1 [-s ...] [--export-dir=D:\exports] [--require-gui]
 * </pre>
 *
 * With {@code --require-gui} it runs only while a setup window is open (see
 * {@link GuiLock}): the configurations the window writes use it.
 * <p>
 * With {@code --gui} it opens instead a window that writes, in the folder of a
 * case, the configuration of an agent CLI (Claude Code, opencode, Antigravity)
 * that starts this server on the case.
 */
public class Main {

    private static final String INSTRUCTIONS = "iped/mcp/instructions.md";

    /** Log4j2 configuration that logs to stderr: stdout carries the protocol. */
    private static final String LOG_CONFIG = "iped/mcp/log4j2-mcp.xml";

    public static void main(String[] args) throws Exception {
        if (Arrays.asList(args).contains("--gui")) {
            openGui(args);
            return;
        }
        // stdout carries the protocol only: whatever the engine and libraries print goes to stderr
        PrintStream protocolOut = new PrintStream(new FileOutputStream(FileDescriptor.out), false,
                StandardCharsets.UTF_8);
        System.setOut(System.err);
        if (System.getProperty("log4j2.configurationFile") == null
                && System.getProperty("log4j.configurationFile") == null) {
            System.setProperty("log4j2.configurationFile", "classpath:" + LOG_CONFIG);
        }

        List<File> cases = new ArrayList<>();
        String sources = null;
        boolean requireGui = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--case=")) {
                cases.add(new File(arg.substring("--case=".length())));
            } else if (arg.equals("-s") && i + 1 < args.length) {
                cases.add(new File(args[++i]));
            } else if (arg.startsWith("--sources=")) {
                sources = arg.substring("--sources=".length());
            } else if (arg.startsWith("--export-dir=")) {
                ExportTools.setExportRoot(Path.of(arg.substring("--export-dir=".length())));
            } else if (arg.equals("--require-gui")) {
                requireGui = true;
            } else {
                printHelp();
                System.exit(arg.equals("--help") || arg.equals("-h") ? 0 : 1);
            }
        }
        if (!cases.isEmpty() && sources != null) {
            System.err.println("use -s (--case) or --sources, not both");
            System.exit(1);
        }
        if (requireGui) {
            Path lock = GuiLock.defaultFile();
            if (!GuiLock.isHeld(lock)) {
                System.err.println("This IPED MCP server runs only while the setup window (IPED-McpServer) is open:"
                        + " open it, then restart the agent or reconnect its MCP servers.");
                System.exit(1);
            }
            GuiLock.exitWhenReleased(lock, 2000);
        }
        if (!cases.isEmpty() || sources != null) {
            try {
                CaseLoader.start(cases, sources);
            } catch (ToolException e) {
                System.err.println(e.getMessage());
                System.exit(1);
            }
        }

        McpServer server = new McpServer(protocolOut, instructions(), tools());
        System.err.println("IPED MCP server ready (stdio); export folder: " + ExportTools.exportRoot());
        server.run(System.in);
        // the client closed stdin: the engine may have non-daemon threads
        System.exit(0);
    }

    /**
     * The setup window, with the case and export folder of the options, if given.
     * Without a case, the current folder if it is a case: IPED-McpServer.exe runs
     * from the folder of the case it was copied to.
     */
    private static void openGui(String[] args) {
        File caseDir = null;
        File exportDir = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.startsWith("--case=")) {
                caseDir = new File(arg.substring("--case=".length()));
            } else if (arg.equals("-s") && i + 1 < args.length) {
                caseDir = new File(args[++i]);
            } else if (arg.startsWith("--export-dir=")) {
                exportDir = new File(arg.substring("--export-dir=".length()));
            }
        }
        if (caseDir == null) {
            File cwd = new File(System.getProperty("user.dir")).getAbsoluteFile();
            if (IPEDSource.checkIfIsCaseFolder(cwd)) {
                caseDir = cwd;
            }
        }
        SetupWindow.open(caseDir, exportDir);
    }

    public static List<Tool> tools() {
        List<Tool> tools = new ArrayList<>();
        tools.addAll(CaseTools.all());
        tools.addAll(SearchTools.all());
        tools.addAll(ContentTools.all());
        tools.addAll(BookmarkTools.all());
        tools.addAll(ExportTools.all());
        return tools;
    }

    static String instructions() throws IOException {
        try (InputStream in = Main.class.getClassLoader().getResourceAsStream(INSTRUCTIONS)) {
            if (in == null) {
                return null;
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return text.replace("${exportDir}", ExportTools.exportRoot().toString());
        }
    }

    private static void printHelp() {
        System.err.println("IPED MCP server (Model Context Protocol over stdio)");
        System.err.println("  -s <dir>            processed case to open, with the folder name as id (repeat for several cases);");
        System.err.println("                      without it, the agent opens one with the open_case tool");
        System.err.println("  --case=<dir>        same as -s <dir>");
        System.err.println("  --sources=<json>    file or URL with the cases: [{\"id\": ..., \"path\": ...}]");
        System.err.println("  --export-dir=<dir>  folder where exports are written (default: ~/IPED-exports)");
        System.err.println("  --require-gui       run only while the setup window (--gui) is open, and stop when it closes");
        System.err.println("  --gui               open a window that writes, in the folder of a case, the configuration");
        System.err.println("                      of an AI agent CLI (Claude Code, opencode, Antigravity) for this server");
    }
}
