package com.onion.onionshopcoins.compat;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.client.BountyScreen;
import com.onion.onionshopcoins.item.ModItems;
import com.onion.onionshopcoins.ticket.TicketBlocks;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public final class ShopCoinsJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(OnionsShopCoins.MODID, "ticket_machine");
    }

    // Registers the block arrangement as a separate JEI view.
    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new TicketStructureCategory(gui, false), new TicketStructureCategory(gui, true));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(TicketStructureCategory.TYPE, List.of(TicketStructureCategory.Layout.MACHINE));
        registration.addRecipes(TicketStructureCategory.BOARD_TYPE, List.of(TicketStructureCategory.Layout.BOARD));
        registration.addItemStackInfo(List.of(new ItemStack(TicketBlocks.TERMINAL.get()),
                new ItemStack(TicketBlocks.BASE.get()), new ItemStack(TicketBlocks.CHUTE.get())), Component.translatable("jei.onionsshopcoins.machine"));
        registration.addItemStackInfo(List.of(new ItemStack(ModItems.COIN_VALUE_ONE.get()),
                new ItemStack(ModItems.COIN_VALUE_FIVE.get()), new ItemStack(ModItems.COIN_VALUE_TEN.get()),
                new ItemStack(ModItems.COIN_VALUE_FIFTY.get()), new ItemStack(ModItems.COIN_VALUE_100.get()),
                new ItemStack(ModItems.COIN_VALUE_200.get())), Component.translatable("jei.onionsshopcoins.coins"));
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(BountyScreen.class, screen -> {
            Rect2i bounds = screen.postingBounds();
            return bounds == null ? null : new BountyGuiProperties(bounds, screen.width, screen.height);
        });
        registration.addGhostIngredientHandler(BountyScreen.class, new IGhostIngredientHandler<>() {
            @Override
            public <I> List<Target<I>> getTargetsTyped(BountyScreen screen, ITypedIngredient<I> ingredient,
                                                       boolean doStart) {
                Rect2i slot = screen.itemDropSlot();
                if (slot == null || !(ingredient.getIngredient() instanceof ItemStack item) || item.isEmpty()) {
                    return List.of();
                }
                return List.of(new Target<>() {
                    @Override
                    public Rect2i getArea() {
                        return slot;
                    }

                    @Override
                    public void accept(I ingredient) {
                        if (ingredient instanceof ItemStack stack) {
                            screen.setCatalogItem(stack);
                        }
                    }
                });
            }

            @Override
            public void onComplete() {}
        });
    }

    private record BountyGuiProperties(Rect2i bounds, int screenWidth, int screenHeight) implements IGuiProperties {
        @Override public Class<? extends Screen> screenClass() { return BountyScreen.class; }
        @Override public int guiLeft() { return bounds.getX(); }
        @Override public int guiTop() { return bounds.getY(); }
        @Override public int guiXSize() { return bounds.getWidth(); }
        @Override public int guiYSize() { return bounds.getHeight(); }
    }
}
