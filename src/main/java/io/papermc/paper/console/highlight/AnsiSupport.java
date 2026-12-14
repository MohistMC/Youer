package io.papermc.paper.console.highlight;

/**
 * Youer - ANSI support check for the log4j highlight converters.
 *
 * <p>The upstream TerminalConsoleAppender.isAnsiSupported() pulls in jline 3.x
 * ({@code TerminalBuilder}) which is incompatible with the jline 4.x used by
 * pearl-console. Since these converters are only installed on the PearlConsole
 * terminal appender (which always supports ANSI), we simply return true. Set
 * {@code -Dterminal.ansi=false} to force-disable highlighting if ever needed.
 */
public final class AnsiSupport {
    private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("terminal.ansi", "true"));

    private AnsiSupport() {
    }

    public static boolean isAnsiSupported() {
        return ENABLED;
    }
}
