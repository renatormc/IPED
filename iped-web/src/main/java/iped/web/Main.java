package iped.web;

import java.util.Arrays;

/**
 * Main class of the iped-web jar:
 *
 * <pre>
 * java -jar iped-web.jar [web] -s case ...   web analyzer, REST API and MCP at /mcp
 * java -jar iped-web.jar mcp -s case ...     MCP over stdin/stdout, or its setup window (--gui)
 * </pre>
 *
 * Nothing else is loaded here: the MCP server sets up its logs before any
 * logger is created.
 */
public class Main {

    public static void main(String[] args) throws Exception {
        String mode = args.length == 0 || args[0].startsWith("-") ? "" : args[0];
        String[] options = mode.isEmpty() ? args : Arrays.copyOfRange(args, 1, args.length);
        switch (mode) {
            case "":
            case "web":
                iped.rest.Main.main(options);
                break;
            case "mcp":
                iped.mcp.Main.main(options);
                break;
            default:
                System.err.println("unknown mode: " + mode + " (use web, the default, or mcp)");
                System.exit(1);
        }
    }
}
