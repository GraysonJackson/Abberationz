package net.xansidev;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.CakeBlock;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.xansidev.ability.fire.BaaashiFireEntities;
import net.xansidev.ability.fire.BaaashiFireService;
import net.xansidev.ability.mermaid.MermaidServerService;
import net.xansidev.ability.net.AbilityPayloads;
import net.xansidev.ability.orders.GhostyOrderManager;
import net.xansidev.ability.poe.PoeDoubleJumpService;
import net.xansidev.ability.server.AbilityServerService;
import net.xansidev.network.CharmActionPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// I am not a professional, I am a systems engineer. pls don't bully my videogame code lol

public class Abberationz implements ModInitializer {
    public static final String MOD_ID = "abberationz";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        // fairy wings item
        ModItems.init();

        // block eating non raw food items in le hand
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);

            if (RawEaterHelper.isRawEater(player)
                    && stack.contains(DataComponentTypes.FOOD)
                    && !stack.isIn(ModItemTags.ALLOWED_RAW_FOODS)) {
                return TypedActionResult.fail(stack);
            }

            return TypedActionResult.pass(stack);
        });

        // block eating placed cake blocks, since ion think zombies eat cake :oof:
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (RawEaterHelper.isRawEater(player)
                    && world.getBlockState(hitResult.getBlockPos()).getBlock() instanceof CakeBlock) {
                return ActionResult.FAIL;
            }

            return ActionResult.PASS;
        });

        AbilityPayloads.register();
        AbilityServerService.init();
        MermaidServerService.init();
        GhostyOrderManager.init();
        PoeDoubleJumpService.init();
        BaaashiFireEntities.init();
        BaaashiFireService.init();

        // Haunts' animal charm thingy (pain in the ass btw lol) the client sends (animal id, which button), the server does the work because its convenient
        PayloadTypeRegistry.playC2S().register(CharmActionPayload.ID, CharmActionPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(CharmActionPayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            if (!HauntsHelper.isHaunts(player)) return;                       // only Haunts
            Entity e = player.getServerWorld().getEntityById(payload.entityId());
            if (!(e instanceof AnimalEntity animal)) return;                  // only animals
            if (player.squaredDistanceTo(animal) > 64 * 64) return;

            HauntsCharmManager.Action[] actions = HauntsCharmManager.Action.values();
            if (payload.action() < 0 || payload.action() >= actions.length) return;

            HauntsCharmManager.start(player, animal, actions[payload.action()], context.server().getTicks());
            player.addExhaustion(3.0f); // costs some hunger (4.0 = one hunger point)
        });

        ServerTickEvents.END_SERVER_TICK.register(HauntsCharmManager::tick);

        LOGGER.info("Abberationz initialized!");
    }

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }
}