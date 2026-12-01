package c_y.meknh_ores.recipe.auto;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

/**
 * Serializer for {@code meknh_ores:crafting_shaped}: a vanilla shaped recipe that also accepts
 * {@code "auto": true} tag templates (see {@link AutoRecipe}).
 *
 * <p>Shaped templates cannot use {@code minecraft:crafting_shaped} because that serializer cannot
 * be extended, so the mod registers its own type with the same field names. Normal (non-auto)
 * recipes of this type behave exactly like vanilla shaped recipes.</p>
 */
public final class ShapedTemplateSerializer implements RecipeSerializer<Recipe<CraftingInput>> {

    private static final MapCodec<Recipe<CraftingInput>> NORMAL = ShapedRecipe.Serializer.CODEC
            .xmap(recipe -> (Recipe<CraftingInput>)recipe, recipe -> (ShapedRecipe)recipe);

    private static final MapCodec<AutoRecipe> AUTO_RECIPE = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.optionalFieldOf("group", "").forGetter(AutoRecipe::group),
            CraftingBookCategory.CODEC.optionalFieldOf("category", CraftingBookCategory.MISC)
                    .forGetter(AutoRecipe::category),
            AutoRecipe.TAG_CODEC.fieldOf("material").forGetter(AutoRecipe::material),
            Codec.STRING.listOf().fieldOf("pattern").forGetter(recipe -> ((AutoRecipe.Shaped)recipe.kind()).pattern()),
            Codec.unboundedMap(Codec.STRING, TagSpec.CODEC).fieldOf("key").forGetter(recipe -> {
                Map<String, TagSpec> key = new LinkedHashMap<>();
                ((AutoRecipe.Shaped)recipe.kind()).key().forEach((symbol, spec) -> key.put(String.valueOf(symbol), spec));
                return key;
            }),
            AutoRecipe.TAG_CODEC.fieldOf("result").forGetter(AutoRecipe::result),
            Codec.intRange(1, 64).optionalFieldOf("count", 1).forGetter(AutoRecipe::resultCount),
            AutoRecipe.FILTER_CODEC.listOf().optionalFieldOf("blacklist", List.of())
                    .forGetter(AutoRecipe::blacklist)
    ).apply(instance, (group, category, material, pattern, key, result, count, blacklist) -> {
        Map<Character, TagSpec> parsed = new LinkedHashMap<>();
        key.forEach((symbol, spec) -> {
            if (symbol.length() != 1) {
                throw new IllegalArgumentException("Auto recipe: key symbol '" + symbol + "' must be one character");
            }
            parsed.put(symbol.charAt(0), spec);
        });
        return new AutoRecipe(category, group, material, new AutoRecipe.Shaped(pattern, parsed), result, count, blacklist);
    }));

    private static final MapCodec<Recipe<CraftingInput>> AUTO =
            AUTO_RECIPE.xmap(recipe -> (Recipe<CraftingInput>)recipe, recipe -> (AutoRecipe)recipe);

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
        public <T> RecordBuilder<T> encode(Recipe<CraftingInput> recipe, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            return recipe instanceof AutoRecipe ? AUTO.encode(recipe, ops, prefix) : NORMAL.encode(recipe, ops, prefix);
        }
    };

    /** Templates never reach clients in practice; the boolean keeps the stream decodable anyway. */
    private static final StreamCodec<RegistryFriendlyByteBuf, Recipe<CraftingInput>> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public Recipe<CraftingInput> decode(RegistryFriendlyByteBuf buffer) {
                    if (!buffer.readBoolean()) {
                        return RecipeSerializer.SHAPED_RECIPE.streamCodec().decode(buffer);
                    }
                    String group = buffer.readUtf();
                    CraftingBookCategory category = buffer.readEnum(CraftingBookCategory.class);
                    TagSpec material = new TagSpec(buffer.readUtf());
                    int patternSize = buffer.readVarInt();
                    List<String> pattern = new java.util.ArrayList<>(patternSize);
                    for (int i = 0; i < patternSize; i++) {
                        pattern.add(buffer.readUtf());
                    }
                    int keySize = buffer.readVarInt();
                    Map<Character, TagSpec> key = new LinkedHashMap<>();
                    for (int i = 0; i < keySize; i++) {
                        char symbol = buffer.readChar();
                        key.put(symbol, new TagSpec(buffer.readUtf()));
                    }
                    TagSpec result = new TagSpec(buffer.readUtf());
                    int count = buffer.readVarInt();
                    int blacklistSize = buffer.readVarInt();
                    List<net.minecraft.resources.ResourceLocation> blacklist =
                            new java.util.ArrayList<>(blacklistSize);
                    for (int i = 0; i < blacklistSize; i++) {
                        blacklist.add(net.minecraft.resources.ResourceLocation.parse(buffer.readUtf()));
                    }
                    return new AutoRecipe(category, group, material.key(), new AutoRecipe.Shaped(pattern, key),
                            result.key(), count, blacklist);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, Recipe<CraftingInput> recipe) {
                    if (!(recipe instanceof AutoRecipe auto)) {
                        buffer.writeBoolean(false);
                        RecipeSerializer.SHAPED_RECIPE.streamCodec().encode(buffer, (ShapedRecipe)recipe);
                        return;
                    }
                    buffer.writeBoolean(true);
                    AutoRecipe.Shaped shaped = (AutoRecipe.Shaped)auto.kind();
                    buffer.writeUtf(auto.group());
                    buffer.writeEnum(auto.category());
                    buffer.writeUtf(auto.material().location().toString());
                    buffer.writeVarInt(shaped.pattern().size());
                    for (String line : shaped.pattern()) {
                        buffer.writeUtf(line);
                    }
                    buffer.writeVarInt(shaped.key().size());
                    shaped.key().forEach((symbol, spec) -> {
                        buffer.writeChar(symbol);
                        buffer.writeUtf(spec.tag());
                    });
                    buffer.writeUtf(auto.result().location().toString());
                    buffer.writeVarInt(auto.resultCount());
                    buffer.writeVarInt(auto.blacklist().size());
                    for (net.minecraft.resources.ResourceLocation id : auto.blacklist()) {
                        buffer.writeUtf(id.toString());
                    }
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
}
