package net.xansidev.ability.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.config.AbberationzConfig.FireballConfig;
import net.xansidev.ability.config.AbberationzConfig.IgnitionBurstConfig;
import net.xansidev.ability.config.AbberationzConfig.MermaidConfig;
import net.xansidev.ability.config.AbberationzConfig.OrdersConfig;
import net.xansidev.ability.config.AbberationzConfig.RoleBindings;
import net.xansidev.ability.config.AbberationzConfig.ShriekConfig;
import net.xansidev.ability.config.AbberationzConfigLoader.LoadResult;
import net.xansidev.ability.mermaid.MermaidStyleConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AbberationzConfigLoaderTest {

    // Deterministic fake test UUIDs
    private static final UUID TADO_UUID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID GHOSTY_UUID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID BAAASHI_UUID = UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID MULTI_UUID = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final UUID UNASSIGNED_UUID = UUID.fromString("55555555-5555-4555-8555-555555555555");

    @TempDir
    Path tempDir;

    @Test
    void loadOrCreateMissingFileCreatesValidDefaultWithEmptyBindings() throws IOException {
        Path configPath = tempDir.resolve("nested").resolve(AbberationzConfigLoader.DEFAULT_FILE_NAME);
        assertFalse(Files.exists(configPath));

        LoadResult result = AbberationzConfigLoader.loadOrCreate(configPath);

        assertTrue(result.valid());
        assertTrue(result.createdDefault());
        assertTrue(result.errors().isEmpty());
        assertTrue(result.config().enabled());
        assertTrue(Files.exists(configPath));

        assertEquals(Set.of(), result.config().permissionsFor(TADO_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(GHOSTY_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(BAAASHI_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(UNASSIGNED_UUID));

        String writtenJson = Files.readString(configPath, StandardCharsets.UTF_8);
        LoadResult reparsed = AbberationzConfigLoader.parseAndValidate(writtenJson);
        assertTrue(reparsed.valid());
        assertEquals(result.config(), reparsed.config());
    }

    @Test
    void defaultsMatchGuideValues() {
        AbberationzConfig defaults = AbberationzConfig.defaults();

        assertEquals(1, defaults.configVersion());
        assertTrue(defaults.enabled());
        assertFalse(defaults.mermaid().allowRainActivation());
        assertEquals(0, defaults.mermaid().dryOutTicks());
        assertEquals(Map.of(), defaults.mermaid().styles());
        assertEquals(MermaidStyleConfig.DEFAULT, defaults.mermaid().styleFor(UNASSIGNED_UUID));

        OrdersConfig orders = defaults.orders();
        assertEquals(40, orders.cooldownTicks());
        assertEquals(6.0, orders.rangeBlocks());
        assertEquals(400, orders.moveAwayTimeoutTicks());
        assertEquals(1200, orders.followDurationTicks());
        assertEquals(1200, orders.protectDurationTicks());
        assertEquals(1200, orders.attackTimeoutTicks());
        assertEquals(100, orders.attackNoProgressGraceTicks());
        assertEquals(5.0, orders.attackVictimRadiusBlocks());
        assertEquals(6.0, orders.protectionRadiusBlocks());
        assertEquals(1, orders.maxActiveOrdersPerCaster());

        ShriekConfig shriek = defaults.shriek();
        assertEquals(160, shriek.cooldownTicks());
        assertEquals(10.0, shriek.rangeBlocks());
        assertEquals(8.0, shriek.damage());

        FireballConfig fireball = defaults.fireball();
        assertEquals(160, fireball.cooldownTicks());
        assertEquals(4.0, fireball.damage());
        assertEquals(80, fireball.burnTicks());
        assertEquals(100, fireball.lifetimeTicks());

        IgnitionBurstConfig burst = defaults.ignitionBurst();
        assertEquals(200, burst.cooldownTicks());
        assertEquals(4.0, burst.radiusBlocks());
        assertEquals(80, burst.burnTicks());
        assertEquals(0.0, burst.damage());

        assertEquals(40, defaults.cooldownTicksFor(AbilityAction.ORDER_MOVE_AWAY));
        assertEquals(40, defaults.cooldownTicksFor(AbilityAction.ORDER_FOLLOW_ME));
        assertEquals(40, defaults.cooldownTicksFor(AbilityAction.ORDER_PROTECT_ME));
        assertEquals(40, defaults.cooldownTicksFor(AbilityAction.ORDER_ATTACK));
        assertEquals(0, defaults.cooldownTicksFor(AbilityAction.ORDER_RELEASE));
        assertEquals(160, defaults.cooldownTicksFor(AbilityAction.GHOSTY_SHRIEK));
        assertEquals(160, defaults.cooldownTicksFor(AbilityAction.BAAASHI_FIREBALL));
        assertEquals(200, defaults.cooldownTicksFor(AbilityAction.BAAASHI_IGNITION_BURST));
    }

    @Test
    void roleBindingsGrantExactMatrixUppercaseUuidsAndUnion() {
        String json = """
            {
              "configVersion": 1,
              "roles": {
                "tado": ["%s", "%s"],
                "ghosty": ["%s"],
                "baaashi": ["%s", "%s"]
              }
            }
            """.formatted(
            TADO_UUID.toString().toUpperCase(Locale.ROOT),
            MULTI_UUID.toString(),
            GHOSTY_UUID.toString().toUpperCase(Locale.ROOT),
            BAAASHI_UUID.toString(),
            MULTI_UUID.toString().toUpperCase(Locale.ROOT)
        );

        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertTrue(result.valid(), () -> "Unexpected errors: " + result.errors());

        AbberationzConfig config = result.config();
        assertEquals(Set.of(AbilityPermission.MERMAID), config.permissionsFor(TADO_UUID));
        assertEquals(
            EnumSet.of(
                AbilityPermission.MERMAID,
                AbilityPermission.GHOSTY_ORDERS,
                AbilityPermission.GHOSTY_SHRIEK
            ),
            config.permissionsFor(GHOSTY_UUID)
        );
        assertEquals(Set.of(AbilityPermission.BAAASHI_FIRE), config.permissionsFor(BAAASHI_UUID));
        assertEquals(
            EnumSet.of(AbilityPermission.MERMAID, AbilityPermission.BAAASHI_FIRE),
            config.permissionsFor(MULTI_UUID)
        );
        assertEquals(Set.of(), config.permissionsFor(UNASSIGNED_UUID));
    }

    @Test
    void zeroCooldownTicksExplicitlyAllowed() {
        String json = """
            {
              "configVersion": 1,
              "orders": { "cooldownTicks": 0 },
              "shriek": { "cooldownTicks": 0 },
              "fireball": { "cooldownTicks": 0 },
              "ignitionBurst": { "cooldownTicks": 0 }
            }
            """;

        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertTrue(result.valid(), () -> "Unexpected errors: " + result.errors());
        assertEquals(0, result.config().orders().cooldownTicks());
        assertEquals(0, result.config().shriek().cooldownTicks());
        assertEquals(0, result.config().fireball().cooldownTicks());
        assertEquals(0, result.config().ignitionBurst().cooldownTicks());
    }

    @Test
    void malformedJsonTrailingGarbageDuplicateKeysAndNonObjectRootFailSafely() {
        assertInvalidWithoutField("{ \"configVersion\": 1");
        assertInvalidWithoutField("");
        assertInvalidWithoutField("   ");
        assertInvalidWithoutField("{ \"configVersion\": 1 } trailing");
        assertInvalidWithoutField("[]");
        assertInvalidWithoutField("\"hello\"");
        assertInvalidWithoutField("123");
        assertInvalidWithoutField("true");
        assertInvalidWithoutField("null");

        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "configVersion": 1
                }
                """,
            "configVersion"
        );
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "orders": {
                    "cooldownTicks": 40,
                    "cooldownTicks": 20
                  }
                }
                """,
            "orders.cooldownTicks"
        );
    }

    @Test
    void wrongConfigVersionFailsSafelyNamingField() {
        assertInvalidNamingField("{ \"configVersion\": 2 }", "configVersion");
        assertInvalidNamingField("{ \"configVersion\": 1.5 }", "configVersion");
        assertInvalidNamingField("{ \"configVersion\": \"1\" }", "configVersion");
        assertInvalidNamingField("{}", "configVersion");
    }

    @Test
    void invalidUuidFailsSafelyNamingExactField() {
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "roles": {
                    "tado": ["tadoyakes"]
                  }
                }
                """,
            "roles.tado[0]"
        );
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "roles": {
                    "ghosty": ["%s", "not-a-uuid"]
                  }
                }
                """.formatted(GHOSTY_UUID),
            "roles.ghosty[1]"
        );
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "roles": {
                    "baaashi": ["11111111111141118111111111111111"]
                  }
                }
                """,
            "roles.baaashi[0]"
        );
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "roles": {
                    "tado": [123]
                  }
                }
                """,
            "roles.tado[0]"
        );
    }

    @Test
    void invalidNumbersAndTypesFailSafelyWithFieldNames() {
        // Strict JSON rejects bare NaN / Infinity tokens
        assertInvalidWithoutField("{ \"configVersion\": 1, \"shriek\": { \"damage\": NaN } }");
        assertInvalidWithoutField("{ \"configVersion\": 1, \"shriek\": { \"damage\": Infinity } }");

        // Quoted NaN / Infinity and overflowing exponent fail with field names
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"damage\": \"NaN\" } }", "shriek.damage");
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"damage\": \"Infinity\" } }", "shriek.damage");
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"rangeBlocks\": 1e309 } }", "shriek.rangeBlocks");

        // Negative cooldown
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"cooldownTicks\": -1 } }", "orders.cooldownTicks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"cooldownTicks\": -5 } }", "shriek.cooldownTicks");

        // rangeBlocks == 0 or > 128
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"rangeBlocks\": 0 } }", "orders.rangeBlocks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"rangeBlocks\": 128.1 } }", "orders.rangeBlocks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"rangeBlocks\": 0.0 } }", "shriek.rangeBlocks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"rangeBlocks\": 200 } }", "shriek.rangeBlocks");

        // Negative damage
        assertInvalidNamingField("{ \"configVersion\": 1, \"shriek\": { \"damage\": -0.5 } }", "shriek.damage");
        assertInvalidNamingField("{ \"configVersion\": 1, \"fireball\": { \"damage\": -1 } }", "fireball.damage");
        assertInvalidNamingField("{ \"configVersion\": 1, \"ignitionBurst\": { \"damage\": -2.0 } }", "ignitionBurst.damage");

        // Float where int expected
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"cooldownTicks\": 40.5 } }", "orders.cooldownTicks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"attackNoProgressGraceTicks\": 0 } }", "orders.attackNoProgressGraceTicks");
        assertInvalidNamingField("{ \"configVersion\": 1, \"orders\": { \"maxActiveOrdersPerCaster\": 1.0 } }", "orders.maxActiveOrdersPerCaster");
        assertInvalidNamingField("{ \"configVersion\": 1, \"fireball\": { \"burnTicks\": 80.25 } }", "fireball.burnTicks");

        // String where boolean expected
        assertInvalidNamingField("{ \"configVersion\": 1, \"mermaid\": { \"allowRainActivation\": \"true\" } }", "mermaid.allowRainActivation");
    }

    @Test
    void configHolderLoadInitialDisablesOnInvalidAndReloadPreservesLastValidSnapshot() throws IOException {
        Path badPath = tempDir.resolve("bad-initial.json");
        Files.writeString(badPath, "{ not valid json", StandardCharsets.UTF_8);

        List<String> infoLogs = new ArrayList<>();
        List<String> warnLogs = new ArrayList<>();
        ConfigHolder holder = new ConfigHolder();

        LoadResult initialBad = holder.loadInitial(badPath, infoLogs::add, warnLogs::add);
        assertFalse(initialBad.valid());
        assertFalse(holder.get().enabled());
        assertEquals(Set.of(), holder.get().permissionsFor(GHOSTY_UUID));
        assertFalse(warnLogs.isEmpty());

        Path livePath = tempDir.resolve("abberationz.json");
        AbberationzConfig validConfig = new AbberationzConfig(
            AbberationzConfig.CURRENT_CONFIG_VERSION,
            true,
            new RoleBindings(Set.of(TADO_UUID), Set.of(GHOSTY_UUID), Set.of(BAAASHI_UUID)),
            new MermaidConfig(true),
            new OrdersConfig(20, 8.0, 300, 900, 1000, 1100, 70, 4.5, 7.5, 2),
            new ShriekConfig(100, 12.0, 6.5),
            new FireballConfig(120, 5.0, 60, 80),
            new IgnitionBurstConfig(140, 5.5, 40, 1.5)
        );
        Files.writeString(livePath, AbberationzConfigLoader.toJson(validConfig), StandardCharsets.UTF_8);

        infoLogs.clear();
        warnLogs.clear();
        LoadResult reloadValid = holder.reload(livePath, infoLogs::add, warnLogs::add);
        assertTrue(reloadValid.valid());
        assertTrue(holder.get().enabled());
        assertEquals(validConfig, holder.get());
        assertEquals(Set.of(AbilityPermission.MERMAID), holder.get().permissionsFor(TADO_UUID));

        // Corrupt the file and reload — previous valid snapshot must remain active
        Files.writeString(livePath, "{ \"configVersion\": 99, \"roles\": { \"tado\": [\"tadoyakes\"] } }", StandardCharsets.UTF_8);
        warnLogs.clear();
        LoadResult reloadInvalid = holder.reload(livePath, infoLogs::add, warnLogs::add);
        assertFalse(reloadInvalid.valid());
        assertFalse(warnLogs.isEmpty());
        assertTrue(holder.get().enabled());
        assertEquals(validConfig, holder.get());
        assertEquals(Set.of(AbilityPermission.MERMAID), holder.get().permissionsFor(TADO_UUID));
    }

    @Test
    void toJsonRoundTripsThroughParseAndValidate() {
        AbberationzConfig custom = new AbberationzConfig(
            AbberationzConfig.CURRENT_CONFIG_VERSION,
            true,
            new RoleBindings(Set.of(TADO_UUID), Set.of(GHOSTY_UUID), Set.of(BAAASHI_UUID)),
            new MermaidConfig(
                true,
                40,
                Map.of(
                    TADO_UUID,
                    new MermaidStyleConfig("h2o", 1, 0x1E90FF, true, 0xFF69B4, true, 0x00FFFF, true, false),
                    GHOSTY_UUID,
                    new MermaidStyleConfig("", 0, MermaidStyleConfig.NO_COLOR, false, MermaidStyleConfig.NO_COLOR,
                        false, MermaidStyleConfig.NO_COLOR, false, true)
                )
            ),
            new OrdersConfig(0, 12.5, 250, 600, 700, 800, 150, 3.5, 9.0, 3),
            new ShriekConfig(90, 15.0, 10.5),
            new FireballConfig(110, 6.0, 100, 120),
            new IgnitionBurstConfig(150, 6.5, 60, 2.5)
        );

        String json = AbberationzConfigLoader.toJson(custom);
        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);

        assertTrue(result.valid(), () -> "Unexpected errors: " + result.errors());
        assertEquals(custom, result.config());
    }

    @Test
    void phase1MermaidJsonRemainsBackwardsCompatible() {
        String json = """
            {"configVersion":1,"mermaid":{"allowRainActivation":false}}
            """;

        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertTrue(result.valid(), () -> "Unexpected errors: " + result.errors());
        assertFalse(result.config().mermaid().allowRainActivation());
        assertEquals(0, result.config().mermaid().dryOutTicks());
        assertEquals(Map.of(), result.config().mermaid().styles());
        assertEquals(MermaidStyleConfig.DEFAULT, result.config().mermaid().styleFor(TADO_UUID));
    }

    @Test
    void validMermaidStylesParseColorsTailsDefaultsAndDoNotGrantPermission() {
        String json = """
            {
              "configVersion": 1,
              "mermaid": {
                "allowRainActivation": true,
                "dryOutTicks": 60,
                "styles": {
                  "%s": {
                    "tail": "h2o",
                    "tailColor": "#1e90ff",
                    "hasBra": true,
                    "braColor": 16738740,
                    "hasGradient": true,
                    "gradientColor": "#00FFFF",
                    "glint": true,
                    "permanent": false
                  },
                  "%s": {
                    "tail": "siren",
                    "tailColor": null,
                    "braColor": -1
                  },
                  "%s": {
                    "tail": "default",
                    "model": 2,
                    "tailColor": 0,
                    "permanent": true
                  },
                  "%s": {
                    "tail": "ariel"
                  }
                }
              }
            }
            """.formatted(TADO_UUID, GHOSTY_UUID, UNASSIGNED_UUID, BAAASHI_UUID);

        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertTrue(result.valid(), () -> "Unexpected errors: " + result.errors());

        AbberationzConfig config = result.config();
        MermaidConfig mermaid = config.mermaid();
        assertTrue(mermaid.allowRainActivation());
        assertEquals(60, mermaid.dryOutTicks());

        assertEquals(
            new MermaidStyleConfig("h2o", 1, 0x1E90FF, true, 16738740, true, 0x00FFFF, true, false),
            mermaid.styleFor(TADO_UUID)
        );
        assertEquals(
            new MermaidStyleConfig("siren", 2, MermaidStyleConfig.NO_COLOR, false, MermaidStyleConfig.NO_COLOR,
                false, MermaidStyleConfig.NO_COLOR, false, false),
            mermaid.styleFor(GHOSTY_UUID)
        );
        assertEquals(
            new MermaidStyleConfig("", 2, 0x000000, false, MermaidStyleConfig.NO_COLOR,
                false, MermaidStyleConfig.NO_COLOR, false, true),
            mermaid.styleFor(UNASSIGNED_UUID)
        );
        assertEquals(
            new MermaidStyleConfig("ariel", 0, MermaidStyleConfig.NO_COLOR, false, MermaidStyleConfig.NO_COLOR,
                false, MermaidStyleConfig.NO_COLOR, false, false),
            mermaid.styleFor(BAAASHI_UUID)
        );
        assertEquals(MermaidStyleConfig.DEFAULT, mermaid.styleFor(MULTI_UUID));

        // Style entries alone must NEVER grant MERMAID permission
        assertEquals(Set.of(), config.permissionsFor(TADO_UUID));
        assertEquals(Set.of(), config.permissionsFor(GHOSTY_UUID));
        assertEquals(Set.of(), config.permissionsFor(UNASSIGNED_UUID));
        assertEquals(Set.of(), config.permissionsFor(BAAASHI_UUID));
    }

    @Test
    void disabledConfigRoundTripsWithoutRolePermissions() {
        LoadResult result = AbberationzConfigLoader.parseAndValidate("""
                { "configVersion": 1, "enabled": false,
                  "roles": { "ghosty": ["%s"] } }
                """.formatted(GHOSTY_UUID));
        assertTrue(result.valid());
        assertFalse(result.config().enabled());
        assertEquals(Set.of(GHOSTY_UUID), result.config().roles().ghosty());
        assertEquals(Set.of(), result.config().permissionsFor(GHOSTY_UUID));
        assertEquals(result.config(), AbberationzConfigLoader.parseAndValidate(
                AbberationzConfigLoader.toJson(result.config())).config());
        assertInvalidNamingField("{\"configVersion\":1,\"enabled\":\"false\"}", "enabled");
    }

    @Test
    void unknownStockTailFallsBackWithoutDisablingAbilities() {
        LoadResult result = AbberationzConfigLoader.parseAndValidate("""
                { "configVersion": 1, "roles": { "tado": ["%s"] },
                  "mermaid": { "styles": { "%s": { "tail": "shark" } } } }
                """.formatted(TADO_UUID, TADO_UUID));
        assertTrue(result.valid());
        assertEquals(Set.of(AbilityPermission.MERMAID), result.config().permissionsFor(TADO_UUID));
        assertEquals(MermaidStyleConfig.DEFAULT, result.config().mermaid().styleFor(TADO_UUID));
    }

    @Test
    void invalidMermaidStylesAndDryOutTicksFailSafelyWithExactFieldNames() {
        // dryOutTicks bounds & type
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "dryOutTicks": -1 } }
                """,
            "mermaid.dryOutTicks"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "dryOutTicks": 72001 } }
                """,
            "mermaid.dryOutTicks"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "dryOutTicks": 10.5 } }
                """,
            "mermaid.dryOutTicks"
        );

        // Non-object styles and non-object style entry
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": [] } }
                """,
            "mermaid.styles"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": "h2o" } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID
        );

        // Invalid UUID key
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "not-a-uuid": { "tail": "h2o" } } } }
                """,
            "mermaid.styles.not-a-uuid"
        );

        // Case-insensitive duplicate UUID key
        assertInvalidNamingField(
            """
                {
                  "configVersion": 1,
                  "mermaid": {
                    "styles": {
                      "%s": { "tail": "h2o" },
                      "%s": { "tail": "siren" }
                    }
                  }
                }
                """.formatted(TADO_UUID, TADO_UUID.toString().toUpperCase(Locale.ROOT)),
            "mermaid.styles." + TADO_UUID.toString().toUpperCase(Locale.ROOT)
        );

        // Non-string tail
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "tail": 1 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".tail"
        );

        // Invalid model range & float-as-int
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "model": 3 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".model"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "model": -1 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".model"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "model": 1.0 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".model"
        );

        // Invalid colors (hex, int range, float, boolean)
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "tailColor": "#FFF" } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".tailColor"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "braColor": "blue" } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".braColor"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "gradientColor": 16777216 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".gradientColor"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "tailColor": -2 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".tailColor"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "tailColor": 12.5 } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".tailColor"
        );
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "braColor": true } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".braColor"
        );

        // String where boolean expected inside style
        assertInvalidNamingField(
            """
                { "configVersion": 1, "mermaid": { "styles": { "%s": { "permanent": "true" } } } }
                """.formatted(TADO_UUID),
            "mermaid.styles." + TADO_UUID + ".permanent"
        );
    }

    private void assertInvalidWithoutField(String json) {
        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertFalse(result.valid(), () -> "Expected invalid JSON: " + json);
        assertFalse(result.config().enabled());
        assertEquals(Set.of(), result.config().permissionsFor(TADO_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(GHOSTY_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(BAAASHI_UUID));
        assertFalse(result.errors().isEmpty());
    }

    private void assertInvalidNamingField(String json, String expectedField) {
        LoadResult result = AbberationzConfigLoader.parseAndValidate(json);
        assertFalse(result.valid(), () -> "Expected invalid JSON for field " + expectedField + ": " + json);
        assertFalse(result.config().enabled());
        assertEquals(Set.of(), result.config().permissionsFor(TADO_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(GHOSTY_UUID));
        assertEquals(Set.of(), result.config().permissionsFor(BAAASHI_UUID));
        assertTrue(
            result.errors().stream().anyMatch(err -> err.contains(expectedField)),
            () -> "Expected error mentioning '" + expectedField + "', got: " + result.errors()
        );
    }
}
