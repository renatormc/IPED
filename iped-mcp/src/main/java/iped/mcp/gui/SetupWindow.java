package iped.mcp.gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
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
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import iped.engine.data.IPEDSource;
import iped.mcp.GuiLock;
import iped.mcp.Main;
import iped.mcp.gui.AgentConfig.Agent;
import iped.mcp.gui.AgentConfig.Setup;

/**
 * A small window that sets up a case folder for an AI agent CLI (Claude Code,
 * opencode, Antigravity): one button per agent writes its MCP configuration and
 * instructions in the case folder, so the agent started there finds the IPED
 * MCP server of the case. {@code java -jar iped-mcp.jar --gui}.
 * <p>
 * The servers it sets up run only while a window is open: the window holds
 * {@link GuiLock} until its process ends.
 */
public class SetupWindow extends JFrame {

    private static final long serialVersionUID = 1L;

    private final JTextField caseField = new JTextField(40);
    private final JTextField exportField = new JTextField(40);
    private final JCheckBox allowTools = new JCheckBox("Claude Code: run the IPED tools without asking each time",
            true);
    private final JTextArea output = new JTextArea(9, 60);
    private final List<JButton> agentButtons = new ArrayList<>();
    private final JButton terminal = new JButton("Open terminal in case folder");

    /** Export folder chosen by the user: it no longer follows the case folder. */
    private boolean exportEdited;
    private boolean updating;

    private final String java;
    private final String jar;

    public SetupWindow(File caseDir, File exportDir) {
        super("IPED MCP - set up an AI agent on a case");
        java = javaExecutable();
        jar = jarPath();

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;

        addRow(form, c, 0, "Processed case:", caseField, browse(caseField, "Folder of the processed case"));
        addRow(form, c, 1, "Export folder:", exportField, browse(exportField, "Folder for exports and notes"));

        c.gridx = 1;
        c.gridy = 2;
        c.gridwidth = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        form.add(allowTools, c);

        JPanel agents = new JPanel();
        for (Agent a : Agent.values()) {
            JButton b = new JButton("Set up " + a.label);
            b.setToolTipText("Writes the " + a.label + " configuration and instructions in the case folder");
            b.addActionListener(e -> setUp(a));
            agentButtons.add(b);
            agents.add(b);
        }
        c.gridx = 0;
        c.gridy = 3;
        c.gridwidth = 3;
        c.anchor = GridBagConstraints.CENTER;
        form.add(agents, c);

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

        getContentPane().add(form, BorderLayout.NORTH);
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
        setMinimumSize(new Dimension(720, getHeight()));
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
        agentButtons.forEach(b -> b.setEnabled(false));
        terminal.setEnabled(problem == null);
        if (problem != null) {
            output.setText(problem);
            return null;
        }
        agentButtons.forEach(b -> b.setEnabled(true));
        if (!output.getText().startsWith("Set up ")) {
            output.setText("Choose the agent. Its configuration and instructions are written in the case folder:\n"
                    + caseDir.getAbsolutePath() + "\nThen open a terminal there and start the agent."
                    + "\nKeep this window open: the MCP server stops when it closes.");
        }
        return new Setup(java, jar, caseDir.getAbsoluteFile(), new File(exportPath).getAbsoluteFile());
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
                JOptionPane.showMessageDialog(window, problem, "IPED MCP", JOptionPane.WARNING_MESSAGE);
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
