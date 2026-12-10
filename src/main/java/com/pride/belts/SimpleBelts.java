package com.pride.belts;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.event.world.GetCollisionBoxesEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.registry.GameRegistry;

/**
 * Simple Conveyor Belts Legacy - unofficial 1.12.2 port of Simple Conveyor Belts by Rearth
 * (https://github.com/Rearth/SimpleBelts, CC BY 4.0). Modified/ported; see NOTICE.md.
 */
@Mod(modid = SimpleBelts.MODID, name = "Simple Conveyor Belts Legacy", version = "0.1.0", acceptedMinecraftVersions = "[1.12.2]")
@Mod.EventBusSubscriber(modid = SimpleBelts.MODID)
public class SimpleBelts {
    public static final String MODID = "belts";

    public static Block CHUTE, SUPPORT;
    public static Item CHUTE_ITEM, SUPPORT_ITEM, BELT, IMPROVED_BELT;

    public static final CreativeTabs TAB = new CreativeTabs("belts.items") {
        @Override
        public ItemStack getTabIconItem() {
            return new ItemStack(BELT);
        }
    };

    @SubscribeEvent
    public static void registerBlocks(RegistryEvent.Register<Block> e) {
        CHUTE = new BlockChute().setRegistryName(MODID, "chute").setUnlocalizedName(MODID + ".chute").setCreativeTab(TAB);
        SUPPORT = new BlockSupport().setRegistryName(MODID, "conveyor_support").setUnlocalizedName(MODID + ".conveyor_support").setCreativeTab(TAB);
        e.getRegistry().registerAll(CHUTE, SUPPORT);
        GameRegistry.registerTileEntity(TileChute.class, new ResourceLocation(MODID, "chute"));
    }

    @SubscribeEvent
    public static void registerItems(RegistryEvent.Register<Item> e) {
        // creative tab order = upstream registration order
        CHUTE_ITEM = item(new ItemTooltipBlock(CHUTE), "chute");
        SUPPORT_ITEM = item(new ItemTooltipBlock(SUPPORT), "conveyor_support");
        BELT = item(new ItemBelt(1), "belt");
        IMPROVED_BELT = item(new ItemBelt(2), "improved_belt");
        e.getRegistry().registerAll(CHUTE_ITEM, SUPPORT_ITEM, BELT, IMPROVED_BELT);
    }

    private static Item item(Item i, String name) {
        i.setRegistryName(MODID, name).setCreativeTab(TAB);
        if (!(i instanceof ItemBlock)) i.setUnlocalizedName(MODID + "." + name);
        return i;
    }

    @SubscribeEvent
    public static void onCollisionBoxes(GetCollisionBoxesEvent e) {
        if (e.getEntity() != null) BeltCollisionRegistry.addCollisionBoxes(e.getWorld(), e.getAabb(), e.getCollisionBoxesList());
    }

    @SubscribeEvent
    public static void onWorldTick(TickEvent.WorldTickEvent e) {
        if (e.phase == TickEvent.Phase.START && !e.world.isRemote) BeltCollisionRegistry.moveServerEntities(e.world);
    }
}
