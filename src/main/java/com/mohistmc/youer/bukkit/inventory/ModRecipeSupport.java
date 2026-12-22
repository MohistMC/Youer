package com.mohistmc.youer.bukkit.inventory;

import com.mohistmc.youer.api.inventory.ModCustomRequirement;
import com.mohistmc.youer.api.inventory.ModFluidIngredient;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.inventory.CraftRecipe;
import org.bukkit.craftbukkit.util.CraftNamespacedKey;
import org.bukkit.inventory.RecipeChoice;

/**
 * Extracts a stable, read-only metadata snapshot from a Minecraft recipe.
 */
public final class ModRecipeSupport {

    private static final Map<Recipe<?>, ModRecipeMetadata> CACHE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ModRecipeMetadata EMPTY = new ModRecipeMetadata(
            ModRecipeMetadata.UNKNOWN_TYPE,
            ModRecipeMetadata.UNKNOWN_SERIALIZER,
            List.of(),
            List.of(),
            List.of()
    );

    private ModRecipeSupport() {
    }

    public static ModRecipeMetadata extract(Recipe<?> recipe) {
        if (recipe == null) {
            return EMPTY;
        }

        synchronized (CACHE) {
            ModRecipeMetadata cached = CACHE.get(recipe);
            if (cached != null) {
                return cached;
            }

            ModRecipeMetadata metadata = create(recipe);
            CACHE.put(recipe, metadata);
            return metadata;
        }
    }

    private static ModRecipeMetadata create(Recipe<?> recipe) {
        NamespacedKey type = resolveType(recipe);
        NamespacedKey serializer = resolveSerializer(recipe);

        List<RecipeChoice> itemIngredients = extractItemIngredients(recipe);
        List<ModFluidIngredient> fluidIngredients = extractFluidIngredients(recipe);
        List<ModCustomRequirement> customRequirements = extractCustomRequirements(recipe);

        return new ModRecipeMetadata(
                type == null ? ModRecipeMetadata.UNKNOWN_TYPE : type,
                serializer == null ? ModRecipeMetadata.UNKNOWN_SERIALIZER : serializer,
                itemIngredients,
                fluidIngredients,
                customRequirements
        );
    }

