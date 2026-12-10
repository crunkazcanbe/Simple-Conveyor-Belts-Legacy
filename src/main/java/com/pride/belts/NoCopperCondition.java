package com.pride.belts;

import com.google.gson.JsonObject;
import net.minecraftforge.common.crafting.IConditionFactory;
import net.minecraftforge.common.crafting.JsonContext;
import net.minecraftforge.oredict.OreDictionary;

import java.util.function.BooleanSupplier;

/** Recipe condition "belts:no_copper": iron fallback recipes only when no mod adds ingotCopper. */
public class NoCopperCondition implements IConditionFactory {
    @Override
    public BooleanSupplier parse(JsonContext context, JsonObject json) {
        return () -> OreDictionary.getOres("ingotCopper").isEmpty();
    }
}
