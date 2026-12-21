package net.xansidev.ability.config;

import java.nio.file.Path;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.xansidev.ability.config.AbberationzConfigLoader.LoadResult;

public final class ConfigHolder {
    private final AtomicReference<AbberationzConfig> current;

    public ConfigHolder() {
        this(AbberationzConfig.disabled());
    }

    public ConfigHolder(AbberationzConfig initial) {
        this.current = new AtomicReference<>(Objects.requireNonNull(initial, "initial"));
    }

    public AbberationzConfig get() {
        return current.get();
    }

    public void updateRole(Path path, String role, UUID player, boolean add) throws IOException {
        current.set(AbberationzConfigLoader.updateRole(path, get(), role, player, add));
    }

    public LoadResult loadInitial(Path path, Consumer<String> infoLog, Consumer<String> warnLog) {
        LoadResult result = AbberationzConfigLoader.loadOrCreate(path);
        if (result.valid()) {
            current.set(result.config());
            if (result.createdDefault()) {
                log(infoLog, "Created default Abberationz config at " + path);
            } else {
                log(infoLog, "Loaded Abberationz config from " + path);
            }
        } else {
            current.set(AbberationzConfig.disabled());
            log(warnLog, "Invalid Abberationz config at " + path
                + "; abilities disabled. Errors: " + String.join("; ", result.errors()));
        }
        return result;
    }

    public LoadResult reload(Path path, Consumer<String> infoLog, Consumer<String> warnLog) {
        LoadResult result = AbberationzConfigLoader.loadOrCreate(path);
        if (result.valid()) {
            current.set(result.config());
            if (result.createdDefault()) {
                log(infoLog, "Created and loaded default Abberationz config at " + path);
            } else {
                log(infoLog, "Reloaded Abberationz config from " + path);
            }
        } else {
            log(warnLog, "Failed to reload Abberationz config at " + path
                + "; keeping previous valid snapshot. Errors: " + String.join("; ", result.errors()));
        }
        return result;
    }

    private static void log(Consumer<String> logger, String message) {
        if (logger != null) {
            logger.accept(message);
        }
    }
}
