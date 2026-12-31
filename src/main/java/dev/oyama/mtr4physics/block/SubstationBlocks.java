package dev.oyama.mtr4physics.block;

import dev.oyama.mtr4physics.MTR4Physics;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.MapColor;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/** Registry for placeable electrical infrastructure blocks. */
public final class SubstationBlocks {
    public static final Block SUBSTATION = Registry.register(Registries.BLOCK,
            new Identifier(MTR4Physics.MOD_ID, "substation"),
            new SubstationBlock(AbstractBlock.Settings.create().mapColor(MapColor.GRAY).strength(3.5F).requiresTool()));
    public static final Item SUBSTATION_ITEM = Registry.register(Registries.ITEM,
            new Identifier(MTR4Physics.MOD_ID, "substation"),
            new BlockItem(SUBSTATION, new Item.Settings()));

    private SubstationBlocks() {}

    public static void register() {
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(entries -> entries.add(SUBSTATION_ITEM));
    }
}
