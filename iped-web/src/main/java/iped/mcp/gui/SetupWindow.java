package iped.mcp.gui;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import iped.engine.data.IPEDSource;
import iped.mcp.GuiLock;
import iped.mcp.Main;
import iped.mcp.McpHttp;
import iped.mcp.gui.AgentConfig.Agent;
import iped.mcp.gui.AgentConfig.Setup;

/**
 * The window of IPED-Web.exe, for one processed case:
 * <ul>
 * <li>IPED Web: starts the web server of the case (web analyzer, REST API and
 * MCP over HTTP) in this process and opens it in the browser;</li>
 * <li>AI agents: one button per agent CLI (Claude Code, opencode, Antigravity)
 * writes its MCP configuration and instructions in the case folder, so the
 * agent started there finds the IPED MCP server of the case.</li>
 * </ul>
 * {@code java -jar iped-web.jar mcp --gui}.
 * <p>
 * The MCP servers it sets up run only while a window is open: the window holds
 * {@link GuiLock} until its process ends. The web server stops with the window.
 */
public class SetupWindow extends JFrame {

    private static final long serialVersionUID = 1L;

    private static final String TITLE = "IPED Web";

    private final JTextField caseField = new JTextField(40);
    private final JTextField exportField = new JTextField(40);
    private final JButton caseBrowse;
    private final JButton exportBrowse;
    private final JCheckBox allowTools = new JCheckBox("Claude Code: run the IPED tools without asking each time",
            true);
    private final JTextArea output = new JTextArea(9, 60);
    private final List<JButton> agentButtons = new ArrayList<>();
    private final JButton terminal = new JButton("Open terminal in case folder");

    private final WebServer web = new WebServer();
    private final JButton webStart = new JButton("Start and open in browser");
    private final JButton webOpen = new JButton("Open in browser");
    private final JButton webStop = new JButton("Stop");
    private final JTextArea webInfo = new JTextArea(3, 60);
    /** Base URL of the running web server, or null. */
    private String webUrl;
    private boolean webStarting;

    /** Export folder chosen by the user: it no longer follows the case folder. */
    private boolean exportEdited;
    private boolean updating;

    private final String java;
    private final String jar;

    public SetupWindow(File caseDir, File exportDir) {
        super(TITLE);
        java = javaExecutable();
        jar = jarPath();
        caseBrowse = browse(caseField, "Folder of the processed case");
        exportBrowse = browse(exportField, "Folder for exports and notes");

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        addRow(form, c, 0, "Processed case:", caseField, caseBrowse);
        addRow(form, c, 1, "Export folder:", exportField, exportBrowse);

        JPanel north = new JPanel();
        north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
        north.add(form);
        north.add(webPanel());
        north.add(agentsPanel());

        output.setEditable(false);
        output.setLineWrap(true);
        output.setWrapStyleWord(true);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(output);
        scroll.setBorder(BorderFactory.createTitledBorder("Result"));

        terminal.addActionListener(e -> openTerminal());
        JPanel south = new JPanel(new BorderLayout());
        south.add(terminal, BorderLayout.EAST);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
        bottom.add(scroll, BorderLayout.CENTER);
        bottom.add(south, BorderLayout.SOUTH);

        getContentPane().add(north, BorderLayout.NORTH);
        getContentPane().add(bottom, BorderLayout.CENTER);

        caseField.getDocument().addDocumentListener(new Changes(() -> {
            if (!exportEdited) {
                updating = true;
                exportField.setText(defaultExportDir(caseField.getText().trim()));
                updating = false;
            }
            output.setText("");
            validateFields();
        }));
        exportField.getDocument().addDocumentListener(new Changes(() -> {
            if (!updating) {
                exportEdited = true;
            }
            output.setText("");
            validateFields();
        }));

        if (exportDir != null) {
            exportField.setText(exportDir.getAbsolutePath());
        }
        if (caseDir != null) {
            caseField.setText(caseDir.getAbsolutePath());
        }
        validateFields();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        pack();
        setMinimumSize(new Dimension(760, getHeight()));
        setLocationRelativeTo(null);
    }

