package c_y.meknh_ores.recipe.auto;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * A single tag reference inside an auto recipe template.
 *
 * <p>Both {@code "c:ingots"} and {@code {"tag": "c:ingots"}} are accepted, with or without a
 * leading {@code #}, so the same codec works for the {@code ingredients} array and for the
 * {@code key} map of shaped templates.</p>
 */
public record TagSpec(String tag) {

    private static final Codec<String> PLAIN = Codec.STRING;
    private static final Codec<String> OBJECT = RecordCodecBuilder.<String>mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("tag").forGetter(value -> value)
    ).apply(instance, value -> value)).codec();

    public static final Codec<TagSpec> CODEC = Codec.either(PLAIN, OBJECT)
            .xmap(either -> new TagSpec(either.map(value -> value, value -> value)),
                    spec -> Either.right(spec.tag()));

    public TagSpec {
        tag = normalize(tag);
    }

    public TagKey<Item> key() {
        return TagKey.create(Registries.ITEM, ResourceLocation.parse(this.tag));
    }

    private static String normalize(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty() || ResourceLocation.tryParse(trimmed) == null) {
            throw new IllegalArgumentException("Invalid tag '" + raw + "'");
        }
        return trimmed;
    }
}
