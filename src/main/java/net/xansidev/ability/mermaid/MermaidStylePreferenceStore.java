package net.xansidev.ability.mermaid;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class MermaidStylePreferenceStore {
    public static final String DEFAULT_FILE_NAME = "abberationz-mermaid-styles.json";
    public static final int CURRENT_VERSION = 1;

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern CANONICAL_UUID_PATTERN = Pattern.compile(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    );

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();

    private final AtomicReference<Map<UUID, MermaidStylePreference>> preferences = new AtomicReference<>(Map.of());
    private volatile Path backingPath;
    private volatile boolean loadedValid = true;

    public synchronized void load(Path path, Consumer<String> infoLog, Consumer<String> warnLog) {
        this.backingPath = Objects.requireNonNull(path, "path");
        if (Files.notExists(path)) {
            preferences.set(Map.of());
            loadedValid = true;
            log(infoLog, "No saved Mermaid appearance preferences at " + path + "; starting empty");
            return;
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            Map<UUID, MermaidStylePreference> parsed = parse(json);
            preferences.set(Collections.unmodifiableMap(parsed));
            loadedValid = true;
            log(infoLog, "Loaded " + parsed.size() + " Mermaid appearance preference(s) from " + path);
        } catch (IOException | IllegalArgumentException e) {
            preferences.set(Map.of());
            loadedValid = false;
            log(warnLog, "Invalid Mermaid appearance preferences at " + path
                    + "; keeping file untouched and rejecting saves until fixed. Error: " + e.getMessage());
        }
    }

    public boolean isLoadedValid() {
        return loadedValid;
    }

    public int size() {
        return preferences.get().size();
    }

    public Optional<MermaidStylePreference> preferenceFor(UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(preferences.get().get(uuid));
    }

    public synchronized boolean setPreference(UUID uuid, MermaidStylePreference preference) throws IOException {
        Objects.requireNonNull(uuid, "uuid");
        Objects.requireNonNull(preference, "preference");
        ensureWritable();
        Map<UUID, MermaidStylePreference> current = preferences.get();
        if (Objects.equals(current.get(uuid), preference)) {
            return false;
        }
        Map<UUID, MermaidStylePreference> updated = new LinkedHashMap<>(current);
        updated.put(uuid, preference);
        writeAtomically(backingPath, serialize(updated));
        preferences.set(Collections.unmodifiableMap(updated));
        return true;
    }

    public synchronized boolean removePreference(UUID uuid) throws IOException {
        Objects.requireNonNull(uuid, "uuid");
        ensureWritable();
        Map<UUID, MermaidStylePreference> current = preferences.get();
        if (!current.containsKey(uuid)) {
            return false;
        }
        Map<UUID, MermaidStylePreference> updated = new LinkedHashMap<>(current);
        updated.remove(uuid);
        writeAtomically(backingPath, serialize(updated));
        preferences.set(Collections.unmodifiableMap(updated));
        return true;
    }

    private void ensureWritable() throws IOException {
        if (backingPath == null) {
            throw new IOException("Preferences store has not been initialized");
        }
        if (!loadedValid) {
            throw new IOException("Preferences file failed validation on load; refusing to overwrite");
        }
    }

    public static Map<UUID, MermaidStylePreference> parse(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON must not be empty");
        }
        JsonElement rootElem;
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setLenient(false);
            rootElem = JsonParser.parseReader(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IllegalArgumentException("Unexpected trailing JSON content");
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Malformed JSON: " + e.getMessage(), e);
        }
        if (rootElem == null || !rootElem.isJsonObject()) {
            throw new IllegalArgumentException("Root must be a JSON object");
        }
        JsonObject root = rootElem.getAsJsonObject();
        int version = readRequiredVersion(root);
        if (version != CURRENT_VERSION) {
            throw new IllegalArgumentException("Unsupported version " + version + " (expected " + CURRENT_VERSION + ")");
        }
        JsonElement prefsElem = root.get("preferences");
        if (prefsElem == null) {
            return new LinkedHashMap<>();
        }
        if (!prefsElem.isJsonObject()) {
            throw new IllegalArgumentException("preferences must be a JSON object");
        }
        JsonObject prefsObj = prefsElem.getAsJsonObject();
        Map<UUID, MermaidStylePreference> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : prefsObj.entrySet()) {
            String rawUuid = entry.getKey();
            if (!CANONICAL_UUID_PATTERN.matcher(rawUuid).matches()) {
                throw new IllegalArgumentException("Invalid UUID key '" + rawUuid + "'");
            }
            UUID uuid = UUID.fromString(rawUuid);
            if (!entry.getValue().isJsonObject()) {
                throw new IllegalArgumentException("Entry for " + rawUuid + " must be a JSON object");
            }
            JsonObject obj = entry.getValue().getAsJsonObject();
            String tail = readTail(obj, rawUuid);
            int tailColor = readColor(obj, "tailColor", rawUuid);
            boolean hasGradient = readBoolean(obj, "hasGradient", false, rawUuid);
            int gradientColor = readColor(obj, "gradientColor", rawUuid);
            result.put(uuid, new MermaidStylePreference(tail, tailColor, hasGradient, gradientColor));
        }
        return result;
    }

    public static String serialize(Map<UUID, MermaidStylePreference> map) {
        JsonObject root = new JsonObject();
        root.addProperty("version", CURRENT_VERSION);
        JsonObject prefs = new JsonObject();
        for (Map.Entry<UUID, MermaidStylePreference> entry : map.entrySet()) {
            MermaidStylePreference pref = entry.getValue();
            JsonObject obj = new JsonObject();
            obj.addProperty("tail", pref.tail());
            addColor(obj, "tailColor", pref.tailColor());
            obj.addProperty("hasGradient", pref.hasGradient());
            addColor(obj, "gradientColor", pref.hasGradient() ? pref.gradientColor() : MermaidStyleConfig.NO_COLOR);
            prefs.add(entry.getKey().toString(), obj);
        }
        root.add("preferences", prefs);
        return GSON.toJson(root) + System.lineSeparator();
    }

    private static void writeAtomically(Path path, String content) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent, "abberationz-mermaid-", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static int readRequiredVersion(JsonObject root) {
        JsonElement elem = root.get("version");
        if (elem == null || !elem.isJsonPrimitive()) {
            throw new IllegalArgumentException("Missing required integer 'version'");
        }
        JsonPrimitive prim = elem.getAsJsonPrimitive();
        if (!prim.isNumber()) {
            throw new IllegalArgumentException("'version' must be an integer");
        }
        String raw = prim.getAsString();
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'version' must be an exact integer, got '" + raw + "'");
        }
    }

    private static String readTail(JsonObject obj, String uuidKey) {
        JsonElement elem = obj.get("tail");
        if (elem == null || elem instanceof JsonNull) {
            return "";
        }
        if (!elem.isJsonPrimitive() || !elem.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(uuidKey + ".tail must be a string");
        }
        String raw = elem.getAsString();
        if (!MermaidStylePreference.isValidRawTail(raw)) {
            throw new IllegalArgumentException(uuidKey + ".tail invalid stock tail '" + raw + "'");
        }
        return MermaidStyleConfig.normalizeTail(raw);
    }

    private static int readColor(JsonObject obj, String key, String uuidKey) {
        JsonElement elem = obj.get(key);
        if (elem == null || elem instanceof JsonNull) {
            return MermaidStyleConfig.NO_COLOR;
        }
        if (!elem.isJsonPrimitive()) {
            throw new IllegalArgumentException(uuidKey + "." + key + " must be '#RRGGBB' or null");
        }
        JsonPrimitive prim = elem.getAsJsonPrimitive();
        if (prim.isString()) {
            String value = prim.getAsString();
            if (!HEX_COLOR_PATTERN.matcher(value).matches()) {
                throw new IllegalArgumentException(uuidKey + "." + key + " invalid hex color '" + value + "'");
            }
            return Integer.parseInt(value.substring(1), 16);
        }
        if (prim.isNumber()) {
            try {
                int value = Integer.parseInt(prim.getAsString());
                if (!MermaidStyleConfig.isValidColor(value)) {
                    throw new IllegalArgumentException(uuidKey + "." + key + " color out of range: " + value);
                }
                return value;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(uuidKey + "." + key + " must be '#RRGGBB', integer RGB, or null");
            }
        }
        throw new IllegalArgumentException(uuidKey + "." + key + " must be '#RRGGBB' or null");
    }

    private static boolean readBoolean(JsonObject obj, String key, boolean defaultValue, String uuidKey) {
        JsonElement elem = obj.get(key);
        if (elem == null) {
            return defaultValue;
        }
        if (!elem.isJsonPrimitive() || !elem.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(uuidKey + "." + key + " must be a boolean");
        }
        return elem.getAsBoolean();
    }

    private static void addColor(JsonObject obj, String key, int color) {
        if (color == MermaidStyleConfig.NO_COLOR) {
            obj.add(key, JsonNull.INSTANCE);
        } else {
            obj.addProperty(key, String.format(Locale.ROOT, "#%06X", color));
        }
    }

    private static void log(Consumer<String> logger, String message) {
        if (logger != null) {
            logger.accept(message);
        }
    }
}
