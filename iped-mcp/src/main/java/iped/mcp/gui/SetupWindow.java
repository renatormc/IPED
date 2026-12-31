package iped.mcp.gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import iped.engine.data.IPEDSource;
import iped.mcp.Main;
import iped.mcp.gui.AgentCommands.Agent;
import iped.mcp.gui.AgentCommands.Setup;

/**
 * A small window that builds the PowerShell command to start an AI agent CLI
 * (Claude Code, opencode, Antigravity) with the IPED MCP server of a case:
 * {@code java -jar iped-mcp.jar --gui}.
 */
public class SetupWindow extends JFrame {

    private static final long serialVersionUID = 1L;

    private final JTextField caseField = new JTextField(40);
    private final JTextField exportField = new JTextField(40);
    private final JCheckBox allowTools = new JCheckBox("Claude Code: run the IPED tools without asking each time");
    private final JTextArea commandArea = new JTextArea(5, 60);
    private final JLabel status = new JLabel(" ");
    private final JButton copy = new JButton("Copy command");
    private final JButton run = new JButton("Open in PowerShell");
    private Agent agent = Agent.CLAUDE_CODE;

    /** Export folder chosen by the user: it no longer follows the case folder. */
    private boolean exportEdited;
    private boolean updating;

    private final String java;
    private final String jar;

