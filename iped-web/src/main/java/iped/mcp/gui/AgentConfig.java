package iped.mcp.gui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import iped.mcp.Args;

/**
 * Writes, in the folder of a case, the project files an AI agent CLI reads when
 * it starts in that folder: the IPED MCP server and the instructions.
 * <p>
 * <ul>
 * <li>Claude Code: {@code .mcp.json}, approved in
 * {@code .claude/settings.local.json}, and {@code CLAUDE.md};</li>
 * <li>opencode: {@code opencode.json} and {@code AGENTS.md};</li>
 * <li>Antigravity CLI: {@code .agents/mcp_config.json} and {@code AGENTS.md}.</li>
 * </ul>
 * Existing files are kept: the JSON files get only the server entry, and the
 * Markdown files only the block between {@link #BEGIN} and {@link #END}.
 */
public final class AgentConfig {

    /** Name of the MCP server in the agents: its tools are mcp__iped__... in Claude Code. */
    public static final String SERVER_NAME = "iped";

    static final String BEGIN = "<!-- BEGIN IPED MCP (written by IPED-Web; edits inside are replaced) -->";
    /** Start of the blocks written when the launcher was IPED-McpServer.exe: replaced as well. */
    static final String OLD_BEGIN = "<!-- BEGIN IPED MCP (written by IPED-McpServer; edits inside are replaced) -->";
    static final String END = "<!-- END IPED MCP -->";

    private static final String INSTRUCTIONS = "iped/mcp/instructions.md";

    public enum Agent {
        CLAUDE_CODE("Claude Code", "claude"),
        OPENCODE("opencode", "opencode"),
        ANTIGRAVITY("Antigravity CLI", "agy");

        public final String label;
        public final String executable;

