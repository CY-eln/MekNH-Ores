package c_y.meknh_ores.recipe.auto;

import c_y.meknh_ores.MekNHOres;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Replaces auto recipe templates with their expanded recipes.
 *
 * <p>Expansion has to happen before the server sends the recipe list to a joining player:</p>
 * <ul>
 *     <li>{@link ServerAboutToStartEvent} covers the initial data pack load, where
 *     {@link TagsUpdatedEvent} fires before the server instance is registered;</li>
 *     <li>{@link TagsUpdatedEvent} covers {@code /reload}; it fires before {@code PlayerList}
 *     resends the recipes, so generated recipes stay in sync.</li>
 * </ul>
 *
 * <p>Both hooks only touch the server's {@link RecipeManager}: the client receives the expanded
 * recipes through the normal recipe packet, exactly like hand-written ones.</p>
 */
@EventBusSubscriber(modid = MekNHOres.MODID)
public final class AutoRecipeLoader {

    private AutoRecipeLoader() {
    }

    @SubscribeEvent
    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        // Data pack (recipes and tags) is fully loaded by now; players cannot have joined yet.
        expand(event.getServer());
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) {
            // Initial load fires this before the server is registered, and the client fires its own
            // copy of the event on the render thread; both must not touch the server's recipes.
            return;
        }
        expand(server);
    }

    private static void expand(MinecraftServer server) {
        RecipeManager manager = server.getRecipeManager();
        List<RecipeHolder<?>> existing = new ArrayList<>(manager.getRecipes());
        List<RecipeHolder<?>> expanded = new ArrayList<>(existing.size());
        Set<ResourceLocation> recipeIds = new HashSet<>();
        for (RecipeHolder<?> holder : existing) {
            recipeIds.add(holder.id());
        }
        int templates = 0;
        int generated = 0;
        for (RecipeHolder<?> holder : existing) {
            if (holder.value() instanceof AutoRecipe template) {
                List<RecipeHolder<?>> recipes = AutoRecipeExpander.expand(holder.id(), template);
                templates++;
                for (RecipeHolder<?> recipe : recipes) {
                    if (!recipeIds.add(recipe.id())) {
                        MekNHOres.LOGGER.warn("Auto recipe {} conflicts with an existing recipe; skipping",
                                recipe.id());
                        continue;
                    }
                    generated++;
                    MekNHOres.LOGGER.debug("Auto recipe {} -> {}", recipe.id(),
                            recipe.value().getResultItem(server.registryAccess()).getItem());
                    expanded.add(recipe);
                }
            } else {
                expanded.add(holder);
            }
        }
        if (templates == 0) {
            return;
        }
        manager.replaceRecipes(expanded);
        MekNHOres.LOGGER.info("Auto recipes: {} tag template(s) expanded into {} recipe(s)", templates, generated);
    }
}
