package iped.mcp;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Ties the MCP servers to the setup window: while a window is open it holds a
 * shared lock on {@code ~/.iped-mcp/gui.lock}, and a server started with
 * {@code --require-gui} runs only while some window holds it.
 * <p>
 * The window's lock is shared, so several windows can be open at once. A server
 * checks with an exclusive {@code tryLock}, which fails while any window holds
 * its shared lock. The operating system releases the lock when the window's
 * process ends, even if it is killed.
 */
public final class GuiLock {

    /** Time the window retries, since a server checking holds the exclusive lock for an instant. */
    private static final int ACQUIRE_TRIES = 100;
    private static final long ACQUIRE_WAIT_MILLIS = 20;

    private final FileChannel channel;
    private final FileLock lock;

    private GuiLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    /** ~/.iped-mcp/gui.lock */
    public static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".iped-mcp", "gui.lock");
    }

    /** The window's lock: held until {@link #release()} or the end of the process. */
    public static GuiLock acquire(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ,
                StandardOpenOption.WRITE);
        try {
            for (int i = 0; i < ACQUIRE_TRIES; i++) {
                FileLock lock = channel.tryLock(0, Long.MAX_VALUE, true);
                if (lock != null) {
                    return new GuiLock(channel, lock);
                }
                Thread.sleep(ACQUIRE_WAIT_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
        channel.close();
        throw new IOException("Could not lock " + file);
    }

    public void release() throws IOException {
        try {
            lock.release();
        } finally {
            channel.close();
        }
    }

    /** Whether a window holds the lock. */
    public static boolean isHeld(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
            FileLock lock = channel.tryLock();
            if (lock == null) {
                return true;
            }
            lock.release();
            return false;
        } catch (NoSuchFileException e) {
            return false;
        } catch (OverlappingFileLockException e) {
            // held by this JVM
            return true;
        }
    }

    /**
     * Exits the JVM when no window holds the lock any more, checking every
     * {@code periodMillis}. A check that fails is not taken as the window closed.
     */
    public static void exitWhenReleased(Path file, long periodMillis) {
        Thread watcher = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(periodMillis);
                } catch (InterruptedException e) {
                    return;
                }
                boolean held;
                try {
                    held = isHeld(file);
                } catch (IOException e) {
                    continue;
                }
                if (!held) {
                    System.err.println("The IPED MCP setup window was closed: the server stops.");
                    System.exit(0);
                }
            }
        }, "iped-mcp-gui-watcher");
        watcher.setDaemon(true);
        watcher.start();
    }
}
