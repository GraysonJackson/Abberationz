package net.xansidev.ability.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.EOFException;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.xansidev.ability.config.AbberationzConfig.FireballConfig;
import net.xansidev.ability.config.AbberationzConfig.IgnitionBurstConfig;
import net.xansidev.ability.config.AbberationzConfig.MermaidConfig;
import net.xansidev.ability.config.AbberationzConfig.OrdersConfig;
import net.xansidev.ability.config.AbberationzConfig.RoleBindings;
import net.xansidev.ability.config.AbberationzConfig.ShriekConfig;
import net.xansidev.ability.mermaid.MermaidStyleConfig;

public final class AbberationzConfigLoader {
    public static final String DEFAULT_FILE_NAME = "abberationz.json";

    private static final int MAX_TICKS = 72000;
    private static final double MAX_RANGE_BLOCKS = 128.0;
    private static final double MAX_DAMAGE = 1000.0;
    private static final int MAX_ACTIVE_ORDERS = 16;

    private static final Pattern STRICT_INT_PATTERN = Pattern.compile("^-?(?:0|[1-9][0-9]*)$");
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern CANONICAL_UUID_PATTERN = Pattern.compile(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    );

    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .disableHtmlEscaping()
        .create();

    private AbberationzConfigLoader() {
    }

    public record LoadResult(
        AbberationzConfig config,
        boolean valid,
        boolean createdDefault,
        List<String> errors
    ) {
        public LoadResult {
            Objects.requireNonNull(config, "config");
            errors = errors == null ? List.of() : List.copyOf(errors);
        }
    }