    public SetupWindow(File caseDir, File exportDir) {
        super("IPED MCP - start an AI agent on a case");
        java = javaExecutable();
        jar = jarPath();

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;

        addRow(form, c, 0, "Processed case:", caseField, browse(caseField, "Folder of the processed case"));
        addRow(form, c, 1, "Export folder:", exportField, browse(exportField, "Folder for exports and notes"));

        JPanel agents = new JPanel();
        ButtonGroup group = new ButtonGroup();
        for (Agent a : Agent.values()) {
            JRadioButton b = new JRadioButton(a.label, a == agent);
            b.addActionListener(e -> {
                agent = a;
                refresh();
            });
            group.add(b);
            agents.add(b);
        }
        c.gridx = 0;
        c.gridy = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(new JLabel("Agent:"), c);
        c.gridx = 1;
        c.gridwidth = 2;
        form.add(agents, c);
        c.gridwidth = 1;

        c.gridx = 1;
        c.gridy = 3;
        c.gridwidth = 2;
        form.add(allowTools, c);
        c.gridwidth = 1;
        allowTools.addActionListener(e -> refresh());

        commandArea.setEditable(false);
        commandArea.setLineWrap(true);
        commandArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scroll = new JScrollPane(commandArea);
        scroll.setBorder(BorderFactory.createTitledBorder("PowerShell command"));

        copy.addActionListener(e -> copyCommand());
        run.addActionListener(e -> runCommand());
        JPanel buttons = new JPanel();
        buttons.add(copy);
        buttons.add(run);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
        bottom.add(scroll, BorderLayout.CENTER);
        JPanel south = new JPanel(new BorderLayout());
        south.add(status, BorderLayout.CENTER);
        south.add(buttons, BorderLayout.EAST);
        bottom.add(south, BorderLayout.SOUTH);

        getContentPane().add(form, BorderLayout.NORTH);
        getContentPane().add(bottom, BorderLayout.CENTER);

        DocumentListener onCase = new Changes(() -> {
            if (!exportEdited) {
                updating = true;
                exportField.setText(defaultExportDir(caseField.getText().trim()));
                updating = false;
            }
            refresh();
        });
        caseField.getDocument().addDocumentListener(onCase);
        exportField.getDocument().addDocumentListener(new Changes(() -> {
            if (!updating) {
                exportEdited = true;
            }
            refresh();
        }));

        if (exportDir != null) {
            exportField.setText(exportDir.getAbsolutePath());
        }
        if (caseDir != null) {
            caseField.setText(caseDir.getAbsolutePath());
        }
        refresh();

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        pack();
        setMinimumSize(new Dimension(700, getHeight()));
        setLocationRelativeTo(null);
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

    /** The command shown, or null with the problem in the status line. */
    private String command(boolean writeConfig) {
        String casePath = caseField.getText().trim();
        String exportPath = exportField.getText().trim();
        if (casePath.isEmpty()) {
            return fail("Choose the folder of a processed case (the folder that has the 'iped' subfolder).");
        }
        File caseDir = new File(casePath);
        if (!IPEDSource.checkIfIsCaseFolder(caseDir)) {
            return fail("Not a processed IPED case: " + new File(caseDir, "iped" + File.separator + "index")
                    + " not found.");
        }
        if (exportPath.isEmpty()) {
            return fail("Choose the export folder.");
        }
        allowTools.setEnabled(agent == Agent.CLAUDE_CODE);
        Setup setup = new Setup(java, jar, caseDir, new File(exportPath));
        try {
            // the config file is written only when the command is used
            String cmd = AgentCommands.command(agent, setup, AgentCommands.configDir(caseDir), allowTools.isSelected(),
                    writeConfig);
            status.setText(hint());
            copy.setEnabled(true);
            run.setEnabled(true);
            return cmd;
        } catch (IOException e) {
            return fail("Could not write the configuration: " + e.getMessage());
        }
    }

    private String hint() {
        switch (agent) {
            case CLAUDE_CODE:
                return "Needs 'claude' in the PATH. The server is set only for this session.";
            case OPENCODE:
                return "Needs 'opencode' in the PATH. The server is set only for this session.";
            default:
                return "Needs 'agy' in the PATH. Registers the server '" + AgentCommands.SERVER_NAME
                        + "' in agy (replacing a previous one).";
        }
    }

    private String fail(String message) {
        status.setText(message);
        copy.setEnabled(false);
        run.setEnabled(false);
        return null;
    }

    private void refresh() {
        String cmd = command(false);
        commandArea.setText(cmd == null ? "" : cmd);
    }

    private String prepare() {
        String cmd = command(true);
        if (cmd != null) {
            new File(exportField.getText().trim()).mkdirs();
            commandArea.setText(cmd);
        }
        return cmd;
    }

    private void copyCommand() {
        String cmd = prepare();
        if (cmd != null) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(cmd), null);
            status.setText("Copied. Paste it in PowerShell (right click or Ctrl+V) and press Enter.");
        }
    }

    private void runCommand() {
        String cmd = prepare();
        if (cmd == null) {
            return;
        }
        try {
            // start opens a new console window; -EncodedCommand avoids any quoting problem
            new ProcessBuilder("cmd.exe", "/c", "start", "\"IPED - " + agent.label + "\"", "powershell.exe",
                    "-NoExit", "-NoProfile", "-EncodedCommand", AgentCommands.encoded(cmd)).start();
            status.setText("Started in a new PowerShell window.");
        } catch (IOException e) {
            status.setText("Could not start PowerShell: " + e.getMessage());
        }
    }

    /** The java of this JVM: java.exe, not javaw.exe, since the server talks over stdio. */
    static String javaExecutable() {
        File bin = new File(System.getProperty("java.home"), "bin");
        File exe = new File(bin, "java.exe");
        return (exe.exists() ? exe : new File(bin, "java")).getAbsolutePath();
    }

    /** iped-mcp.jar, the jar this class was loaded from. */
    static String jarPath() {
        try {
            File f = new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (f.isFile()) {
                File launcher = new File(f.getParentFile(), "iped-mcp.jar");
                return (launcher.isFile() ? launcher : f).getAbsolutePath();
            }
            return f.getAbsolutePath();
        } catch (URISyntaxException | SecurityException e) {
            return "iped-mcp.jar";
        }
    }

    public static void open(File caseDir, File exportDir) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception e) {
                // keeps the default look and feel
            }
            new SetupWindow(caseDir, exportDir).setVisible(true);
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
