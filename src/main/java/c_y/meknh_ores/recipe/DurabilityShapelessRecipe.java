package c_y.meknh_ores.recipe;

import c_y.meknh_ores.recipe.auto.AutoRecipe;
import c_y.meknh_ores.recipe.auto.TagSpec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.List;

/**
 * A shapeless crafting recipe that keeps damageable ingredients in the crafting grid and
 * returns them with one point of durability consumed instead of consuming the whole item.
 *
 * <p>Vanilla {@link ShapelessRecipe} always consumes every ingredient.  This subclass only
 * changes {@link #getRemainingItems(CraftingInput)}; matching, result and ingredient layout are
 * inherited unchanged, so JEI and the vanilla recipe book still see a normal shapeless recipe.</p>
 *
 * <p>The same JSON type also accepts {@code "auto": true} tag templates (see
 * {@code c_y.meknh_ores.recipe.auto.AutoRecipe}): the serializer then returns a template instead of
 * this class, and {@code AutoRecipeLoader} expands it into concrete recipes of this type.</p>
 */
public final class DurabilityShapelessRecipe extends ShapelessRecipe {

    private final ItemStack result;

    public DurabilityShapelessRecipe(String group, CraftingBookCategory category, ItemStack result,
                                     List<Ingredient> ingredients) {
        this(group, category, result,
                NonNullList.of(Ingredient.EMPTY, ingredients.toArray(Ingredient[]::new)));
    }

    private DurabilityShapelessRecipe(String group, CraftingBookCategory category, ItemStack result,
                                      NonNullList<Ingredient> ingredients) {
        super(group, category, result, ingredients);
        this.result = result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return RecipeRegistration.DURABILITY_SHAPELESS.get();
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return this.result;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty() || !stack.isDamageableItem()) {
                continue;
            }

