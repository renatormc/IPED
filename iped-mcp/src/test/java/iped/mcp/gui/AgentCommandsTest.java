package iped.mcp.gui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;

import iped.mcp.Args;
import iped.mcp.gui.AgentCommands.Agent;
import iped.mcp.gui.AgentCommands.Setup;

public class AgentCommandsTest {

    private final Setup setup = new Setup("C:\\Program Files\\Java\\bin\\java.exe", "D:\\iped\\lib\\iped-mcp.jar",
            new File("D:\\cases\\o'neil case"), new File("D:\\exports\\x"));

    @Test
    public void quotesForPowerShell() {
        assertEquals("'a b'", AgentCommands.quote("a b"));
        assertEquals("'o''neil'", AgentCommands.quote("o'neil"));
    }

    @Test
    public void claudeCodeUsesASessionConfigFile() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        String cmd = AgentCommands.command(Agent.CLAUDE_CODE, setup, dir, true, true);
        assertTrue(cmd, cmd.startsWith("Set-Location -LiteralPath '"));
        assertTrue(cmd, cmd.contains("claude --mcp-config '" + dir.resolve("claude-code.json") + "'"));
        assertTrue(cmd, cmd.endsWith(" --allowedTools mcp__iped"));
        JsonNode json = Args.MAPPER.readTree(Files.readString(dir.resolve("claude-code.json"), StandardCharsets.UTF_8));
        JsonNode server = json.at("/mcpServers/iped");
        assertEquals(setup.java(), server.get("command").asText());
        assertEquals("-jar", server.at("/args/0").asText());
        assertTrue(server.at("/args/2").asText().startsWith("--case="));
        assertTrue(server.at("/args/2").asText().endsWith("o'neil case"));
    }

    @Test
    public void opencodeUsesTheConfigEnvironmentVariable() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        String cmd = AgentCommands.command(Agent.OPENCODE, setup, dir, true, true);
        assertTrue(cmd, cmd.contains("$env:OPENCODE_CONFIG = '" + dir.resolve("opencode.json") + "'; opencode"));
        assertFalse(cmd, cmd.contains("allowedTools"));
        JsonNode json = Args.MAPPER.readTree(Files.readString(dir.resolve("opencode.json"), StandardCharsets.UTF_8));
        assertEquals("local", json.at("/mcp/iped/type").asText());
        assertEquals(5, json.at("/mcp/iped/command").size());
    }

    @Test
    public void antigravityRegistersTheServer() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test");
        String cmd = AgentCommands.command(Agent.ANTIGRAVITY, setup, dir, false, true);
        assertTrue(cmd, cmd.contains("agy mcp add iped -- 'C:\\Program Files\\Java\\bin\\java.exe' '-jar' "));
        assertTrue(cmd, cmd.contains("'--case=D:\\cases\\o''neil case'"));
        assertTrue(cmd, cmd.endsWith("; agy"));
    }

    @Test
    public void previewWritesNothing() throws Exception {
        Path dir = Files.createTempDirectory("iped-mcp-test").resolve("sub");
        AgentCommands.command(Agent.CLAUDE_CODE, setup, dir, false, false);
        assertFalse(Files.exists(dir));
    }
}
