package c_y.meknh_ores.recipe.auto;

import c_y.meknh_ores.MekNHOres;
import c_y.meknh_ores.resource.ResourceKind;
import c_y.meknh_ores.resource.UnifiedResourceIndex;
import c_y.meknh_ores.recipe.DurabilityShapelessRecipe;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;

/**
 * Expands a tag template into the concrete recipes it stands for.
 *
 * <p>Every child tag of {@link AutoRecipe#material()} (for example {@code c:ingots/iron}) becomes
 * one recipe; materials whose result tag is empty are skipped. Result items are resolved through
 * {@link UnifiedResourceIndex} so generated recipes use the same canonical item as the rest of the
 * mod, falling back to the mod's own item and then to the first item of the tag.</p>
 */
public final class AutoRecipeExpander {

    private AutoRecipeExpander() {
    }

    public static List<RecipeHolder<?>> expand(ResourceLocation id, AutoRecipe template) {
        Map<String, TagKey<Item>> materials = materials(template.material());
        if (materials.isEmpty()) {
            return List.of();
        }
        // 黑名单：材料标签直接比较；物品 id / 物品标签展开成物品集合，从材料物品里剔除。
        Set<Item> excluded = excludedItems(template.blacklist());
        Map<TagKey<Item>, Boolean> scoped = new LinkedHashMap<>();
        List<RecipeHolder<?>> generated = new ArrayList<>();
        for (Map.Entry<String, TagKey<Item>> entry : materials.entrySet()) {
            String material = entry.getKey();
            if (template.blacklist().contains(entry.getValue().location())) {
                continue;
            }
            Item resultItem = resultItem(template.result(), material);
            if (resultItem == null) {
                // No item for this material: skip instead of generating a dead recipe.
                continue;
            }
            ItemStack result = new ItemStack(resultItem, template.resultCount());
            Recipe<?> recipe;
            if (template.kind() instanceof AutoRecipe.Shapeless shapeless) {
                List<Ingredient> ingredients = new ArrayList<>(shapeless.ingredients().size());
                boolean usable = true;
                for (TagSpec spec : shapeless.ingredients()) {
                    TagKey<Item> tag = mapTag(spec.key(), material, scoped);
                    List<Item> items = itemsOf(tag);
                    if (!excluded.isEmpty()) {
                        List<Item> filtered = new ArrayList<>(items);
                        filtered.removeIf(excluded::contains);
                        items = filtered;
                    }
                    if (items.isEmpty()) {
                        usable = false;
                        break;
                    }
                    ingredients.add(ingredientOf(items));
                }
                if (!usable) {
                    continue;
                }
                recipe = new DurabilityShapelessRecipe(template.group(), template.category(), result, ingredients);
            } else if (template.kind() instanceof AutoRecipe.Shaped shaped) {
                Map<Character, Ingredient> key = new LinkedHashMap<>();
                boolean usable = true;
                for (Map.Entry<Character, TagSpec> keyEntry : shaped.key().entrySet()) {
                    TagKey<Item> tag = mapTag(keyEntry.getValue().key(), material, scoped);
                    List<Item> items = itemsOf(tag);
                    if (!excluded.isEmpty()) {
                        List<Item> filtered = new ArrayList<>(items);
                        filtered.removeIf(excluded::contains);
                        items = filtered;
                    }
                    if (items.isEmpty()) {
                        usable = false;
                        break;
                    }
                    key.put(keyEntry.getKey(), ingredientOf(items));
                }
                if (!usable) {
                    continue;
                }
                recipe = new ShapedRecipe(template.group(), template.category(),
                        ShapedRecipePattern.of(key, shaped.pattern()), result);
            } else {
                continue;
            }
            ResourceLocation recipeId = ResourceLocation.fromNamespaceAndPath(
                    id.getNamespace(), recipeBasePath(id) + "/" + material);
            generated.add(new RecipeHolder<>(recipeId, recipe));
        }
        return generated;
    }