            ItemStack damaged = stack.copyWithCount(1);
            int newDamage = damaged.getDamageValue() + 1;
            if (newDamage > damaged.getMaxDamage()) {
                // The tool would break on this use: consume it as usual.
                continue;
            }
            damaged.setDamageValue(newDamage);
            remaining.set(i, damaged);
        }
        return remaining;
    }

    /**
     * Parses normal shapeless recipes plus {@code "auto": true} tag templates.
     */
    public static final class Serializer implements RecipeSerializer<Recipe<CraftingInput>> {

        private static final MapCodec<DurabilityShapelessRecipe> NORMAL_RECIPE = RecordCodecBuilder.mapCodec(instance ->
                instance.group(
                        Codec.STRING.optionalFieldOf("group", "").forGetter(ShapelessRecipe::getGroup),
                        CraftingBookCategory.CODEC.fieldOf("category")
                                .orElse(CraftingBookCategory.MISC)
                                .forGetter(ShapelessRecipe::category),
                        ItemStack.STRICT_CODEC.fieldOf("result")
                                .forGetter(recipe -> recipe.result),
                        Ingredient.CODEC_NONEMPTY.listOf().fieldOf("ingredients")
                                .forGetter(ShapelessRecipe::getIngredients)
                ).apply(instance, DurabilityShapelessRecipe::new));

        private static final MapCodec<AutoRecipe> AUTO_RECIPE = RecordCodecBuilder.mapCodec(instance ->
                instance.group(
                        Codec.STRING.optionalFieldOf("group", "").forGetter(AutoRecipe::group),
                        CraftingBookCategory.CODEC.optionalFieldOf("category", CraftingBookCategory.MISC)
                                .forGetter(AutoRecipe::category),
                        AutoRecipe.TAG_CODEC.fieldOf("material").forGetter(AutoRecipe::material),
                        TagSpec.CODEC.listOf().fieldOf("ingredients")
                                .forGetter(recipe -> ((AutoRecipe.Shapeless)recipe.kind()).ingredients()),
                        AutoRecipe.TAG_CODEC.fieldOf("result").forGetter(AutoRecipe::result),
                        Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(AutoRecipe::resultCount),
                        AutoRecipe.FILTER_CODEC.listOf().optionalFieldOf("blacklist", List.of())
                                .forGetter(AutoRecipe::blacklist)
                ).apply(instance, (group, category, material, ingredients, result, count, blacklist) ->
                        new AutoRecipe(category, group, material, new AutoRecipe.Shapeless(ingredients), result, count,
                                blacklist)));

        private static final MapCodec<Recipe<CraftingInput>> NORMAL =
                NORMAL_RECIPE.xmap(recipe -> (Recipe<CraftingInput>)recipe, recipe -> (DurabilityShapelessRecipe)recipe);
        private static final MapCodec<Recipe<CraftingInput>> AUTO =
                AUTO_RECIPE.xmap(recipe -> (Recipe<CraftingInput>)recipe, recipe -> (AutoRecipe)recipe);

        /** {@code "auto": true} selects the tag template branch, everything else is a normal recipe. */
        private static final MapCodec<Recipe<CraftingInput>> CODEC = new MapCodec<>() {
            @Override
            public <T> Stream<T> keys(DynamicOps<T> ops) {
                return Stream.concat(NORMAL.keys(ops), AUTO.keys(ops)).distinct();
            }

            @Override
            public <T> DataResult<Recipe<CraftingInput>> decode(DynamicOps<T> ops, MapLike<T> input) {
                T auto = input.get("auto");
                if (auto != null && ops.getBooleanValue(auto).result().orElse(false)) {
                    return AUTO.decode(ops, input);
                }
                return NORMAL.decode(ops, input);
            }

            @Override
            public <T> RecordBuilder<T> encode(Recipe<CraftingInput> recipe, DynamicOps<T> ops,
                                               RecordBuilder<T> prefix) {
                return recipe instanceof AutoRecipe ? AUTO.encode(recipe, ops, prefix) : NORMAL.encode(recipe, ops, prefix);
            }
        };

        private static final StreamCodec<RegistryFriendlyByteBuf, Recipe<CraftingInput>> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public Recipe<CraftingInput> decode(RegistryFriendlyByteBuf buffer) {
                        if (buffer.readBoolean()) {
                            return readAuto(buffer);
                        }
                        String group = buffer.readUtf();
                        CraftingBookCategory category = buffer.readEnum(CraftingBookCategory.class);
                        int size = buffer.readVarInt();
                        NonNullList<Ingredient> ingredients = NonNullList.withSize(size, Ingredient.EMPTY);
                        ingredients.replaceAll(ignored -> Ingredient.CONTENTS_STREAM_CODEC.decode(buffer));
                        ItemStack result = ItemStack.STREAM_CODEC.decode(buffer);
                        return new DurabilityShapelessRecipe(group, category, result, ingredients);
                    }

                    @Override
                    public void encode(RegistryFriendlyByteBuf buffer, Recipe<CraftingInput> recipe) {
                        if (recipe instanceof AutoRecipe auto) {
                            buffer.writeBoolean(true);
                            writeAuto(buffer, auto);
                            return;
                        }
                        DurabilityShapelessRecipe shapeless = (DurabilityShapelessRecipe)recipe;
                        buffer.writeBoolean(false);
                        buffer.writeUtf(shapeless.getGroup());
                        buffer.writeEnum(shapeless.category());
                        buffer.writeVarInt(shapeless.getIngredients().size());
                        for (Ingredient ingredient : shapeless.getIngredients()) {
                            Ingredient.CONTENTS_STREAM_CODEC.encode(buffer, ingredient);
                        }
                        ItemStack.STREAM_CODEC.encode(buffer, shapeless.result);
                    }
                };

        @Override
        public MapCodec<Recipe<CraftingInput>> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, Recipe<CraftingInput>> streamCodec() {
            return STREAM_CODEC;
        }

        /**
         * Templates normally never reach a client, but a decodable stream keeps the type safe.
         */
        private static void writeAuto(RegistryFriendlyByteBuf buffer, AutoRecipe auto) {
            buffer.writeUtf(auto.group());
            buffer.writeEnum(auto.category());
            buffer.writeUtf(auto.material().location().toString());
            List<TagSpec> ingredients = ((AutoRecipe.Shapeless)auto.kind()).ingredients();
            buffer.writeVarInt(ingredients.size());
            for (TagSpec ingredient : ingredients) {
                buffer.writeUtf(ingredient.tag());
            }
            buffer.writeUtf(auto.result().location().toString());
            buffer.writeVarInt(auto.resultCount());
            buffer.writeVarInt(auto.blacklist().size());
            for (var id : auto.blacklist()) {
                buffer.writeUtf(id.toString());
            }
        }

        private static AutoRecipe readAuto(RegistryFriendlyByteBuf buffer) {
            String group = buffer.readUtf();
            CraftingBookCategory category = buffer.readEnum(CraftingBookCategory.class);
            TagSpec material = new TagSpec(buffer.readUtf());
            int size = buffer.readVarInt();
            List<TagSpec> ingredients = new java.util.ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                ingredients.add(new TagSpec(buffer.readUtf()));
            }
            TagSpec result = new TagSpec(buffer.readUtf());
            int count = buffer.readVarInt();
            int blacklistSize = buffer.readVarInt();
            List<net.minecraft.resources.ResourceLocation> blacklist = new java.util.ArrayList<>(blacklistSize);
            for (int i = 0; i < blacklistSize; i++) {
                blacklist.add(net.minecraft.resources.ResourceLocation.parse(buffer.readUtf()));
            }
            return new AutoRecipe(category, group, material.key(), new AutoRecipe.Shapeless(ingredients),
                    result.key(), count, blacklist);
        }
    }
}
