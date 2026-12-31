package iped.mcp.gui;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The PowerShell commands that start an AI agent CLI with the IPED MCP server
 * set up for a case.
 * <p>
 * Claude Code and opencode get the server for that session only, from a
 * configuration file written here ({@code --mcp-config} and
 * {@code OPENCODE_CONFIG}): a file, because Windows PowerShell 5.1 strips the
 * double quotes of a JSON argument given to a native program. The Antigravity
 * CLI has no session option, so the server is registered with
 * {@code agy mcp add}, which replaces a server of the same name.
 */
public final class AgentCommands {

    /** Name of the MCP server in the agents: its tools are mcp__iped__... in Claude Code. */
    public static final String SERVER_NAME = "iped";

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

    /** What the command is for: the server command line and the agent's working folder. */
    public record Setup(String java, String jar, File caseDir, File exportDir) {

        /** The command line of the MCP server. */
        public List<String> serverCommand() {
            List<String> cmd = new ArrayList<>();
            cmd.add(java);
            cmd.add("-jar");
            cmd.add(jar);
            cmd.add("--case=" + caseDir.getAbsolutePath());
            cmd.add("--export-dir=" + exportDir.getAbsolutePath());
            return cmd;
        }
    }

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private AgentCommands() {
    }

    /**
     * The PowerShell command for the agent. Claude Code and opencode read a
     * configuration file in configDir, written when write is true.
     *
     * @param allowTools
     *            Claude Code only: run the IPED tools without asking each time
     */
    public static String command(Agent agent, Setup setup, Path configDir, boolean allowTools, boolean write)
            throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("Set-Location -LiteralPath ").append(quote(setup.exportDir().getAbsolutePath())).append("; ");
        switch (agent) {
            case CLAUDE_CODE: {
                Path config = config(configDir, "claude-code.json", claudeConfig(setup), write);
                sb.append("claude --mcp-config ").append(quote(config.toString()));
                if (allowTools) {
                    sb.append(" --allowedTools mcp__").append(SERVER_NAME);
                }
                break;
            }
            case OPENCODE: {
                Path config = config(configDir, "opencode.json", opencodeConfig(setup), write);
                sb.append("$env:OPENCODE_CONFIG = ").append(quote(config.toString()))
                        .append("; opencode; Remove-Item Env:OPENCODE_CONFIG");
                break;
            }
            case ANTIGRAVITY: {
                sb.append("agy mcp add ").append(SERVER_NAME).append(" --");
                for (String part : setup.serverCommand()) {
                    sb.append(' ').append(quote(part));
                }
                sb.append("; agy");
                break;
            }
            default:
                throw new IllegalArgumentException(agent.toString());
        }
        return sb.toString();
    }

    /** {"mcpServers": {"iped": {"command": ..., "args": [...]}}}, the format of Claude Code. */
    static ObjectNode claudeConfig(Setup setup) {
        List<String> cmd = setup.serverCommand();
        ObjectNode server = F.objectNode();
        server.put("type", "stdio");
        server.put("command", cmd.get(0));
        ArrayNode args = server.putArray("args");
        cmd.subList(1, cmd.size()).forEach(args::add);
        ObjectNode root = F.objectNode();
        root.putObject("mcpServers").set(SERVER_NAME, server);
        return root;
    }

    /** {"mcp": {"iped": {"type": "local", "command": [...]}}}, the format of opencode. */
    static ObjectNode opencodeConfig(Setup setup) {
        ObjectNode server = F.objectNode();
        server.put("type", "local");
        ArrayNode command = server.putArray("command");
        setup.serverCommand().forEach(command::add);
        server.put("enabled", true);
        // case processing and big texts take longer than the default 5 s for the first call
        server.put("timeout", 120000);
        ObjectNode root = F.objectNode();
        root.put("$schema", "https://opencode.ai/config.json");
        root.putObject("mcp").set(SERVER_NAME, server);
        return root;
    }

    private static Path config(Path dir, String name, ObjectNode json, boolean write) throws IOException {
        Path file = dir.resolve(name);
        if (write) {
            Files.createDirectories(dir);
            Files.writeString(file, json.toPrettyString(), StandardCharsets.UTF_8);
        }
        return file;
    }

    /** A PowerShell literal string: single quotes, inner ones doubled. */
    static String quote(String s) {
        return "'" + s.replace("'", "''") + "'";
    }

    /** Folder of the configuration files of a case: one per case, so several can be open at once. */
    public static Path configDir(File caseDir) {
        String base = System.getenv("LOCALAPPDATA");
        Path root = base != null ? Path.of(base, "IPED", "mcp") : Path.of(System.getProperty("user.home"), ".iped-mcp");
        String path = caseDir.getAbsolutePath().toLowerCase(Locale.ROOT);
        String name = caseDir.getName().replaceAll("[^\\w.-]", "_");
        return root.resolve(name + "-" + Integer.toHexString(path.hashCode()));
    }

    /** PowerShell -EncodedCommand: the command as base64 of UTF-16LE, so it needs no quoting. */
    public static String encoded(String command) {
        return java.util.Base64.getEncoder().encodeToString(command.getBytes(StandardCharsets.UTF_16LE));
    }
}
