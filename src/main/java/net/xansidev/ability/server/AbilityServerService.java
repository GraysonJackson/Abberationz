package net.xansidev.ability.server;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.xansidev.Abberationz;
import net.xansidev.ability.AbilityAction;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.AbilityProtocol;
import net.xansidev.ability.AbilityResultCode;
import net.xansidev.ability.compulsion.PlayerCompulsionManager;
import net.xansidev.ability.compulsion.PlayerCompulsionPayload;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.config.AbberationzConfig.RoleBindings;
import net.xansidev.ability.config.AbberationzConfigLoader;
import net.xansidev.ability.config.ConfigHolder;
import net.xansidev.ability.fire.BaaashiFireService;
import net.xansidev.ability.mermaid.MermaidPlayerState;
import net.xansidev.ability.mermaid.MermaidServerService;
import net.xansidev.ability.net.AbilityResultPayload;
import net.xansidev.ability.net.CapabilitySnapshotPayload;
import net.xansidev.ability.net.PerformAbilityPayload;
import net.xansidev.ability.net.SelectTargetPayload;
import net.xansidev.ability.orders.GhostyOrderManager;
import net.xansidev.ability.orders.OrderTargeting;
import net.xansidev.ability.server.AbilityRequestValidator.ValidationResult;
import net.xansidev.ability.server.AbilityValidationContext.TargetSnapshot;
import net.xansidev.ability.shriek.ShriekService;

public final class AbilityServerService {
    private static final ConfigHolder CONFIG = new ConfigHolder();
    private static final AbilitySessionState SESSION = new AbilitySessionState();
    private static boolean initialized;

    private AbilityServerService() {
    }

    public static ConfigHolder configHolder() {
        return CONFIG;
    }