    public static LoadResult loadOrCreate(Path path) {
        if (path == null) {
            return invalid(List.of("path: must not be null"));
        }
        if (Files.notExists(path)) {
            AbberationzConfig defaults = AbberationzConfig.defaults();
            try {
                Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(path, toJson(defaults), StandardCharsets.UTF_8);
                return new LoadResult(defaults, true, true, List.of());
            } catch (IOException e) {
                return invalid(List.of("path: failed to write default config: " + e.getMessage()));
            }
        }
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            return parseAndValidate(json);
        } catch (IOException e) {
            return invalid(List.of("path: failed to read config: " + e.getMessage()));
        }
    }

    public static LoadResult parseAndValidate(String json) {
        if (json == null || json.isBlank()) {
            return invalid(List.of("$: config JSON must not be empty"));
        }

        List<String> errors = new ArrayList<>();
        RawNode rootNode;
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.setLenient(false);
            rootNode = readNode(reader, "$", errors);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                errors.add("$: unexpected trailing content after JSON value");
            }
        } catch (EOFException e) {
            return invalid(List.of("$: unexpected end of JSON input"));
        } catch (IOException | IllegalStateException e) {
            return invalid(List.of("$: malformed JSON: " + e.getMessage()));
        }

        if (!(rootNode instanceof RawObject root)) {
            errors.add("$: root must be a JSON object");
            return invalid(errors);
        }

        Integer configVersion = readRequiredInt(root, "configVersion", errors);
        if (configVersion != null && configVersion != AbberationzConfig.CURRENT_CONFIG_VERSION) {
            errors.add("configVersion: unsupported version " + configVersion
                + " (expected " + AbberationzConfig.CURRENT_CONFIG_VERSION + ")");
        }

        boolean enabled = readOptionalBoolean(root, "$", "enabled", true, errors);
        RoleBindings roles = parseRoles(root, errors);
        MermaidConfig mermaid = parseMermaid(root, errors);
        OrdersConfig orders = parseOrders(root, errors);
        ShriekConfig shriek = parseShriek(root, errors);
        FireballConfig fireball = parseFireball(root, errors);
        IgnitionBurstConfig ignitionBurst = parseIgnitionBurst(root, errors);

        if (!errors.isEmpty()) {
            return invalid(errors);
        }

        AbberationzConfig config = new AbberationzConfig(
            AbberationzConfig.CURRENT_CONFIG_VERSION,
            enabled,
            roles,
            mermaid,
            orders,
            shriek,
            fireball,
            ignitionBurst
        );
        return new LoadResult(config, true, false, List.of());
    }

    public static AbberationzConfig readMatchingConfig(Path path, AbberationzConfig current) throws IOException {
        return validateMatchingConfig(Files.readString(path, StandardCharsets.UTF_8), current);
    }

    private static AbberationzConfig validateMatchingConfig(String json, AbberationzConfig current) throws IOException {
        LoadResult result = parseAndValidate(json);
        if (!result.valid()) {
            throw new IOException("Invalid config/abberationz.json: " + String.join("; ", result.errors())
                    + ". Repair the file and restart the server.");
        }
        if (!result.config().equals(current)) {
            throw new IOException("Config changed on disk. Restart the server before changing roles.");
        }
        return result.config();
    }

    static AbberationzConfig updateRole(Path path, AbberationzConfig current, String role, UUID uuid, boolean add)
            throws IOException {
        String json = Files.readString(path, StandardCharsets.UTF_8);
        validateMatchingConfig(json, current);
        Set<UUID> members = new LinkedHashSet<>(current.roles().members(role));
        if (!(add ? members.add(uuid) : members.remove(uuid))) {
            throw new IOException(add ? "Player already has role " + role + "."
                    : "Player does not have role " + role + ".");
        }

        // Replace only the selected role array, preserving all other JSON settings.
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonObject roles = root.getAsJsonObject("roles");
        if (roles == null) {
            roles = new JsonObject();
            root.add("roles", roles);
        }
        roles.add(role, uuidArray(members));
        String updated = GSON.toJson(root) + System.lineSeparator();
        LoadResult result = parseAndValidate(updated);
        if (!result.valid()) {
            throw new IOException("Could not validate updated config: " + String.join("; ", result.errors()));
        }

        try {
            Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "abberationz-", ".tmp");
            try {
                Files.writeString(temporary, updated, StandardCharsets.UTF_8);
                if (!Files.readString(path, StandardCharsets.UTF_8).equals(json)) {
                    throw new IOException("Config changed while saving. Restart the server before changing roles.");
                }
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new IOException("Failed to save config/abberationz.json. Check that the file is writable. "
                    + e.getMessage(), e);
        }
        return result.config();
    }

    public static String toJson(AbberationzConfig config) {
        Objects.requireNonNull(config, "config");
        JsonObject root = new JsonObject();
        root.addProperty("configVersion", config.configVersion());
        root.addProperty("enabled", config.enabled());

        JsonObject roles = new JsonObject();
        roles.add("tado", uuidArray(config.roles().tado()));
        roles.add("ghosty", uuidArray(config.roles().ghosty()));
        roles.add("baaashi", uuidArray(config.roles().baaashi()));
        root.add("roles", roles);

        JsonObject mermaid = new JsonObject();
        mermaid.addProperty("allowRainActivation", config.mermaid().allowRainActivation());
        mermaid.addProperty("waterSpeedBoost", config.mermaid().waterSpeedBoost());
        mermaid.addProperty("dryOutTicks", config.mermaid().dryOutTicks());
        mermaid.add("styles", stylesObject(config.mermaid().styles()));
        root.add("mermaid", mermaid);

        JsonObject orders = new JsonObject();
        orders.addProperty("cooldownTicks", config.orders().cooldownTicks());
        orders.addProperty("rangeBlocks", config.orders().rangeBlocks());
        orders.addProperty("moveAwayTimeoutTicks", config.orders().moveAwayTimeoutTicks());
        orders.addProperty("followDurationTicks", config.orders().followDurationTicks());
        orders.addProperty("protectDurationTicks", config.orders().protectDurationTicks());
        orders.addProperty("attackTimeoutTicks", config.orders().attackTimeoutTicks());
        orders.addProperty("attackNoProgressGraceTicks", config.orders().attackNoProgressGraceTicks());
        orders.addProperty("attackVictimRadiusBlocks", config.orders().attackVictimRadiusBlocks());
        orders.addProperty("protectionRadiusBlocks", config.orders().protectionRadiusBlocks());
        orders.addProperty("maxActiveOrdersPerCaster", config.orders().maxActiveOrdersPerCaster());
        root.add("orders", orders);

        JsonObject shriek = new JsonObject();
        shriek.addProperty("cooldownTicks", config.shriek().cooldownTicks());
        shriek.addProperty("rangeBlocks", config.shriek().rangeBlocks());
        shriek.addProperty("damage", config.shriek().damage());
        root.add("shriek", shriek);

        JsonObject fireball = new JsonObject();
        fireball.addProperty("cooldownTicks", config.fireball().cooldownTicks());
        fireball.addProperty("damage", config.fireball().damage());
        fireball.addProperty("burnTicks", config.fireball().burnTicks());
        fireball.addProperty("lifetimeTicks", config.fireball().lifetimeTicks());
        root.add("fireball", fireball);

        JsonObject ignitionBurst = new JsonObject();
        ignitionBurst.addProperty("cooldownTicks", config.ignitionBurst().cooldownTicks());
        ignitionBurst.addProperty("radiusBlocks", config.ignitionBurst().radiusBlocks());
        ignitionBurst.addProperty("burnTicks", config.ignitionBurst().burnTicks());
        ignitionBurst.addProperty("damage", config.ignitionBurst().damage());
        root.add("ignitionBurst", ignitionBurst);

        return GSON.toJson(root) + System.lineSeparator();
    }

    private static JsonArray uuidArray(Set<UUID> uuids) {
        JsonArray array = new JsonArray();
        for (UUID uuid : uuids) {
            array.add(uuid.toString());
        }
        return array;
    }

    private static JsonObject stylesObject(Map<UUID, MermaidStyleConfig> styles) {
        JsonObject stylesJson = new JsonObject();
        for (Map.Entry<UUID, MermaidStyleConfig> entry : styles.entrySet()) {
            MermaidStyleConfig style = entry.getValue();
            JsonObject styleJson = new JsonObject();
            styleJson.addProperty("tail", style.tail());
            styleJson.addProperty("model", style.model());
            addColorProperty(styleJson, "tailColor", style.tailColor());
            styleJson.addProperty("hasBra", style.hasBra());
            addColorProperty(styleJson, "braColor", style.braColor());
            styleJson.addProperty("hasGradient", style.hasGradient());
            addColorProperty(styleJson, "gradientColor", style.gradientColor());
            styleJson.addProperty("glint", style.glint());
            styleJson.addProperty("permanent", style.permanent());
            stylesJson.add(entry.getKey().toString(), styleJson);
        }
        return stylesJson;
    }

    private static void addColorProperty(JsonObject obj, String key, int color) {
        if (color == MermaidStyleConfig.NO_COLOR) {
            obj.add(key, JsonNull.INSTANCE);
        } else {
            obj.addProperty(key, String.format(Locale.ROOT, "#%06X", color));
        }
    }

    private static LoadResult invalid(List<String> errors) {
        return new LoadResult(AbberationzConfig.disabled(), false, false, errors);
    }

    private static RoleBindings parseRoles(RawObject root, List<String> errors) {
        RawObject rolesObj = readOptionalObject(root, "roles", errors);
        if (rolesObj == null) {
            return RoleBindings.empty();
        }
        Set<UUID> tado = readUuidSet(rolesObj, "roles", "tado", errors);
        Set<UUID> ghosty = readUuidSet(rolesObj, "roles", "ghosty", errors);
        Set<UUID> baaashi = readUuidSet(rolesObj, "roles", "baaashi", errors);
        return new RoleBindings(tado, ghosty, baaashi);
    }

    private static MermaidConfig parseMermaid(RawObject root, List<String> errors) {
        MermaidConfig defaults = MermaidConfig.defaults();
        RawObject obj = readOptionalObject(root, "mermaid", errors);
        if (obj == null) {
            return defaults;
        }
        boolean allowRain = readOptionalBoolean(obj, "mermaid", "allowRainActivation",
            defaults.allowRainActivation(), errors);
        boolean waterSpeedBoost = readOptionalBoolean(obj, "mermaid", "waterSpeedBoost",
            defaults.waterSpeedBoost(), errors);
        int dryOutTicks = readOptionalInt(obj, "mermaid", "dryOutTicks",
            defaults.dryOutTicks(), 0, MAX_TICKS, errors);
        Map<UUID, MermaidStyleConfig> styles = parseMermaidStyles(obj, errors);
        return new MermaidConfig(allowRain, dryOutTicks, styles, waterSpeedBoost);
    }

    private static Map<UUID, MermaidStyleConfig> parseMermaidStyles(RawObject mermaidObj, List<String> errors) {
        RawNode node = mermaidObj.entries().get("styles");
        if (node == null) {
            return Map.of();
        }
        if (!(node instanceof RawObject stylesObj)) {
            errors.add("mermaid.styles: expected JSON object");
            return Map.of();
        }
        Map<UUID, MermaidStyleConfig> result = new LinkedHashMap<>();
        for (Map.Entry<String, RawNode> entry : stylesObj.entries().entrySet()) {
            String rawKey = entry.getKey();
            String entryPath = "mermaid.styles." + rawKey;
            if (!CANONICAL_UUID_PATTERN.matcher(rawKey).matches()) {
                errors.add(entryPath + ": invalid UUID '" + rawKey + "'");
                continue;
            }
            UUID uuid;
            try {
                uuid = UUID.fromString(rawKey);
            } catch (IllegalArgumentException e) {
                errors.add(entryPath + ": invalid UUID '" + rawKey + "'");
                continue;
            }
            if (result.containsKey(uuid)) {
                errors.add(entryPath + ": duplicate UUID key '" + uuid + "'");
                continue;
            }
            if (!(entry.getValue() instanceof RawObject styleObj)) {
                errors.add(entryPath + ": expected JSON object");
                continue;
            }
            String tail = readOptionalTail(styleObj, entryPath, errors);
            int defaultModel = MermaidStyleConfig.defaultModelForTail(tail);
            int model = readOptionalInt(styleObj, entryPath, "model",
                defaultModel, MermaidStyleConfig.MIN_MODEL, MermaidStyleConfig.MAX_MODEL, errors);
            int tailColor = readOptionalColor(styleObj, entryPath, "tailColor", errors);
            boolean hasBra = readOptionalBoolean(styleObj, entryPath, "hasBra", false, errors);
            int braColor = readOptionalColor(styleObj, entryPath, "braColor", errors);
            boolean hasGradient = readOptionalBoolean(styleObj, entryPath, "hasGradient", false, errors);
            int gradientColor = readOptionalColor(styleObj, entryPath, "gradientColor", errors);
            boolean glint = readOptionalBoolean(styleObj, entryPath, "glint", false, errors);
            boolean permanent = readOptionalBoolean(styleObj, entryPath, "permanent", false, errors);
            result.put(uuid, new MermaidStyleConfig(
                tail,
                model,
                tailColor,
                hasBra,
                braColor,
                hasGradient,
                gradientColor,
                glint,
                permanent
            ));
        }
        return result;
    }

    private static String readOptionalTail(RawObject obj, String parentPath, List<String> errors) {
        RawNode node = obj.entries().get("tail");
        if (node == null) {
            return "";
        }
        String path = parentPath + ".tail";
        if (!(node instanceof RawString str)) {
            errors.add(path + ": expected string");
            return "";
        }
        if (!MermaidStyleConfig.isValidStockTail(str.value())) {
            return "";
        }
        return MermaidStyleConfig.normalizeTail(str.value());
    }

    private static int readOptionalColor(RawObject obj, String parentPath, String key, List<String> errors) {
        RawNode node = obj.entries().get(key);
        if (node == null || node instanceof RawNull) {
            return MermaidStyleConfig.NO_COLOR;
        }
        String path = parentPath + "." + key;
        if (node instanceof RawString str) {
            String value = str.value();
            if (!HEX_COLOR_PATTERN.matcher(value).matches()) {
                errors.add(path + ": invalid hex color '" + value + "' (expected '#RRGGBB')");
                return MermaidStyleConfig.NO_COLOR;
            }
            return Integer.parseInt(value.substring(1), 16);
        }
        if (node instanceof RawNumber) {
            Integer value = parseExactInt(node, path, errors);
            if (value == null) {
                return MermaidStyleConfig.NO_COLOR;
            }
            if (!MermaidStyleConfig.isValidColor(value)) {
                errors.add(path + ": color value " + value + " out of range (-1 or [0, 16777215])");
                return MermaidStyleConfig.NO_COLOR;
            }
            return value;
        }
        errors.add(path + ": expected '#RRGGBB' string, integer RGB, or null");
        return MermaidStyleConfig.NO_COLOR;
    }

    private static OrdersConfig parseOrders(RawObject root, List<String> errors) {
        OrdersConfig d = OrdersConfig.defaults();
        RawObject obj = readOptionalObject(root, "orders", errors);
        if (obj == null) {
            return d;
        }
        int cooldown = readOptionalInt(obj, "orders", "cooldownTicks", d.cooldownTicks(), 0, MAX_TICKS, errors);
        double range = readOptionalDouble(obj, "orders", "rangeBlocks", d.rangeBlocks(), false, MAX_RANGE_BLOCKS, errors);
        int moveAway = readOptionalInt(obj, "orders", "moveAwayTimeoutTicks", d.moveAwayTimeoutTicks(), 1, MAX_TICKS, errors);
        int follow = readOptionalInt(obj, "orders", "followDurationTicks", d.followDurationTicks(), 1, MAX_TICKS, errors);
        int protect = readOptionalInt(obj, "orders", "protectDurationTicks", d.protectDurationTicks(), 1, MAX_TICKS, errors);
        int attack = readOptionalInt(obj, "orders", "attackTimeoutTicks", d.attackTimeoutTicks(), 1, MAX_TICKS, errors);
        int attackGrace = readOptionalInt(obj, "orders", "attackNoProgressGraceTicks",
            d.attackNoProgressGraceTicks(), 1, MAX_TICKS, errors);
        double attackVictimRadius = readOptionalDouble(obj, "orders", "attackVictimRadiusBlocks",
            d.attackVictimRadiusBlocks(), false, MAX_RANGE_BLOCKS, errors);
        double protectionRadius = readOptionalDouble(obj, "orders", "protectionRadiusBlocks",
            d.protectionRadiusBlocks(), false, MAX_RANGE_BLOCKS, errors);
        int maxActive = readOptionalInt(obj, "orders", "maxActiveOrdersPerCaster",
            d.maxActiveOrdersPerCaster(), 1, MAX_ACTIVE_ORDERS, errors);
        return new OrdersConfig(
            cooldown,
            range,
            moveAway,
            follow,
            protect,
            attack,
            attackGrace,
            attackVictimRadius,
            protectionRadius,
            maxActive
        );
    }

    private static ShriekConfig parseShriek(RawObject root, List<String> errors) {
        ShriekConfig d = ShriekConfig.defaults();
        RawObject obj = readOptionalObject(root, "shriek", errors);
        if (obj == null) {
            return d;
        }
        int cooldown = readOptionalInt(obj, "shriek", "cooldownTicks", d.cooldownTicks(), 0, MAX_TICKS, errors);
        double range = readOptionalDouble(obj, "shriek", "rangeBlocks", d.rangeBlocks(), false, MAX_RANGE_BLOCKS, errors);
        double damage = readOptionalDouble(obj, "shriek", "damage", d.damage(), true, MAX_DAMAGE, errors);
        return new ShriekConfig(cooldown, range, damage);
    }

    private static FireballConfig parseFireball(RawObject root, List<String> errors) {
        FireballConfig d = FireballConfig.defaults();
        RawObject obj = readOptionalObject(root, "fireball", errors);
        if (obj == null) {
            return d;
        }
        int cooldown = readOptionalInt(obj, "fireball", "cooldownTicks", d.cooldownTicks(), 0, MAX_TICKS, errors);
        double damage = readOptionalDouble(obj, "fireball", "damage", d.damage(), true, MAX_DAMAGE, errors);
        int burn = readOptionalInt(obj, "fireball", "burnTicks", d.burnTicks(), 0, MAX_TICKS, errors);
        int lifetime = readOptionalInt(obj, "fireball", "lifetimeTicks", d.lifetimeTicks(), 1, MAX_TICKS, errors);
        return new FireballConfig(cooldown, damage, burn, lifetime);
    }

    private static IgnitionBurstConfig parseIgnitionBurst(RawObject root, List<String> errors) {
        IgnitionBurstConfig d = IgnitionBurstConfig.defaults();
        RawObject obj = readOptionalObject(root, "ignitionBurst", errors);
        if (obj == null) {
            return d;
        }
        int cooldown = readOptionalInt(obj, "ignitionBurst", "cooldownTicks", d.cooldownTicks(), 0, MAX_TICKS, errors);
        double radius = readOptionalDouble(obj, "ignitionBurst", "radiusBlocks", d.radiusBlocks(), false, MAX_RANGE_BLOCKS, errors);
        int burn = readOptionalInt(obj, "ignitionBurst", "burnTicks", d.burnTicks(), 0, MAX_TICKS, errors);
        double damage = readOptionalDouble(obj, "ignitionBurst", "damage", d.damage(), true, MAX_DAMAGE, errors);
        return new IgnitionBurstConfig(cooldown, radius, burn, damage);
    }

    private static RawObject readOptionalObject(RawObject parent, String key, List<String> errors) {
        RawNode node = parent.entries().get(key);
        if (node == null) {
            return null;
        }
        if (node instanceof RawObject obj) {
            return obj;
        }
        errors.add(key + ": expected JSON object");
        return null;
    }

    private static Set<UUID> readUuidSet(RawObject parent, String parentPath, String key, List<String> errors) {
        RawNode node = parent.entries().get(key);
        if (node == null) {
            return Set.of();
        }
        String fieldPath = parentPath + "." + key;
        if (!(node instanceof RawArray array)) {
            errors.add(fieldPath + ": expected JSON array of UUID strings");
            return Set.of();
        }
        LinkedHashSet<UUID> result = new LinkedHashSet<>();
        List<RawNode> elements = array.elements();
        for (int i = 0; i < elements.size(); i++) {
            String elemPath = fieldPath + "[" + i + "]";
            RawNode elem = elements.get(i);
            if (!(elem instanceof RawString str)) {
                errors.add(elemPath + ": expected UUID string");
                continue;
            }
            String trimmed = str.value().trim();
            if (!CANONICAL_UUID_PATTERN.matcher(trimmed).matches()) {
                errors.add(elemPath + ": invalid UUID '" + str.value() + "'");
                continue;
            }
            try {
                result.add(UUID.fromString(trimmed));
            } catch (IllegalArgumentException e) {
                errors.add(elemPath + ": invalid UUID '" + str.value() + "'");
            }
        }
        return result;
    }

    private static Integer readRequiredInt(RawObject obj, String key, List<String> errors) {
        RawNode node = obj.entries().get(key);
        if (node == null) {
            errors.add(key + ": missing required integer");
            return null;
        }
        return parseExactInt(node, key, errors);
    }

    private static int readOptionalInt(
        RawObject obj,
        String parentPath,
        String key,
        int defaultValue,
        int min,
        int max,
        List<String> errors
    ) {
        RawNode node = obj.entries().get(key);
        if (node == null) {
            return defaultValue;
        }
        String path = parentPath + "." + key;
        Integer value = parseExactInt(node, path, errors);
        if (value == null) {
            return defaultValue;
        }
        if (value < min || value > max) {
            errors.add(path + ": value " + value + " out of range [" + min + ", " + max + "]");
            return defaultValue;
        }
        return value;
    }

    private static Integer parseExactInt(RawNode node, String path, List<String> errors) {
        if (!(node instanceof RawNumber num)) {
            errors.add(path + ": expected exact integer");
            return null;
        }
        String raw = num.raw();
        if (!STRICT_INT_PATTERN.matcher(raw).matches()) {
            errors.add(path + ": expected exact integer, got '" + raw + "'");
            return null;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            errors.add(path + ": integer out of 32-bit range '" + raw + "'");
            return null;
        }
    }

    private static double readOptionalDouble(
        RawObject obj,
        String parentPath,
        String key,
        double defaultValue,
        boolean allowZero,
        double max,
        List<String> errors
    ) {
        RawNode node = obj.entries().get(key);
        if (node == null) {
            return defaultValue;
        }
        String path = parentPath + "." + key;
        if (!(node instanceof RawNumber num)) {
            errors.add(path + ": expected finite number");
            return defaultValue;
        }
        double value;
        try {
            value = Double.parseDouble(num.raw());
        } catch (NumberFormatException e) {
            errors.add(path + ": invalid number '" + num.raw() + "'");
            return defaultValue;
        }
        if (!Double.isFinite(value)) {
            errors.add(path + ": number must be finite");
            return defaultValue;
        }
        boolean lowerOk = allowZero ? value >= 0.0 : value > 0.0;
        if (!lowerOk || value > max) {
            String lowerBound = allowZero ? "[0.0, " : "(0.0, ";
            errors.add(path + ": value " + value + " out of range " + lowerBound + max + "]");
            return defaultValue;
        }
        return value;
    }

    private static boolean readOptionalBoolean(
        RawObject obj,
        String parentPath,
        String key,
        boolean defaultValue,
        List<String> errors
    ) {
        RawNode node = obj.entries().get(key);
        if (node == null) {
            return defaultValue;
        }
        if (node instanceof RawBoolean bool) {
            return bool.value();
        }
        errors.add(parentPath + "." + key + ": expected boolean");
        return defaultValue;
    }

    private static RawNode readNode(JsonReader reader, String path, List<String> errors) throws IOException {
        JsonToken token = reader.peek();
        return switch (token) {
            case BEGIN_OBJECT -> {
                reader.beginObject();
                Map<String, RawNode> entries = new LinkedHashMap<>();
                while (reader.hasNext()) {
                    String name = reader.nextName();
                    String childPath = "$".equals(path) ? name : path + "." + name;
                    if (entries.containsKey(name)) {
                        errors.add(childPath + ": duplicate JSON key");
                    }
                    entries.put(name, readNode(reader, childPath, errors));
                }
                reader.endObject();
                yield new RawObject(entries);
            }
            case BEGIN_ARRAY -> {
                reader.beginArray();
                List<RawNode> elements = new ArrayList<>();
                int index = 0;
                while (reader.hasNext()) {
                    elements.add(readNode(reader, path + "[" + index + "]", errors));
                    index++;
                }
                reader.endArray();
                yield new RawArray(elements);
            }
            case STRING -> new RawString(reader.nextString());
            case NUMBER -> new RawNumber(reader.nextString());
            case BOOLEAN -> new RawBoolean(reader.nextBoolean());
            case NULL -> {
                reader.nextNull();
                yield RawNull.INSTANCE;
            }
            default -> throw new IllegalStateException("Unexpected token " + token + " at " + path);
        };
    }

    private sealed interface RawNode permits RawObject, RawArray, RawString, RawNumber, RawBoolean, RawNull {
    }

    private record RawObject(Map<String, RawNode> entries) implements RawNode {
    }

    private record RawArray(List<RawNode> elements) implements RawNode {
    }

    private record RawString(String value) implements RawNode {
    }

    private record RawNumber(String raw) implements RawNode {
    }

    private record RawBoolean(boolean value) implements RawNode {
    }

    private static final class RawNull implements RawNode {
        static final RawNull INSTANCE = new RawNull();
    }
}
