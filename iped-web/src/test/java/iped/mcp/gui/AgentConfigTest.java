package iped.mcp.gui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import iped.mcp.Args;
import iped.mcp.gui.AgentConfig.Agent;
import iped.mcp.gui.AgentConfig.Setup;

public class AgentConfigTest {

    private Setup setup(Path caseDir) {
        return new Setup("C:\\Program Files\\Java\\bin\\java.exe", "D:\\iped\\lib\\iped-web.jar", caseDir.toFile(),
                new File("D:\\exports\\x"));
    }

    private static JsonNode json(Path file) throws Exception {
        return Args.MAPPER.readTree(Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    public void claudeCodeWritesProjectFiles() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        List<String> files = AgentConfig.write(Agent.CLAUDE_CODE, setup(dir), true);
        assertEquals(List.of(".mcp.json", ".claude/settings.local.json", "CLAUDE.md"), files);

        JsonNode server = json(dir.resolve(".mcp.json")).at("/mcpServers/iped");
        assertEquals("stdio", server.get("type").asText());
        assertEquals("C:\\Program Files\\Java\\bin\\java.exe", server.get("command").asText());
        assertEquals("-jar", server.at("/args/0").asText());
        assertEquals("mcp", server.at("/args/2").asText());
        assertEquals("--case=" + dir.toFile().getAbsolutePath(), server.at("/args/3").asText());
        assertEquals("--require-gui", server.at("/args/5").asText());

        JsonNode settings = json(dir.resolve(".claude/settings.local.json"));
        assertEquals("iped", settings.at("/enabledMcpjsonServers/0").asText());
        assertEquals("mcp__iped", settings.at("/permissions/allow/0").asText());

        String md = Files.readString(dir.resolve("CLAUDE.md"), StandardCharsets.UTF_8);
        assertTrue(md.startsWith(AgentConfig.BEGIN));
        assertTrue(md.contains("D:\\exports\\x"));
        assertFalse(md.contains("${exportDir}"));
    }

    @Test
    public void existingFilesAreMerged() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        Files.writeString(dir.resolve(".mcp.json"), "{\"mcpServers\": {\"other\": {\"command\": \"x\"}}}");
        Files.createDirectories(dir.resolve(".claude"));
        Files.writeString(dir.resolve(".claude/settings.local.json"),
                "{\"enabledMcpjsonServers\": [\"iped\"], \"permissions\": {\"allow\": [\"Bash(ls)\"]}}");
        Files.writeString(dir.resolve("CLAUDE.md"), "# My notes\n");

        AgentConfig.write(Agent.CLAUDE_CODE, setup(dir), true);
        AgentConfig.write(Agent.CLAUDE_CODE, setup(dir), true);

        JsonNode mcp = json(dir.resolve(".mcp.json"));
        assertEquals("x", mcp.at("/mcpServers/other/command").asText());
        assertTrue(mcp.at("/mcpServers/iped").isObject());
        JsonNode settings = json(dir.resolve(".claude/settings.local.json"));
        assertEquals(1, settings.get("enabledMcpjsonServers").size());
        assertEquals(2, settings.at("/permissions/allow").size());

        String md = Files.readString(dir.resolve("CLAUDE.md"), StandardCharsets.UTF_8);
        assertTrue(md.startsWith("# My notes\n\n" + AgentConfig.BEGIN));
        assertEquals(md.indexOf(AgentConfig.BEGIN), md.lastIndexOf(AgentConfig.BEGIN));
        assertTrue(md.endsWith(AgentConfig.END + "\n"));
    }

    @Test
    public void opencodeWritesConfigAndAgentsMd() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        List<String> files = AgentConfig.write(Agent.OPENCODE, setup(dir), true);
        assertEquals(List.of("opencode.json", "AGENTS.md"), files);
        JsonNode config = json(dir.resolve("opencode.json"));
        assertEquals("https://opencode.ai/config.json", config.get("$schema").asText());
        assertEquals("local", config.at("/mcp/iped/type").asText());
        assertEquals(7, config.at("/mcp/iped/command").size());
    }

    @Test
    public void antigravityWritesWorkspaceMcpConfig() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        List<String> files = AgentConfig.write(Agent.ANTIGRAVITY, setup(dir), false);
        assertEquals(List.of(".agents/mcp_config.json", "AGENTS.md"), files);
        JsonNode server = json(dir.resolve(".agents/mcp_config.json")).at("/mcpServers/iped");
        assertFalse(server.has("type"));
        assertEquals(6, server.get("args").size());
    }

    @Test
    public void replacesBlockOfTheOldLauncher() {
        String old = "# Notes\n\n" + AgentConfig.OLD_BEGIN + "\nold\n" + AgentConfig.END + "\nafter\n";
        String block = AgentConfig.BEGIN + "\nnew\n" + AgentConfig.END + "\n";
        assertEquals("# Notes\n\n" + block + "after\n", AgentConfig.mergeBlock(old, block));
    }

    @Test(expected = java.io.IOException.class)
    public void invalidJsonIsNotOverwritten() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        Files.writeString(dir.resolve("opencode.json"), "{ not json");
        AgentConfig.write(Agent.OPENCODE, setup(dir), false);
    }
}
