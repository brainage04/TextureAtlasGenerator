package io.github.brainage04.textureatlasgenerator.screen;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import org.junit.jupiter.api.Test;

class AtlasCommandsTest {
    @Test
    void sharedCommandTreeAcceptsEveryExportAndBothSizeBoundaries() throws Exception {
        final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(AtlasCommands.create());
        final Object source = new Object();
        for (String command :
                new String[] {
                    "atlas",
                    "atlas 1",
                    "atlas 1024",
                    "atlas vanilla",
                    "atlas vanilla 13",
                    "atlas skyblock-all 1",
                    "atlas skyblock-bazaar 1024",
                    "atlas glint",
                    "atlas glint 64"
                }) {
            final var parsed = dispatcher.parse(command, source);
            assertFalse(parsed.getReader().canRead(), command);
            assertNotNull(parsed.getContext().getCommand(), command);
            assertTrue(parsed.getExceptions().isEmpty(), command);
        }
    }

    @Test
    void sharedCommandTreeRejectsInvalidSizesAndUnknownAtlas() {
        final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(AtlasCommands.create());
        for (String command :
                new String[] {
                    "atlas 0",
                    "atlas 1025",
                    "atlas -1",
                    "atlas glint 0",
                    "atlas vanilla 1.5",
                    "atlas unknown"
                }) {
            final var parsed = dispatcher.parse(command, new Object());
            assertTrue(parsed.getReader().canRead(), command);
        }
    }
}
