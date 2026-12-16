package qouteall.mini_scaled;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.crafting.VanillaIngredientSerializer;
import net.minecraftforge.fml.ModLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import qouteall.mini_scaled.item.ScaleBoxEntranceItem;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScaleBoxCraftingTest {
    @BeforeAll
    static void register() throws IOException {
        BoxSnapshotTest.registries();
        CraftingHelper.register(ResourceLocation.fromNamespaceAndPath("minecraft", "item"), VanillaIngredientSerializer.INSTANCE);
        var gems = json("/data/mini_scaled/tags/items/arcane_gems.json").getAsJsonArray("values");
        assertEquals("ars_nouveau:source_gem", gems.get(0).getAsJsonObject().get("id").getAsString());
        assertFalse(gems.get(0).getAsJsonObject().get("required").getAsBoolean());
        assertEquals("minecraft:amethyst_shard", gems.get(1).getAsString());
        BuiltInRegistries.ITEM.bindTags(Map.of(TagKey.create(Registries.ITEM, id("arcane_gems")),
            List.of(Items.AMETHYST_SHARD.builtInRegistryHolder())));
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("mini_scaled", name);
    }

    private static JsonObject json(String path) throws IOException {
        try (var input = new InputStreamReader(ScaleBoxCraftingTest.class.getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(input).getAsJsonObject();
        }
    }

    @Test
    void tabListsEveryCraftableItemAndNoLegacyDuplicates() {
        var tab = MiniScaledRegistries.TAB.get();
        try (var loading = mockStatic(ModLoader.class)) {
            var loader = mock(ModLoader.class);
            loading.when(ModLoader::get).thenReturn(loader);
            tab.buildContents(new CreativeModeTab.ItemDisplayParameters(FeatureFlags.DEFAULT_FLAGS, false, RegistryAccess.EMPTY));
        }
        assertEquals(65, tab.getDisplayItems().size());
        assertEquals(65, tab.getSearchTabDisplayItems().size());
        assertTrue(tab.getDisplayItems().stream().noneMatch(stack -> stack.hasTag() || stack.is(MiniScaledRegistries.LEGACY_ENTRANCE.get())));
        assertSame(MiniScaledRegistries.entrance(BoxVariant.DEFAULT), MiniScaledRegistries.HOST.get().asItem());
        assertEquals(new BoxVariant(16, DyeColor.CYAN), ScaleBoxEntranceItem.variant(tab.getIconItem()));
    }

    @Test
    void everyRecipeMatchesItsGridAndProducesItsOwnRegisteredItem() throws IOException {
        var rewards = new HashSet<String>();
        json("/data/mini_scaled/advancements/recipes/scale_boxes.json").getAsJsonObject("rewards")
            .getAsJsonArray("recipes").forEach(recipe -> rewards.add(recipe.getAsString()));
        assertEquals(65, rewards.size());
        var tiers = Map.of(4, Items.IRON_INGOT, 8, Items.GOLD_INGOT, 16, Items.DIAMOND, 32, Items.NETHERITE_SCRAP);
        for (var variant : BoxVariant.ALL) {
            String name = variant.itemId();
            assertTrue(rewards.remove(id(name).toString()));
            Item glass = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("minecraft", variant.color().getName() + "_stained_glass"));
            Item tier = tiers.get(variant.size());
            ItemStack stack = craft(name, glass, tier, glass, Items.AMETHYST_SHARD, Items.ENDER_EYE, Items.AMETHYST_SHARD, glass, tier, glass);
            assertFalse(stack.hasTag());
            assertEquals(variant, ScaleBoxEntranceItem.variant(stack));
            assertSame(MiniScaledRegistries.entrance(variant), stack.getItem());
            var model = json("/assets/mini_scaled/models/item/" + name + ".json").getAsJsonObject("textures");
            assertEquals("mini_scaled:item/size_" + variant.size(), model.get("layer1").getAsString());
        }
        for (int size : tiers.keySet()) {
            try (var input = getClass().getResourceAsStream("/assets/mini_scaled/textures/item/size_" + size + ".png")) {
                assertEquals(32, ImageIO.read(input).getWidth());
            }
        }
        assertTrue(rewards.remove("mini_scaled:manipulation_wand"));
        var wand = craft("manipulation_wand", Items.AIR, Items.AIR, Items.ENDER_EYE, Items.AIR, Items.AMETHYST_SHARD,
            Items.AIR, Items.STICK, Items.AIR, Items.AIR);
        assertSame(MiniScaledRegistries.WAND.get(), wand.getItem());
        assertTrue(rewards.isEmpty());
    }

    private static ItemStack craft(String name, Item... items) throws IOException {
        var recipe = new ShapedRecipe.Serializer().fromJson(id(name), json("/data/mini_scaled/recipes/" + name + ".json"));
        var grid = new TransientCraftingContainer(mock(AbstractContainerMenu.class), 3, 3);
        for (int index = 0; index < items.length; index++) grid.setItem(index, new ItemStack(items[index]));
        assertTrue(recipe.matches(grid, null), name);
        return recipe.assemble(grid, RegistryAccess.EMPTY);
    }

    @Test
    void oldStacksStillResolveButNewItemsDoNotNeedOrTrustVariantTags() {
        var legacy = new ItemStack(MiniScaledRegistries.LEGACY_ENTRANCE.get());
        legacy.getOrCreateTag().putInt("size", 16);
        legacy.getOrCreateTag().putString("color", "white");
        assertEquals(new BoxVariant(16, DyeColor.WHITE), ScaleBoxEntranceItem.variant(legacy));
        var fresh = ScaleBoxEntranceItem.create(32, DyeColor.RED);
        fresh.setTag(legacy.getTag());
        assertEquals(new BoxVariant(32, DyeColor.RED), ScaleBoxEntranceItem.variant(fresh));
    }
}
