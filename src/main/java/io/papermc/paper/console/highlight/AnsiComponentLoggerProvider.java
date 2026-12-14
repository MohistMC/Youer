package io.papermc.paper.console.highlight;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.kyori.adventure.text.logger.slf4j.ComponentLoggerProvider;
import net.kyori.adventure.text.serializer.ansi.ANSIComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.jetbrains.annotations.NotNull;
import org.slf4j.LoggerFactory;

/**
 * Youer - ANSI-capable ComponentLoggerProvider that lives on the AppClassLoader.
 *
 * <p>The usual Paper provider (io.papermc.paper.adventure.providers.ComponentLoggerProviderImpl)
 * is bundled in the FML neoforge jar. log4j/ComponentLogger initializes before FML builds its
 * module layer, so ServiceLoader cannot see that provider and falls back to Adventure's plain
 * serializer - which strips the Adventure colours from messages like the green TPS numbers.
 * This self-contained provider only uses classes available on the AppClassLoader (libraries),
 * so it is discovered at startup and keeps component colours as ANSI.
 */
public final class AnsiComponentLoggerProvider implements ComponentLoggerProvider {

    private static final ANSIComponentSerializer SERIALIZER = ANSIComponentSerializer.builder().build();

    @Override
    public @NotNull ComponentLogger logger(@NotNull LoggerHelper helper, @NotNull String name) {
        return helper.delegating(LoggerFactory.getLogger(name), this::serialize);
    }

    private String serialize(final Component message) {
        return SERIALIZER.serialize(GlobalTranslator.render(message, Locale.getDefault()));
    }
}
