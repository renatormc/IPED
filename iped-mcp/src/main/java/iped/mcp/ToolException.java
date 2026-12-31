package iped.mcp;

/**
 * An error of a tool call that the agent can fix (bad argument, unknown item,
 * invalid query...). It is returned as a tool result with {@code isError}, so
 * the agent reads the message and retries, instead of a protocol error.
 */
public class ToolException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ToolException(String message) {
        super(message);
    }
}