        Agent(String label, String executable) {
            this.label = label;
            this.executable = executable;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** What the server is for: its command line runs the case with this export folder. */
    public record Setup(String java, String jar, File caseDir, File exportDir) {

        /** The command line of the MCP server. */
        public List<String> serverCommand() {
            List<String> cmd = new ArrayList<>();
            cmd.add(java);
            cmd.add("-jar");
            cmd.add(jar);
            cmd.add("mcp");
            cmd.add("--case=" + caseDir.getAbsolutePath());
            cmd.add("--export-dir=" + exportDir.getAbsolutePath());
            // the server runs only while the setup window is open
            cmd.add("--require-gui");
            return cmd;
        }
    }

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private AgentConfig() {
    }

    /**
     * Writes the files of the agent in the case folder.
     *
     * @param allowTools
     *            Claude Code only: run the IPED tools without asking each time
     * @return the files written, relative to the case folder
     */
    public static List<String> write(Agent agent, Setup setup, boolean allowTools) throws IOException {
        Path dir = setup.caseDir().toPath();
        List<String> written = new ArrayList<>();
        switch (agent) {
            case CLAUDE_CODE: {
                ObjectNode mcp = read(dir.resolve(".mcp.json"));
                object(mcp, "mcpServers").set(SERVER_NAME, stdioServer(setup, true));
                save(dir, ".mcp.json", mcp, written);

                ObjectNode settings = read(dir.resolve(".claude/settings.local.json"));
                addUnique(array(settings, "enabledMcpjsonServers"), SERVER_NAME);
                if (allowTools) {
                    addUnique(array(object(settings, "permissions"), "allow"), "mcp__" + SERVER_NAME);
                }
                save(dir, ".claude/settings.local.json", settings, written);

                saveInstructions(dir, "CLAUDE.md", setup, written);
                break;
            }
            case OPENCODE: {
                ObjectNode config = read(dir.resolve("opencode.json"));
                if (!config.has("$schema")) {
                    config.put("$schema", "https://opencode.ai/config.json");
                }
                object(config, "mcp").set(SERVER_NAME, opencodeServer(setup));
                save(dir, "opencode.json", config, written);
                saveInstructions(dir, "AGENTS.md", setup, written);
                break;
            }
            case ANTIGRAVITY: {
                ObjectNode config = read(dir.resolve(".agents/mcp_config.json"));
                object(config, "mcpServers").set(SERVER_NAME, stdioServer(setup, false));
                save(dir, ".agents/mcp_config.json", config, written);
                saveInstructions(dir, "AGENTS.md", setup, written);
                break;
            }
            default:
                throw new IllegalArgumentException(agent.toString());
        }
        return written;
    }

    /** {"command": ..., "args": [...]}, the mcpServers format of Claude Code and Antigravity. */
    static ObjectNode stdioServer(Setup setup, boolean withType) {
        List<String> cmd = setup.serverCommand();
        ObjectNode server = F.objectNode();
        if (withType) {
            server.put("type", "stdio");
        }
        server.put("command", cmd.get(0));
        ArrayNode args = server.putArray("args");
        cmd.subList(1, cmd.size()).forEach(args::add);
        return server;
    }

    /** {"type": "local", "command": [...]}, the format of opencode. */
    static ObjectNode opencodeServer(Setup setup) {
        ObjectNode server = F.objectNode();
        server.put("type", "local");
        ArrayNode command = server.putArray("command");
        setup.serverCommand().forEach(command::add);
        server.put("enabled", true);
        // case processing and big texts take longer than the default 5 s for the first call
        server.put("timeout", 120000);
        return server;
    }

    /** The instructions block: the server's instructions, for the agent that starts in the case folder. */
    static String instructions(Setup setup) throws IOException {
        String body;
        try (InputStream in = AgentConfig.class.getClassLoader().getResourceAsStream(INSTRUCTIONS)) {
            body = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        body = body.replace("${exportDir}", setup.exportDir().getAbsolutePath()).replace("\r\n", "\n").trim();
        return BEGIN + "\n" //
                + "# IPED case\n\n" //
                + "This folder is a forensic case processed by IPED (" + setup.caseDir().getAbsolutePath() + ").\n" //
                + "Analyze it only with the tools of the MCP server `" + SERVER_NAME + "`: do not read, change or "
                + "delete the files of this folder directly (the index, the evidence and the bookmarks are in "
                + "`iped/`). Write exports and reports only to the export folder " + setup.exportDir().getAbsolutePath()
                + ".\n\n" //
                + body + "\n" //
                + END + "\n";
    }

    /** Puts the block in the file: replaces a previous block, or adds it to the end of what is there. */
    static String mergeBlock(String existing, String block) {
        if (existing == null || existing.isBlank()) {
            return block;
        }
        int begin = existing.indexOf(BEGIN);
        if (begin < 0) {
            begin = existing.indexOf(OLD_BEGIN);
        }
        int end = existing.indexOf(END, Math.max(begin, 0));
        if (begin >= 0 && end > begin) {
            int after = end + END.length();
            if (existing.startsWith("\r\n", after)) {
                after += 2;
            } else if (existing.startsWith("\n", after)) {
                after += 1;
            }
            return existing.substring(0, begin) + block + existing.substring(after);
        }
        String sep = existing.endsWith("\n") ? "\n" : "\n\n";
        return existing + sep + block;
    }

    private static void saveInstructions(Path dir, String name, Setup setup, List<String> written) throws IOException {
        Path file = dir.resolve(name);
        String existing = Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
        Files.writeString(file, mergeBlock(existing, instructions(setup)), StandardCharsets.UTF_8);
        written.add(name);
    }

    /** The JSON object of the file, or an empty one. A file that is not a JSON object is not overwritten. */
    private static ObjectNode read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return F.objectNode();
        }
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (text.isBlank()) {
            return F.objectNode();
        }
        JsonNode node;
        try {
            node = Args.MAPPER.readTree(text);
        } catch (IOException e) {
            throw new IOException(file + " is not valid JSON; fix or delete it: " + e.getMessage(), e);
        }
        if (!(node instanceof ObjectNode)) {
            throw new IOException(file + " is not a JSON object; fix or delete it.");
        }
        return (ObjectNode) node;
    }

    private static void save(Path dir, String name, ObjectNode json, List<String> written) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.toPrettyString() + "\n", StandardCharsets.UTF_8);
        written.add(name);
    }

    private static ObjectNode object(ObjectNode parent, String field) {
        JsonNode node = parent.get(field);
        return node instanceof ObjectNode ? (ObjectNode) node : parent.putObject(field);
    }

    private static ArrayNode array(ObjectNode parent, String field) {
        JsonNode node = parent.get(field);
        return node instanceof ArrayNode ? (ArrayNode) node : parent.putArray(field);
    }

    private static void addUnique(ArrayNode array, String value) {
        for (JsonNode n : array) {
            if (value.equals(n.asText())) {
                return;
            }
        }
        array.add(value);
    }
}