    /**
     * Child tags of the material tag: {@code c:ingots} becomes {@code iron -> c:ingots/iron, ...}.
     *
     * <p>Scans items instead of enumerating all tags, so only tags that actually carry items are
     * considered. If the declared tag has no children it is used as a single material.</p>
     */
    private static Map<String, TagKey<Item>> materials(TagKey<Item> prefix) {
        ResourceLocation prefixId = prefix.location();
        String namespace = prefixId.getNamespace();
        String path = prefixId.getPath();
        Map<String, TagKey<Item>> found = new TreeMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            for (TagKey<Item> tag : item.builtInRegistryHolder().tags().toList()) {
                ResourceLocation tagId = tag.location();
                if (!tagId.getNamespace().equals(namespace) || !tagId.getPath().startsWith(path + "/")) {
                    continue;
                }
                found.putIfAbsent(tagId.getPath().substring(path.length() + 1), tag);
            }
        }
        if (found.isEmpty()) {
            found.put(path.substring(path.lastIndexOf('/') + 1), prefix);
        }
        return found;
    }

    /**
     * Material scoped tags get the material appended ({@code c:ingots} -> {@code c:ingots/iron});
     * fixed tags such as {@code c:tools/mortar} stay as they are.
     */
    private static TagKey<Item> mapTag(TagKey<Item> tag, String material, Map<TagKey<Item>, Boolean> scoped) {
        if (!scoped.computeIfAbsent(tag, AutoRecipeExpander::hasChildren)) {
            return tag;
        }
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(
                tag.location().getNamespace(), tag.location().getPath() + "/" + material));
    }

    /**
     * Template at {@code meknh_ores:dust/auto} generates {@code meknh_ores:dust/<material>}, so the
     * generated ids match the hand-written recipes the template replaces.
     */
    private static String recipeBasePath(ResourceLocation templateId) {
        String path = templateId.getPath();
        return path.endsWith("/auto") ? path.substring(0, path.length() - "/auto".length()) : path;
    }

    /** 把黑名单里的物品 id 与物品标签展开成物品集合；材料标签条目由调用处直接比较。 */
    private static Set<Item> excludedItems(List<ResourceLocation> blacklist) {
        if (blacklist.isEmpty()) {
            return Set.of();
        }
        Set<Item> excluded = new HashSet<>();
        for (ResourceLocation id : blacklist) {
            Item item = BuiltInRegistries.ITEM.get(id);
            if (item != null && item != Items.AIR) {
                excluded.add(item);
            }
            BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, id)).ifPresent(holders -> {
                for (Holder<Item> holder : holders) {
                    excluded.add(holder.value());
                }
            });
        }
        return excluded;
    }

    /** 用显式物品列表构造 Ingredient，便于黑名单剔除标签里的部分物品。 */
    private static Ingredient ingredientOf(List<Item> items) {
        return Ingredient.of(items.stream().map(item -> new ItemStack(item, 1)).toArray(ItemStack[]::new));
    }

    private static boolean hasChildren(TagKey<Item> tag) {
        String namespace = tag.location().getNamespace();
        String prefix = tag.location().getPath() + "/";
        for (Item item : BuiltInRegistries.ITEM) {
            for (TagKey<Item> candidate : item.builtInRegistryHolder().tags().toList()) {
                if (candidate.location().getNamespace().equals(namespace)
                        && candidate.location().getPath().startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The item a material's result tag stands for, or {@code null} when the material has none.
     */
    private static Item resultItem(TagKey<Item> resultTag, String material) {
        TagKey<Item> concrete = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(
                resultTag.location().getNamespace(), resultTag.location().getPath() + "/" + material));
        Optional<ResourceKind.TagMatch> kind = ResourceKind.fromTag(concrete.location());
        if (kind.isPresent() && !kind.get().material().isEmpty()) {
            Optional<UnifiedResourceIndex.UnifiedResource> resource =
                    UnifiedResourceIndex.get().resource(kind.get().kind(), kind.get().material());
            if (resource.isPresent()) {
                Item canonical = BuiltInRegistries.ITEM.get(resource.get().canonical());
                if (canonical != Items.AIR) {
                    return canonical;
                }
            }
        }
        List<Item> items = itemsOf(concrete);
        if (items.isEmpty()) {
            return null;
        }
        for (Item item : items) {
            if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(MekNHOres.MODID)) {
                return item;
            }
        }
        return items.get(0);
    }

    private static List<Item> itemsOf(TagKey<Item> tag) {
        return BuiltInRegistries.ITEM.getTag(tag)
                .map(holders -> {
                    List<Item> items = new ArrayList<>();
                    for (Holder<Item> holder : holders) {
                        Item item = holder.value();
                        if (!items.contains(item)) {
                            items.add(item);
                        }
                    }
                    items.sort(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));
                    return items;
                })
                .orElse(List.of());
    }
}
