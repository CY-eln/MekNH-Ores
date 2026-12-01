package c_y.meknh_ores.recipe;

import c_y.meknh_ores.MekNHOres;
import c_y.meknh_ores.recipe.auto.AutoRecipe;
import c_y.meknh_ores.recipe.auto.ShapedTemplateSerializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Recipe types and serializers used by MekNH Ores. */
public final class RecipeRegistration {

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, MekNHOres.MODID);
    public static final DeferredRegister<RecipeType<?>> TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, MekNHOres.MODID);

    /** Shapeless crafting with tool durability, and the {@code "auto": true} shapeless templates. */
    public static final DeferredHolder<RecipeSerializer<?>, DurabilityShapelessRecipe.Serializer>
            DURABILITY_SHAPELESS = SERIALIZERS.register(
            "durability_shapeless", DurabilityShapelessRecipe.Serializer::new);

    /** Shaped crafting clone that additionally accepts {@code "auto": true} templates. */
    public static final DeferredHolder<RecipeSerializer<?>, ShapedTemplateSerializer>
            CRAFTING_SHAPED = SERIALIZERS.register(
            "crafting_shaped", ShapedTemplateSerializer::new);

    /** Type of the tag template recipes; templates never appear as normal crafting recipes. */
    public static final DeferredHolder<RecipeType<?>, RecipeType<AutoRecipe>> AUTO_TYPE =
            TYPES.register("auto", () -> new RecipeType<AutoRecipe>() {
                @Override
                public String toString() {
                    return MekNHOres.MODID + ":auto";
                }
            });

    private RecipeRegistration() {
    }

    public static void register(IEventBus modEventBus) {
        SERIALIZERS.register(modEventBus);
        TYPES.register(modEventBus);
    }
}
