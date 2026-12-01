package c_y.meknh_ores.recipe.auto;

import c_y.meknh_ores.recipe.RecipeRegistration;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Tag template recipe: {@code material} names the axis (for example {@code c:ingots}) and every
 * existing child tag such as {@code c:ingots/iron} produces one concrete crafting recipe.
 *
 * <p>It is written as a normal recipe with {@code "auto": true}, so the JSON reads like the recipe
 * it replaces. Shapeless templates use the {@code meknh_ores:durability_shapeless} type, shaped
 * ones use {@code meknh_ores:crafting_shaped}:</p>
 *
 * <pre>{@code
 * {
 *   "type": "meknh_ores:durability_shapeless",
 *   "auto": true,
 *   "category": "misc",
 *   "material": "c:ingots",
 *   "ingredients": [ { "tag": "c:tools/mortar" }, { "tag": "c:ingots" } ],
 *   "result": { "tag": "c:dusts", "count": 1 }
 * }
 * }</pre>
 *
 * <p>Ingredient tags that have child tags are material scoped ({@code c:ingots} becomes
 * {@code c:ingots/<material>}); fixed tags such as {@code c:tools/mortar} are left alone. The
 * result tag is resolved to one item per material, skipping materials without an item.
 * {@link AutoRecipeLoader} replaces templates with the expanded recipes while the data pack loads
 * (and on {@code /reload}); templates themselves never match a crafting grid.</p>
 */
public final class AutoRecipe implements Recipe<CraftingInput> {

    /** Shapeless template, written as {@code meknh_ores:durability_shapeless} + {@code "auto": true}. */
    public record Shapeless(List<TagSpec> ingredients) implements Kind {
    }

    /** Shaped template, written as {@code meknh_ores:crafting_shaped} + {@code "auto": true}. */
    public record Shaped(List<String> pattern, Map<Character, TagSpec> key) implements Kind {
    }

    public sealed interface Kind permits Shapeless, Shaped {
    }

    /** Converts between a tag id string and a {@link TagKey}. */
    public static final Codec<TagKey<Item>> TAG_CODEC =
            TagSpec.CODEC.xmap(TagSpec::key, tag -> new TagSpec(tag.location().toString()));

    /**
     * 黑名单条目：材料标签、物品 id 或物品标签（允许前导 {@code #}）。
     * 材料标签直接比较；物品 id / 物品标签会展开成物品集合，从材料物品里剔除。
     */
    public static final Codec<ResourceLocation> FILTER_CODEC = Codec.STRING.xmap(
            AutoRecipe::parseFilterId,
            ResourceLocation::toString
    );

    private final CraftingBookCategory category;
    private final String group;
    private final TagKey<Item> material;
    private final Kind kind;
    private final TagKey<Item> result;
    private final int resultCount;
    private final List<ResourceLocation> blacklist;

    public AutoRecipe(CraftingBookCategory category, String group, TagKey<Item> material, Kind kind,
                      TagKey<Item> result, int resultCount) {
        this(category, group, material, kind, result, resultCount, List.of());
    }

    public AutoRecipe(CraftingBookCategory category, String group, TagKey<Item> material, Kind kind,
                      TagKey<Item> result, int resultCount, List<ResourceLocation> blacklist) {
        this.category = category == null ? CraftingBookCategory.MISC : category;
        this.group = group == null ? "" : group;
        if (material == null || result == null) {
            throw new IllegalArgumentException("Auto recipe: 'material' and 'result' tags are required");
        }
        this.material = material;
        this.kind = kind;
        this.result = result;
        this.resultCount = Math.max(1, resultCount);
        this.blacklist = blacklist == null ? List.of() : List.copyOf(blacklist);
    }

    private static ResourceLocation parseFilterId(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1).trim();
        }
        ResourceLocation parsed = ResourceLocation.tryParse(trimmed);
        if (parsed == null) {
            throw new IllegalArgumentException("Auto recipe: invalid blacklist id '" + value + "'");
        }
        return parsed;
    }

    public CraftingBookCategory category() {
        return this.category;
    }

    public String group() {
        return this.group;
    }

    public TagKey<Item> material() {
        return this.material;
    }

    public Kind kind() {
        return this.kind;
    }

    public TagKey<Item> result() {
        return this.result;
    }

    public int resultCount() {
        return this.resultCount;
    }

    public List<ResourceLocation> blacklist() {
        return this.blacklist;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return false;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return false;
    }

    @Override
    public ItemStack getResultItem(HolderLookup.Provider registries) {
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        return NonNullList.create();
    }

    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return this.kind instanceof Shaped
                ? RecipeRegistration.CRAFTING_SHAPED.get()
                : RecipeRegistration.DURABILITY_SHAPELESS.get();
    }

    @Override
    public RecipeType<?> getType() {
        return RecipeRegistration.AUTO_TYPE.get();
    }
}
