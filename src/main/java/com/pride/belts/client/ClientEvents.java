package com.pride.belts.client;

import com.pride.belts.SimpleBelts;
import com.pride.belts.TileChute;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

@Mod.EventBusSubscriber(modid = SimpleBelts.MODID, value = Side.CLIENT)
public final class ClientEvents {

    private ClientEvents() {
    }

    @SubscribeEvent
    public static void registerModels(ModelRegistryEvent e) {
        for (Item i : new Item[]{SimpleBelts.CHUTE_ITEM, SimpleBelts.SUPPORT_ITEM, SimpleBelts.BELT, SimpleBelts.IMPROVED_BELT})
            ModelLoader.setCustomModelResourceLocation(i, 0, new ModelResourceLocation(i.getRegistryName(), "inventory"));
        ClientRegistry.bindTileEntitySpecialRenderer(TileChute.class, new ChuteBeltRenderer());
    }

    @SubscribeEvent
    public static void stitch(TextureStitchEvent.Pre e) {
        // belt frames are separate sprites, the renderer picks the frame itself (upstream does the same)
        for (ResourceLocation r : ChuteBeltRenderer.BELT_FRAMES) e.getMap().registerSprite(r);
        for (ResourceLocation r : ChuteBeltRenderer.IMPROVED_FRAMES) e.getMap().registerSprite(r);
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.phase == TickEvent.Phase.START && mc.world != null && mc.player != null && !mc.isGamePaused())
            com.pride.belts.BeltCollisionRegistry.moveLocalPlayer(mc.world, mc.player);
    }

    @SubscribeEvent
    public static void renderLast(RenderWorldLastEvent e) {
        BeltOutlineRenderer.render(e.getPartialTicks());
    }
}