    public static AbilitySessionState sessionState() {
        return SESSION;
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            CONFIG.loadInitial(configPath(), Abberationz.LOGGER::info, Abberationz.LOGGER::warn);
            SESSION.clearAll();

            AbberationzConfig config = CONFIG.get();
            RoleBindings roles = config.roles();
            Abberationz.LOGGER.info(
                    "Abberationz Phase 1 config summary: protocol={}, configValid={}, roles(tado={}, ghosty={}, baaashi={})",
                    AbilityProtocol.PROTOCOL_VERSION,
                    config.enabled(),
                    roles.tado().size(),
                    roles.ghosty().size(),
                    roles.baaashi().size()
            );
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> SESSION.clearAll());
        ServerTickEvents.END_SERVER_TICK.register(AbilityServerService::pruneSelections);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            sendCapabilitySnapshot(player);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                SESSION.clearPlayerOnDisconnect(handler.getPlayer().getUuid()));

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                SESSION.clearTransient(newPlayer.getUuid()));

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                SESSION.clearTransient(player.getUuid()));

        ServerPlayNetworking.registerGlobalReceiver(SelectTargetPayload.ID, (payload, context) -> {
            MinecraftServer server = context.server();
            UUID casterUuid = context.player().getUuid();
            server.execute(() -> handleSelectTarget(server, casterUuid, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(PerformAbilityPayload.ID, (payload, context) -> {
            MinecraftServer server = context.server();
            UUID casterUuid = context.player().getUuid();
            server.execute(() -> handlePerformAbility(server, casterUuid, payload));
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("abberationz")
                        .requires(source -> source.hasPermissionLevel(2))
                        .then(RoleCommands.create())
                        .then(CommandManager.literal("status")
                                .executes(ctx -> executeStatus(ctx.getSource(), ctx.getSource().getPlayer()))
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .executes(ctx -> executeStatus(
                                                ctx.getSource(),
                                                EntityArgumentType.getPlayer(ctx, "player")))))
                        .then(CommandManager.literal("release")
                                .then(CommandManager.argument("player", EntityArgumentType.player())
                                        .executes(ctx -> executeRelease(
                                                ctx.getSource(),
                                                EntityArgumentType.getPlayer(ctx, "player")))))));
    }

    static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(AbberationzConfigLoader.DEFAULT_FILE_NAME);
    }

    static void refreshRolePermissions(ServerPlayerEntity player, Set<AbilityPermission> previous) {
        Set<AbilityPermission> current = CONFIG.get().permissionsFor(player.getUuid());
        if (previous.contains(AbilityPermission.GHOSTY_ORDERS) && !current.contains(AbilityPermission.GHOSTY_ORDERS)) {
            SESSION.clearSelection(player.getUuid());
            GhostyOrderManager.releaseForCaster(player);
        }
        if (previous.contains(AbilityPermission.BAAASHI_FIRE) && !current.contains(AbilityPermission.BAAASHI_FIRE)) {
            BaaashiFireService.discardForCaster(player);
        }
        if (previous.contains(AbilityPermission.MERMAID) != current.contains(AbilityPermission.MERMAID)) {
            MermaidServerService.refreshRole(player);
        }
        sendCapabilitySnapshot(player);
    }

    private static void sendCapabilitySnapshot(ServerPlayerEntity player) {
        AbberationzConfig config = CONFIG.get();
        Set<AbilityPermission> permissions = config.permissionsFor(player.getUuid());
        String playerName = player.getGameProfile().getName();

        if (!ServerPlayNetworking.canSend(player, CapabilitySnapshotPayload.ID)) {
            Abberationz.LOGGER.info(
                    "Abberationz Phase 1 capabilities skipped for {}: client lacks abberationz ability channel",
                    playerName
            );
            return;
        }

        CapabilitySnapshotPayload snapshot = new CapabilitySnapshotPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                AbilityPermission.toMask(permissions),
                config.enabled(),
                config.orders().cooldownTicks(),
                config.shriek().cooldownTicks(),
                config.fireball().cooldownTicks(),
                config.ignitionBurst().cooldownTicks(),
                config.orders().rangeBlocks()
        );
        ServerPlayNetworking.send(player, snapshot);
        Abberationz.LOGGER.info(
                "Abberationz Phase 1 capabilities sent to {}: protocol={}, configValid={}, permissions=[{}]",
                playerName,
                AbilityProtocol.PROTOCOL_VERSION,
                config.enabled(),
                formatPermissions(permissions)
        );
    }

    private static void handleSelectTarget(
            MinecraftServer server,
            UUID casterUuid,
            SelectTargetPayload payload
    ) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(casterUuid);
        if (player == null) {
            return;
        }

        AbberationzConfig config = CONFIG.get();
        if (payload.protocolVersion() != AbilityProtocol.PROTOCOL_VERSION || !config.enabled()) {
            return;
        }
        if (!config.permissionsFor(casterUuid).contains(AbilityPermission.GHOSTY_ORDERS)) {
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        SESSION.clearSelection(casterUuid);
        if (payload.entityId() == AbilityProtocol.NO_ENTITY_ID) {
            return;
        }

        double maxRange = config.orders().rangeBlocks();
        LivingEntity living = OrderTargeting.findFirst(player, maxRange);
        if (living == null || living.getId() != payload.entityId()
                || !living.getUuid().equals(payload.targetUuid())
                || !hasClearLineOfSight(player, living)) {
            player.sendMessage(Text.translatable(AbilityResultCode.RESELECT_TARGET.translationKey()), true);
            return;
        }

        SESSION.setSelection(
                casterUuid,
                living.getId(),
                living.getUuid(),
                server.getTicks(),
                AbilityProtocol.SELECTION_TTL_TICKS
        );
    }

    private static void pruneSelections(MinecraftServer server) {
        double range = CONFIG.get().orders().rangeBlocks();
        for (ServerPlayerEntity caster : server.getPlayerManager().getPlayerList()) {
            SESSION.getSelection(caster.getUuid(), server.getTicks()).ifPresent(selection -> {
                Entity target = caster.getServerWorld().getEntityById(selection.entityId());
                if (!caster.isAlive() || caster.isSpectator()
                        || !OrderTargeting.isAvailable(caster, target, range)
                        || !target.getUuid().equals(selection.uuid())) {
                    SESSION.clearSelection(caster.getUuid());
                }
            });
        }
    }

    private static void handlePerformAbility(
            MinecraftServer server,
            UUID casterUuid,
            PerformAbilityPayload payload
    ) {
        ServerPlayerEntity player = server.getPlayerManager().getPlayer(casterUuid);
        if (player == null) {
            return;
        }

        AbberationzConfig config = CONFIG.get();
        boolean configValid = config.enabled();
        long serverTick = server.getTicks();
        Set<AbilityPermission> casterPermissions = config.permissionsFor(casterUuid);
        String casterWorldId = player.getServerWorld().getRegistryKey().getValue().toString();
        TargetSnapshot targetSnapshot = buildTargetSnapshot(server, player, casterUuid, payload);

        AbilityValidationContext ctx = new AbilityValidationContext(
                payload.protocolVersion(),
                configValid,
                payload.actionWireId(),
                casterPermissions,
                player.isAlive(),
                player.isSpectator(),
                casterWorldId,
                serverTick,
                payload.requestId(),
                targetSnapshot,
                config.orders().rangeBlocks()
        );

        ValidationResult result = AbilityRequestValidator.validate(ctx, SESSION, casterUuid);
        if (!result.accepted()) {
            sendResult(
                    player,
                    payload.actionWireId(),
                    result.code(),
                    payload.requestId(),
                    clampToInt(result.remainingCooldownTicks())
            );
            return;
        }

        AbilityAction action = result.action();
        if (action.requiresTarget() && !OrderTargeting.isStillAimedAt(
                player, player.getServerWorld().getEntityById(payload.targetEntityId()), config.orders().rangeBlocks())) {
            SESSION.clearSelection(casterUuid);
            sendResult(player, payload.actionWireId(), AbilityResultCode.RESELECT_TARGET, payload.requestId(), 0);
            return;
        }
        AbilityResultCode code = switch (action) {
            case ORDER_RELEASE -> GhostyOrderManager.releaseForCaster(player);
            case ORDER_MOVE_AWAY, ORDER_FOLLOW_ME, ORDER_PROTECT_ME, ORDER_ATTACK ->
                    GhostyOrderManager.validateAndInstallOrder(
                            player, action, player.getServerWorld().getEntityById(payload.targetEntityId()), config, serverTick);
            case GHOSTY_SHRIEK -> ShriekService.performShriek(player, config, serverTick);
            case BAAASHI_FIREBALL -> BaaashiFireService.performFireball(player, config);
            case BAAASHI_IGNITION_BURST -> BaaashiFireService.performIgnitionBurst(player, config);
        };

        int cooldown = 0;
        if (code.accepted()) {
            cooldown = config.cooldownTicksFor(action);
            SESSION.startCooldown(casterUuid, action, serverTick, cooldown);
        }
        if (code.accepted() || action == AbilityAction.ORDER_RELEASE) {
            SESSION.recordRequest(casterUuid, payload.requestId());
            if (action.requiresTarget() || action == AbilityAction.ORDER_RELEASE) {
                SESSION.clearSelection(casterUuid);
            }
        }
        sendResult(player, payload.actionWireId(), code, payload.requestId(), cooldown);
    }

    private static TargetSnapshot buildTargetSnapshot(
            MinecraftServer server,
            ServerPlayerEntity caster,
            UUID casterUuid,
            PerformAbilityPayload payload
    ) {
        if (!payload.hasTarget() || payload.targetEntityId() == AbilityProtocol.NO_ENTITY_ID) {
            return null;
        }

        Entity target = caster.getServerWorld().getEntityById(payload.targetEntityId());
        if (target == null) {
            return null;
        }

        boolean clientCompatible = !(target instanceof ServerPlayerEntity targetPlayer)
                || (ServerPlayNetworking.canSend(targetPlayer, PlayerCompulsionPayload.ID)
                    && ServerPlayNetworking.canSend(targetPlayer, CapabilitySnapshotPayload.ID));
        boolean allowedByPolicy = isAllowedByPolicy(server, payload.actionWireId(), target);

        return new TargetSnapshot(
                payload.targetUuid(),
                target.getUuid(),
                target.getId(),
                true,
                target instanceof LivingEntity,
                target.isAlive(),
                target.isSpectator(),
                target.getWorld().getRegistryKey().getValue().toString(),
                caster.squaredDistanceTo(target),
                target.getUuid().equals(casterUuid),
                allowedByPolicy,
                hasClearLineOfSight(caster, target),
                clientCompatible
        );
    }

    private static boolean hasClearLineOfSight(ServerPlayerEntity caster, Entity target) {
        if (!caster.canSee(target)) {
            return false;
        }
        Vec3d eyePos = caster.getEyePos();
        Vec3d targetCenter = target.getBoundingBox().getCenter();
        BlockHitResult hit = caster.getServerWorld().raycast(new RaycastContext(
                eyePos,
                targetCenter,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                caster
        ));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static boolean isAllowedByPolicy(MinecraftServer server, int actionWireId, Entity target) {
        if (target instanceof PlayerEntity) {
            Optional<AbilityAction> action = AbilityAction.fromWireId(actionWireId);
            if (action.isPresent() && action.get() == AbilityAction.ORDER_ATTACK) {
                return server.isPvpEnabled();
            }
        }
        return true;
    }

    private static void sendResult(
            ServerPlayerEntity player,
            int actionWireId,
            AbilityResultCode code,
            int requestId,
            int cooldownRemainingTicks
    ) {
        if (!ServerPlayNetworking.canSend(player, AbilityResultPayload.ID)) {
            return;
        }
        ServerPlayNetworking.send(player, new AbilityResultPayload(
                AbilityProtocol.PROTOCOL_VERSION,
                actionWireId,
                code.wireId(),
                requestId,
                code.accepted(),
                cooldownRemainingTicks
        ));
    }

    private static int executeStatus(ServerCommandSource source, ServerPlayerEntity target) {
        AbberationzConfig config = CONFIG.get();
        RoleBindings roles = config.roles();
        String configStatus = config.enabled() ? "valid" : "disabled (new powers unavailable)";
        StringBuilder message = new StringBuilder();
        message.append("Abberationz status: protocol=").append(AbilityProtocol.PROTOCOL_VERSION)
                .append(", config=").append(configStatus)
                .append(", roles(tado=").append(roles.tado().size())
                .append(", ghosty=").append(roles.ghosty().size())
                .append(", baaashi=").append(roles.baaashi().size())
                .append(")");
        if (target != null) {
            Set<AbilityPermission> permissions = config.permissionsFor(target.getUuid());
            MermaidPlayerState mermaidState = MermaidServerService.stateFor(target.getUuid());
            String tail = mermaidState.style().tail().isEmpty() ? "default" : mermaidState.style().tail();
            message.append(", player=").append(target.getGameProfile().getName())
                    .append(", permissions=").append(formatPermissions(permissions))
                    .append(", mermaid(entitled=").append(mermaidState.entitled())
                    .append(", active=").append(mermaidState.wet())
                    .append(", dryTicks=").append(mermaidState.dryTicksRemaining())
                    .append(", rain=").append(config.mermaid().allowRainActivation())
                    .append(", waterSpeedBoost=").append(config.mermaid().waterSpeedBoost())
                    .append(", tail=").append(tail)
                    .append(", model=").append(mermaidState.style().model())
                    .append(", tailColor=").append(mermaidState.style().tailColor())
                    .append(", gradient=").append(mermaidState.style().hasGradient())
                    .append(", gradientColor=").append(mermaidState.style().gradientColor())
                    .append(", custom=").append(MermaidServerService.hasCustomPreference(target.getUuid()))
                    .append(", permanent=").append(mermaidState.style().permanent())
                    .append(")")
                    .append(", order(")
                    .append(GhostyOrderManager.statusSummary(target.getUuid(), source.getServer().getTicks()))
                    .append(")")
                    .append(", compulsion(")
                    .append(PlayerCompulsionManager.statusSummary(target.getUuid()))
                    .append(")");
        } else {
            message.append(", mermaid(rain=").append(config.mermaid().allowRainActivation())
                    .append(", waterSpeedBoost=").append(config.mermaid().waterSpeedBoost())
                    .append(", dryOutTicks=").append(config.mermaid().dryOutTicks())
                    .append(", styles=").append(config.mermaid().styles().size())
                    .append(")")
                    .append(", orders(active=").append(GhostyOrderManager.activeOrderCount())
                    .append(")");
        }
        String text = message.toString();
        source.sendFeedback(() -> Text.literal(text), false);
        return 1;
    }

    private static int executeRelease(ServerCommandSource source, ServerPlayerEntity target) {
        int cleared = GhostyOrderManager.forceReleasePlayer(target);
        String text = "Abberationz released " + target.getGameProfile().getName()
                + " (" + cleared + " order(s) cleared)";
        source.sendFeedback(() -> Text.literal(text), true);
        return cleared > 0 ? cleared : 1;
    }

    private static String formatPermissions(Set<AbilityPermission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return "none";
        }
        return permissions.stream()
                .map(AbilityPermission::id)
                .collect(Collectors.joining(", "));
    }

    private static int clampToInt(long value) {
        if (value <= 0L) {
            return 0;
        }
        return value > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) value;
    }
}