    /** IPED Web: the web server of the case, and its addresses. */
    private JPanel webPanel() {
        webStart.setToolTipText("Opens the case in a web server on this computer (" + WebServer.HOST
                + ") and the web analyzer in the browser");
        webStart.addActionListener(e -> startWeb());
        webOpen.addActionListener(e -> browse(analyzerUrl()));
        webStop.addActionListener(e -> stopWeb());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(webStart);
        buttons.add(webOpen);
        buttons.add(webStop);

        webInfo.setEditable(false);
        webInfo.setOpaque(false);
        webInfo.setLineWrap(true);
        webInfo.setWrapStyleWord(true);
        webInfo.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        webInfo.setBorder(BorderFactory.createEmptyBorder(6, 4, 0, 4));

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(0, 12, 6, 12),
                BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder("IPED Web (browser)"),
                        BorderFactory.createEmptyBorder(4, 4, 6, 4))));
        panel.add(buttons, BorderLayout.NORTH);
        panel.add(webInfo, BorderLayout.CENTER);
        return panel;
    }

    /** AI agents: the MCP configuration of each agent CLI. */
    private JPanel agentsPanel() {
        JPanel agents = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        for (Agent a : Agent.values()) {
            JButton b = new JButton("Set up " + a.label);
            b.setToolTipText("Writes the " + a.label + " configuration and instructions in the case folder");
            b.addActionListener(e -> setUp(a));
            agentButtons.add(b);
            agents.add(b);
        }
        JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        options.add(allowTools);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(0, 12, 6, 12),
                BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder("AI agents (MCP)"),
                        BorderFactory.createEmptyBorder(4, 4, 6, 4))));
        panel.add(agents, BorderLayout.NORTH);
        panel.add(options, BorderLayout.SOUTH);
        return panel;
    }

    private void addRow(JPanel form, GridBagConstraints c, int row, String label, JTextField field, JButton button) {
        c.gridy = row;
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(button, c);
    }

    private JButton browse(JTextField field, String title) {
        JButton b = new JButton("Browse...");
        b.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(title);
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            String current = field.getText().trim();
            if (!current.isEmpty()) {
                File f = new File(current);
                chooser.setCurrentDirectory(f.getParentFile() != null ? f.getParentFile() : f);
                chooser.setSelectedFile(f);
            }
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                field.setText(chooser.getSelectedFile().getAbsolutePath());
            }
        });
        return b;
    }

    /** ~/IPED-exports/<case folder name> */
    static String defaultExportDir(String casePath) {
        String name = casePath.isEmpty() ? "" : new File(casePath).getName();
        Path dir = Path.of(System.getProperty("user.home"), "IPED-exports");
        return (name.isEmpty() ? dir : dir.resolve(name)).toString();
    }

    /** The setup of the fields, or null with the problem shown. */
    private Setup validateFields() {
        String casePath = caseField.getText().trim();
        String exportPath = exportField.getText().trim();
        String problem = null;
        File caseDir = new File(casePath);
        if (casePath.isEmpty()) {
            problem = "Choose the folder of a processed case (the folder that has the 'iped' subfolder).";
        } else if (!IPEDSource.checkIfIsCaseFolder(caseDir)) {
            problem = "Not a processed IPED case: " + new File(caseDir, "iped" + File.separator + "index")
                    + " not found.";
        } else if (exportPath.isEmpty()) {
            problem = "Choose the export folder.";
        }
        boolean valid = problem == null;
        agentButtons.forEach(b -> b.setEnabled(valid));
        terminal.setEnabled(valid);
        updateWebControls(valid);
        if (problem != null) {
            output.setText(problem);
            return null;
        }
        if (!output.getText().startsWith("Set up ")) {
            output.setText("IPED Web: starts a web server for the case and opens the web analyzer in the browser."
                    + "\n\nAI agents: choose the agent. Its configuration and instructions are written in the case"
                    + " folder:\n" + caseDir.getAbsolutePath() + "\nThen open a terminal there and start the agent."
                    + "\n\nKeep this window open: the web server and the MCP servers stop when it closes.");
        }
        return new Setup(java, jar, caseDir.getAbsoluteFile(), new File(exportPath).getAbsoluteFile());
    }

    /** Buttons and text of IPED Web. The case and export folder are fixed while the server runs. */
    private void updateWebControls(boolean valid) {
        boolean running = webUrl != null;
        boolean busy = running || webStarting;
        caseField.setEditable(!busy);
        exportField.setEditable(!busy);
        caseBrowse.setEnabled(!busy);
        exportBrowse.setEnabled(!busy);
        webStart.setEnabled(valid && !busy);
        webOpen.setEnabled(running);
        webStop.setEnabled(running);
        if (webStarting) {
            webInfo.setText("Opening the case... (this may take a while)");
        } else if (running) {
            StringBuilder sb = new StringBuilder();
            sb.append("Web analyzer: ").append(iped.rest.Main.hasWebAnalyzer() ? webUrl + "/"
                    : "not in this build (the API documentation opens instead)");
            sb.append("\nMCP (HTTP):   ").append(webUrl).append(McpHttp.PATH);
            sb.append("\nAPI docs:     ").append(webUrl).append(iped.rest.Main.DOCS_PATH).append('/');
            webInfo.setText(sb.toString());
        } else {
            webInfo.setText("Not running. The server listens only on this computer (" + WebServer.HOST + ").");
        }
    }

    private void startWeb() {
        Setup setup = validateFields();
        if (setup == null) {
            return;
        }
        setup.exportDir().mkdirs();
        webStarting = true;
        updateWebControls(true);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return web.start(setup.caseDir(), setup.exportDir());
            }

            @Override
            protected void done() {
                webStarting = false;
                String error = null;
                try {
                    webUrl = get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    error = "Could not start IPED Web: " + cause;
                }
                validateFields();
                if (error != null) {
                    output.setText(error);
                } else if (webUrl != null) {
                    browse(analyzerUrl());
                }
            }
        }.execute();
    }

    private void stopWeb() {
        web.stop();
        webUrl = null;
        validateFields();
    }

    /** The page of the web analyzer, or of the API documentation if the analyzer is not in the jar. */
    private String analyzerUrl() {
        return webUrl + (iped.rest.Main.hasWebAnalyzer() ? "/" : iped.rest.Main.DOCS_PATH + "/");
    }

    private void browse(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            } else {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            }
        } catch (IOException | URISyntaxException | RuntimeException e) {
            output.setText("Could not open the browser: " + e.getMessage() + "\nOpen " + url + " in the browser.");
        }
    }

    private void setUp(Agent agent) {
        Setup setup = validateFields();
        if (setup == null) {
            return;
        }
        try {
            setup.exportDir().mkdirs();
            List<String> files = AgentConfig.write(agent, setup, allowTools.isSelected());
            StringBuilder sb = new StringBuilder();
            sb.append("Set up ").append(agent.label).append(" in ").append(setup.caseDir()).append(":\n");
            files.forEach(f -> sb.append("  ").append(f).append('\n'));
            sb.append("\nOpen a terminal in the case folder (button below) and run: ").append(agent.executable)
                    .append('\n').append(hint(agent))
                    .append("\nKeep this window open: the MCP server runs only while it is open.");
            output.setText(sb.toString());
            output.setCaretPosition(0);
        } catch (IOException | RuntimeException e) {
            output.setText("Could not write the configuration of " + agent.label + ": " + e.getMessage()
                    + "\n(The case folder must be writable.)");
        }
    }

    private static String hint(Agent agent) {
        switch (agent) {
            case CLAUDE_CODE:
                return "Claude Code asks once to trust the folder; the server '" + AgentConfig.SERVER_NAME
                        + "' is already approved.";
            case OPENCODE:
                return "opencode reads opencode.json and AGENTS.md of the folder.";
            default:
                return "Antigravity loads .agents/mcp_config.json only after you trust the folder.";
        }
    }

    /** A PowerShell window in the case folder. */
    private void openTerminal() {
        Setup setup = validateFields();
        if (setup == null) {
            return;
        }
        try {
            // start opens a new console window, in the working folder of the process
            new ProcessBuilder("cmd.exe", "/c", "start", "\"IPED - " + setup.caseDir().getName() + "\"",
                    "powershell.exe", "-NoExit", "-NoProfile").directory(setup.caseDir()).start();
        } catch (IOException e) {
            output.setText("Could not start PowerShell: " + e.getMessage());
        }
    }

    /** The java of this JVM: java.exe, not javaw.exe, since the server talks over stdio. */
    static String javaExecutable() {
        File bin = new File(System.getProperty("java.home"), "bin");
        File exe = new File(bin, "java.exe");
        return (exe.exists() ? exe : new File(bin, "java")).getAbsolutePath();
    }

    /** The iped-web jar, the jar this class was loaded from. */
    static String jarPath() {
        try {
            return new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsolutePath();
        } catch (URISyntaxException | SecurityException e) {
            return "iped-web.jar";
        }
    }

    /** Kept reachable: a channel that is collected closes and releases the lock. */
    private static GuiLock lock;

    public static void open(File caseDir, File exportDir) {
        // held until the process ends: the servers set up here run only while it is held
        String lockProblem = null;
        try {
            lock = GuiLock.acquire(GuiLock.defaultFile());
        } catch (IOException e) {
            lockProblem = "Could not lock " + GuiLock.defaultFile() + ": " + e.getMessage()
                    + "\nThe MCP servers set up here will not start.";
        }
        String problem = lockProblem;
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception e) {
                // keeps the default look and feel
            }
            SetupWindow window = new SetupWindow(caseDir, exportDir);
            window.setVisible(true);
            if (problem != null) {
                JOptionPane.showMessageDialog(window, problem, TITLE, JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    /** Runs an action on every change of a text field. */
    private static final class Changes implements DocumentListener {
        private final Runnable action;

        Changes(Runnable action) {
            this.action = action;
        }

        @Override
        public void insertUpdate(DocumentEvent e) {
            action.run();
        }

        @Override
        public void removeUpdate(DocumentEvent e) {
            action.run();
        }

        @Override
        public void changedUpdate(DocumentEvent e) {
            action.run();
        }
    }
}
