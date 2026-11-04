package com.onion.onionshopcoins.compat;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.ticket.TicketBlocks;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

final class TicketStructureCategory implements IRecipeCategory<TicketStructureCategory.Layout> {
    enum Layout { MACHINE, BOARD }

    static final RecipeType<Layout> TYPE = RecipeType.create(OnionsShopCoins.MODID, "ticket_structure", Layout.class);
    static final RecipeType<Layout> BOARD_TYPE =
            RecipeType.create(OnionsShopCoins.MODID, "bounty_board_structure", Layout.class);
    private final boolean board;
    private final IDrawable icon;
    private final IDrawable slot;
    private int quarterTurns;

    TicketStructureCategory(IGuiHelper gui, boolean board) {
        this.board = board;
        icon = gui.createDrawableItemLike(board ? TicketBlocks.BOUNTY_BOARD.get() : TicketBlocks.TERMINAL.get());
        slot = gui.getSlotDrawable();
    }

    @Override
    public RecipeType<Layout> getRecipeType() {
        return board ? BOARD_TYPE : TYPE;
    }

    @Override
    public ResourceLocation getRegistryName(Layout layout) {
        return ResourceLocation.fromNamespaceAndPath(OnionsShopCoins.MODID,
                board ? "bounty_board_structure" : "ticket_structure");
    }

    @Override
    public Component getTitle() {
        return text(board ? "board_structure" : "structure");
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public int getWidth() {
        return 176;
    }

    @Override
    public int getHeight() {
        return 104;
    }

    // Shows the six blocks from the front, with the terminal beside the chute.
    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Layout layout, IFocusGroup focuses) {
        if (board) {
            for (int y : new int[] {17, 35}) {
                for (int x : new int[] {121, 139, 157}) {
                    part(builder, x, y, TicketBlocks.BOUNTY_BOARD.get());
                }
            }
            part(builder, 121, 53, Blocks.OAK_FENCE);
            part(builder, 157, 53, Blocks.OAK_FENCE);
            builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemLike(TicketBlocks.BOUNTY_BOARD.get());
            return;
        }
        builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT).addItemLike(TicketBlocks.TERMINAL.get())
                .addItemLike(TicketBlocks.BASE.get()).addItemLike(TicketBlocks.CHUTE.get());
        ItemLike base = TicketBlocks.BASE.get();
        part(builder, 128, 17, base);
        part(builder, 146, 17, base);
        part(builder, 128, 35, TicketBlocks.TERMINAL.get());
        part(builder, 146, 35, TicketBlocks.CHUTE.get());
        part(builder, 128, 53, base);
        part(builder, 146, 53, base);
    }

    private static void part(IRecipeLayoutBuilder builder, int x, int y, ItemLike block) {
        builder.addSlot(RecipeIngredientRole.RENDER_ONLY, x + 1, y + 1).addItemLike(block);
    }

    @Override
    public void draw(Layout layout, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        graphics.fill(3, 15, 120, 80, 0xff272c33);
        graphics.drawCenteredString(font, text("preview"), 61, 4, 0xff494949);
        graphics.drawCenteredString(font, text("front_view"), 146, 4, 0xff494949);
        drawStructure(graphics);
        if (board) {
            for (int y : new int[] {17, 35, 53}) {
                slot.draw(graphics, 121, y);
                slot.draw(graphics, 157, y);
                if (y != 53) {
                    slot.draw(graphics, 139, y);
                }
            }
        } else {
            for (int y : new int[] {17, 35, 53}) {
                slot.draw(graphics, 128, y);
                slot.draw(graphics, 146, y);
            }
        }
        graphics.drawCenteredString(font, text("rotate"), 61, 85, 0xff494949);
        graphics.drawCenteredString(font, text("depth"), 146, 74, 0xff494949);
        graphics.drawCenteredString(font, text(board ? "board_parts" : "parts"), 88, 96, 0xff494949);
    }

    // Draws the assembled machine with its actual block models and resource-pack textures.
    private void drawStructure(GuiGraphics graphics) {
        var renderer = Minecraft.getInstance().getBlockRenderer();
        var pose = graphics.pose();
        var projection = new Matrix4f(pose.last().pose()).invert();
        graphics.flush();
        pose.pushPose();
        try {
            pose.translate(61, 48, 100);
            pose.scale(17, -17, 17);
            pose.mulPose(Axis.XP.rotationDegrees(32));
            pose.mulPose(Axis.YP.rotationDegrees(-32 + quarterTurns * 90));
            pose.translate(board ? -1.5 : -1, -1.5, -.5);
            projection.mul(pose.last().pose());
            BlockState base = TicketBlocks.BASE.get().defaultBlockState();
            BlockState terminal = TicketBlocks.TERMINAL.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            BlockState chute = TicketBlocks.CHUTE.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            BlockState boardFace = TicketBlocks.BOUNTY_BOARD.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < (board ? 3 : 2); column++) {
                    if (board && row == 0 && column == 1) {
                        continue;
                    }
                    BlockState block = board ? (row == 0 ? Blocks.OAK_FENCE.defaultBlockState() : boardFace)
                            : row == 1 ? (column == 0 ? terminal : chute) : base;
                    pose.pushPose();
                    pose.translate(column, row, 0);
                    renderer.renderSingleBlock(block, pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY, net.neoforged.neoforge.client.model.data.ModelData.EMPTY,
                            RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
                    pose.popPose();
                }
            }
            graphics.flush();
        } finally {
            pose.popPose();
        }
        if (board) {
            return;
        }
        // Marks the terminal and chute in the middle row as the model rotates.
        var terminalMarker = projection.transformPosition(.5f, 1.5f, 1, new Vector3f());
        var chuteMarker = projection.transformPosition(1.5f, 1.5f, 1, new Vector3f());
        pose.pushPose();
        pose.translate(0, 0, 180);
        drawMarker(graphics, Math.round(terminalMarker.x), Math.round(terminalMarker.y), "M", 0xffffad52);
        drawMarker(graphics, Math.round(chuteMarker.x), Math.round(chuteMarker.y), "O", 0xff83dad1);
        pose.popPose();
    }

    private static void drawMarker(GuiGraphics graphics, int x, int y, String letter, int color) {
        graphics.fill(x - 5, y - 5, x + 5, y + 5, 0xff20252b);
        graphics.drawCenteredString(Minecraft.getInstance().font, letter, x, y - 4, color);
    }

    @Override
    public boolean handleInput(Layout layout, double mouseX, double mouseY, InputConstants.Key key) {
        if (mouseX < 3 || mouseX >= 120 || mouseY < 15 || mouseY >= 80
                || !key.equals(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_LEFT))) {
            return false;
        }
        quarterTurns = (quarterTurns + 1) % 4;
        return true;
    }

    private static Component text(String key) {
        return Component.translatable("jei.onionsshopcoins." + key);
    }
}