    private static NamespacedKey resolveType(Recipe<?> recipe) {
        try {
            return toKey(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()));
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static NamespacedKey resolveSerializer(Recipe<?> recipe) {
        try {
            return toKey(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer()));
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static NamespacedKey toKey(ResourceLocation location) {
        if (location == null) {
            return null;
        }
        try {
            return CraftNamespacedKey.fromMinecraft(location);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static List<RecipeChoice> extractItemIngredients(Recipe<?> recipe) {
        List<RecipeChoice> result = new ArrayList<>();
        try {
            NonNullList<Ingredient> ingredients = recipe.getIngredients();
            if (ingredients == null) {
                return List.of();
            }
            for (Ingredient ingredient : ingredients) {
                if (ingredient == null) {
                    result.add(RecipeChoice.empty());
                    continue;
                }
                try {
                    if (ingredient.isEmpty()) {
                        result.add(RecipeChoice.empty());
                        continue;
                    }
                    RecipeChoice choice = CraftRecipe.toBukkit(ingredient);
                    result.add(choice == null ? RecipeChoice.empty() : choice);
                } catch (RuntimeException | LinkageError ignored) {
                    result.add(RecipeChoice.empty());
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            return List.of();
        }
        return List.copyOf(result);
    }

    private static List<ModFluidIngredient> extractFluidIngredients(Recipe<?> recipe) {
        Set<ModFluidIngredient> result = new LinkedHashSet<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        // Public getters are the preferred source (for example Create's getFluidIngredients()).
        for (Method method : recipe.getClass().getMethods()) {
            if (method.getParameterCount() != 0 || Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            String name = method.getName();
            if (!name.equals("getFluidIngredients") && !name.equals("getFluidInputs")) {
                continue;
            }
            try {
                method.setAccessible(true);
                collectFluids(method.invoke(recipe), result, seen);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // A broken mod getter must not break the recipe iterator.
            }
        }

        // Fallback for mods that only keep fluid ingredients in fields.
        Class<?> current = recipe.getClass();
        while (current != null && current != Object.class) {
            String className = current.getName();
            if (className.startsWith("java.") || className.startsWith("javax.")
                    || className.startsWith("net.minecraft.") || className.startsWith("net.neoforged.")) {
                break;
            }
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                String fieldName = field.getName().toLowerCase(Locale.ROOT);
                if (fieldName.contains("result") || fieldName.contains("output")) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    collectFluids(field.get(recipe), result, seen);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // Ignore inaccessible or malformed mod fields.
                }
            }
            current = current.getSuperclass();
        }

        return List.copyOf(result);
    }

    private static void collectFluids(Object value, Set<ModFluidIngredient> result, Set<Object> seen) {
        if (value == null) {
            return;
        }
        if (value instanceof SizedFluidIngredient sized) {
            addFluidKeys(fluidKeys(sized.ingredient()), sized.amount(), result);
            return;
        }
        if (value instanceof FluidIngredient ingredient) {
            addFluidKeys(fluidKeys(ingredient), 0, result);
            return;
        }
        if (value instanceof FluidStack stack) {
            addFluidStack(stack, 0, result);
            return;
        }
        if (value instanceof Optional<?> optional) {
            collectFluids(optional.orElse(null), result, seen);
            return;
        }
        if (value instanceof Map<?, ?> map) {
            if (!seen.add(map)) {
                return;
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                Object key = entry.getKey();
                Object entryValue = entry.getValue();
                int amount = entryValue instanceof Number number ? Math.max(0, number.intValue()) : 0;

                if (key instanceof SizedFluidIngredient sized) {
                    addFluidKeys(fluidKeys(sized.ingredient()), sized.amount(), result);
                } else if (key instanceof FluidIngredient ingredient) {
                    addFluidKeys(fluidKeys(ingredient), amount, result);
                } else if (key instanceof FluidStack stack) {
                    addFluidStack(stack, amount, result);
                } else if (key instanceof Fluid fluid) {
                    addFluid(fluid, amount, result);
                } else if (key instanceof ResourceLocation location) {
                    addFluid(BuiltInRegistries.FLUID.get(location), amount, result);
                } else {
                    collectFluids(entryValue, result, seen);
                }
            }
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            if (!seen.add(iterable)) {
                return;
            }
            for (Object element : iterable) {
                collectFluids(element, result, seen);
            }
            return;
        }
        if (value.getClass().isArray()) {
            if (!seen.add(value)) {
                return;
            }
            int length = Array.getLength(value);
            for (int i = 0; i < length; i++) {
                collectFluids(Array.get(value, i), result, seen);
            }
        }
    }

    private static List<NamespacedKey> fluidKeys(FluidIngredient ingredient) {
        LinkedHashSet<NamespacedKey> keys = new LinkedHashSet<>();
        try {
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack == null || stack.isEmpty()) {
                    continue;
                }
                NamespacedKey key = toKey(BuiltInRegistries.FLUID.getKey(stack.getFluid()));
                if (key != null && !key.getKey().equals("empty")) {
                    keys.add(key);
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
            return List.of();
        }
        return List.copyOf(keys);
    }

    private static void addFluidKeys(List<NamespacedKey> fluids, int amount, Set<ModFluidIngredient> result) {
        if (fluids.isEmpty()) {
            return;
        }
        result.add(new ModFluidIngredient(fluids, Math.max(0, amount)));
    }

    private static void addFluid(Fluid fluid, int amount, Set<ModFluidIngredient> result) {
        if (fluid == null || fluid == Fluids.EMPTY) {
            return;
        }
        NamespacedKey key = toKey(BuiltInRegistries.FLUID.getKey(fluid));
        if (key != null && !key.getKey().equals("empty")) {
            result.add(new ModFluidIngredient(List.of(key), Math.max(0, amount)));
        }
    }

    private static void addFluidStack(FluidStack stack, int fallbackAmount, Set<ModFluidIngredient> result) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        int amount = stack.getAmount() > 0 ? stack.getAmount() : Math.max(0, fallbackAmount);
        addFluid(stack.getFluid(), amount, result);
    }

    private static List<ModCustomRequirement> extractCustomRequirements(Recipe<?> recipe) {
        String className = recipe.getClass().getName();
        if (!className.startsWith("net.stirdrem.overgeared.recipe.")) {
            return List.of();
        }

        try {
            Method method = recipe.getClass().getMethod("getRequiredMaterials");
            method.setAccessible(true);
            Object value = method.invoke(recipe);
            if (!(value instanceof Map<?, ?> materials)) {
                return List.of();
            }
            LinkedHashSet<ModCustomRequirement> result = new LinkedHashSet<>();
            NamespacedKey type = new NamespacedKey("overgeared", "material");
            for (Map.Entry<?, ?> entry : materials.entrySet()) {
                if (entry.getKey() == null || !(entry.getValue() instanceof Number number)) {
                    continue;
                }
                int amount = number.intValue();
                if (amount < 0) {
                    continue;
                }
                result.add(new ModCustomRequirement(type, String.valueOf(entry.getKey()), amount));
            }
            return List.copyOf(result);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return List.of();
        }
    }
}
