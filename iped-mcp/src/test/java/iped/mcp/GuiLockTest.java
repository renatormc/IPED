package iped.mcp;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

public class GuiLockTest {

    @Test
    public void heldOnlyWhileAWindowHoldsIt() throws Exception {
        Path file = Files.createTempDirectory("iped-mcp-test").resolve("sub").resolve("gui.lock");
        assertFalse(GuiLock.isHeld(file));

        GuiLock lock = GuiLock.acquire(file);
        assertTrue(GuiLock.isHeld(file));

        lock.release();
        assertFalse(GuiLock.isHeld(file));
    }
}
