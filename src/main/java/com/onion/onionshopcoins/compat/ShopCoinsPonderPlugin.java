package com.onion.onionshopcoins.compat;

import com.onion.onionshopcoins.OnionsShopCoins;
import com.onion.onionshopcoins.item.ModItems;
import com.onion.onionshopcoins.ticket.TicketBlocks;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.ui.AbstractPonderScreen;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = OnionsShopCoins.MODID, value = Dist.CLIENT)
public final class ShopCoinsPonderPlugin implements PonderPlugin {
    private static final String KIOSK = "kiosk";
    private static final String BOARD = "bounty_board";
    private static final BlockPos TERMINAL = new BlockPos(3, 2, 2);
    private static final BlockPos CHUTE = new BlockPos(2, 2, 2);
    private static final BlockPos BOARD_CENTER = new BlockPos(2, 2, 2);
    private static final BlockPos BOARD_INPUT = BOARD_CENTER.below();
    private static final BlockPos HOPPER = BOARD_INPUT.north();

    @SubscribeEvent
    public static void registerPonder(FMLClientSetupEvent event) {
        PonderIndex.addPlugin(new ShopCoinsPonderPlugin());
    }

    // Keep the back button, but skip drawing the previous screen during entry.
    public static void skipPonderOpeningTransition(ScreenEvent.Opening event) {
        if (!(event.getCurrentScreen() instanceof AbstractPonderScreen)
                && event.getNewScreen() instanceof PonderUI ponder
                && OnionsShopCoins.MODID.equals(BuiltInRegistries.ITEM.getKey(ponder.getSubject().getItem()).getNamespace())) {
            ponder.transition.startWithValue(1);
        }
    }

    @Override
    public String getModId() {
        return OnionsShopCoins.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        var kiosk = helper.forComponents(TicketBlocks.BASE.getId(), TicketBlocks.TERMINAL.getId(),
                TicketBlocks.CHUTE.getId());
        kiosk.addStoryBoard(KIOSK, ShopCoinsPonderPlugin::buildKiosk)
                .addStoryBoard(KIOSK, ShopCoinsPonderPlugin::useKiosk);

        var board = helper.forComponents(TicketBlocks.BOUNTY_BOARD.getId());
        board.addStoryBoard(BOARD, ShopCoinsPonderPlugin::buildBoard)
                .addStoryBoard(BOARD, ShopCoinsPonderPlugin::hopperAutomation);

        ModList mods = ModList.get();
        if (mods.isLoaded("ars_nouveau")) {
            board.addStoryBoard(BOARD, ShopCoinsPonderPlugin::starbuncleDelivery);
        }
        if (mods.isLoaded("occultism")) {
            board.addStoryBoard(BOARD, ShopCoinsPonderPlugin::wormholeDelivery);
        }
        if (mods.isLoaded("minecolonies")) {
            kiosk.addStoryBoard(KIOSK, ShopCoinsPonderPlugin::colonyShipping);
            board.addStoryBoard(BOARD, ShopCoinsPonderPlugin::postboxDelivery);
        }
        if (mods.isLoaded("create")) {
            board.addStoryBoard(BOARD, ShopCoinsPonderPlugin::createDelivery);
            helper.forComponents(ResourceLocation.fromNamespaceAndPath("create", "stock_link"),
                            ResourceLocation.fromNamespaceAndPath("create", "stock_ticker"))
                    .addStoryBoard(BOARD, ShopCoinsPonderPlugin::createDelivery);
        }
        if (mods.isLoaded("minecolonytax")) {
            kiosk.addStoryBoard(KIOSK, ShopCoinsPonderPlugin::colonyTaxes);
        }
    }

    // Kiosk assembly, shopping, and colony integrations

    private static void buildKiosk(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, "build_kiosk", "Building a Kiosk Machine");
        scene.world().showSection(util.select().fromTo(2, 1, 2, 3, 1, 2), Direction.DOWN);
        explain(scene, 70, TERMINAL.below(), "Start with two Kiosk Bases side by side.");
        scene.world().showSection(util.select().position(TERMINAL), Direction.DOWN);
        explain(scene, 85, TERMINAL, "Place the terminal above the left base, facing you.");
        scene.world().showSection(util.select().position(CHUTE), Direction.DOWN);
        explain(scene, 90, CHUTE, "Place the output chute immediately to the right of the terminal.");
        scene.world().showSection(util.select().fromTo(2, 3, 2, 3, 3, 2), Direction.DOWN);
        explain(scene, 100, TERMINAL.above(), "Cap the terminal and chute with two more Kiosk Bases.");
    }

    private static void useKiosk(SceneBuilder scene, SceneBuildingUtil util) {
        showKiosk(scene, util, "use_kiosk", "Buying and Collecting Items");
        scene.overlay().showControls(Vec3.atCenterOf(TERMINAL), Pointing.DOWN, 55)
                .rightClick().withItem(new ItemStack(ModItems.COIN_VALUE_TEN.get()));
        explain(scene, 105, TERMINAL, "Open the terminal. In Wallet, deposit physical coins into your private balance.");
        explain(scene, 110, TERMINAL, "Add offers to your cart in Shop, then check out to queue your purchases.");
        scene.overlay().showControls(Vec3.atCenterOf(CHUTE), Pointing.DOWN, 55).rightClick();
        explain(scene, 110, CHUTE, "Right-click the chute to collect your purchases. Anything that won't fit stays queued.");
        explain(scene, 110, TERMINAL, "Open Merchant to see who is visiting and buy from their rotating stock.");
    }

    private static void colonyShipping(SceneBuilder scene, SceneBuildingUtil util) {
        showKiosk(scene, util, "colony_shipping", "MineColonies Kiosk Deliveries");
        explain(scene, 115, TERMINAL, "Inside your colony, open Buildings and select an active builder's work order.");
        explain(scene, 120, TERMINAL, "Buy materials for that work order to deliver them directly to the assigned builder's hut.");
        explain(scene, 140, CHUTE, "Use Ship to send queued purchases to a loaded colony warehouse. Couriers can deliver those supplies against open requests.");
    }

    private static void colonyTaxes(SceneBuilder scene, SceneBuildingUtil util) {
        showKiosk(scene, util, "colony_taxes", "War 'N Taxes Coin Payouts");
        explain(scene, 145, TERMINAL, "If your server configures War 'N Taxes to pay in Shop Coins, claim your colony taxes with /claimtax.");
        explain(scene, 95, TERMINAL, "Deposit those coins in the kiosk's Wallet to spend them.");
    }

    // Bounty Board assembly and input integrations

    private static void buildBoard(SceneBuilder scene, SceneBuildingUtil util) {
        start(scene, "build_board", "Building a Bounty Board");
        scene.world().showSection(util.select().position(1, 1, 2), Direction.DOWN);
        scene.world().showSection(util.select().position(3, 1, 2), Direction.DOWN);
        explain(scene, 95, BOARD_INPUT, "Place two wooden fences with a one-block gap between them.");
        scene.world().showSection(util.select().fromTo(1, 2, 2, 3, 2, 2), Direction.DOWN);
        explain(scene, 110, BOARD_CENTER, "Place three Bounty Board blocks across the fences, all facing the same way.");
        scene.world().showSection(util.select().fromTo(1, 3, 2, 3, 3, 2), Direction.DOWN);
        explain(scene, 80, BOARD_CENTER.above(), "Add three more board blocks on top to finish the assembly.");
        scene.overlay().showControls(Vec3.atCenterOf(BOARD_CENTER), Pointing.DOWN, 55).rightClick();
        explain(scene, 125, BOARD_CENTER, "Open the board to browse jobs. For a daily job, accept it and return to this board to turn in supplies.");
    }

    private static void hopperAutomation(SceneBuilder scene, SceneBuildingUtil util) {
        showBoard(scene, util, "hopper_automation", "Automating Daily Bounties with Hoppers");
        explain(scene, 110, BOARD_CENTER, "Open Repeatable Bounties and turn on Auto-accept. One player can automate each board.");
        showInput(scene, util);
        explain(scene, 95, BOARD_INPUT, "Place a barrel under the lower middle board block, between the fences.");
        scene.world().showSection(util.select().fromTo(HOPPER, HOPPER.above()), Direction.DOWN);
        scene.overlay().showControls(Vec3.atCenterOf(HOPPER.above()), Pointing.DOWN, 60)
                .withItem(new ItemStack(Items.OAK_LOG, 12));
        explain(scene, 130, HOPPER, "Aim a hopper into the barrel. While the board is loaded, it takes complete batches for daily jobs.");
        explain(scene, 120, BOARD_CENTER, "Coins go straight to your Kiosk balance. Open Rewards at this board to collect other items.");
    }

    private static void starbuncleDelivery(SceneBuilder scene, SceneBuildingUtil util) {
        showBoard(scene, util, "starbuncle_delivery", "Ars Nouveau Starbuncle Delivery");
        showInput(scene, util);
        explain(scene, 95, BOARD_INPUT, "Turn on Auto-accept and put a barrel between the fences.");
        showItem(scene, BOARD_CENTER, "ars_nouveau", "dominion_wand");
        explain(scene, 135, BOARD_CENTER, "Use the Dominion Wand to set a Starbuncle's source and assign an assembled board block as its delivery destination.");
        explain(scene, 125, BOARD_INPUT, "The board takes only the items still needed for daily jobs. You can also have the Starbuncle deliver directly to the barrel.");
    }

    private static void wormholeDelivery(SceneBuilder scene, SceneBuildingUtil util) {
        showBoard(scene, util, "wormhole_delivery", "Occultism Dimensional Storage");
        showModBlock(scene, util, BOARD_INPUT, "occultism", "stable_wormhole");
        explain(scene, 125, BOARD_INPUT, "Put a linked Stable Wormhole between the fences in place of the barrel.");
        explain(scene, 130, BOARD_CENTER, "Turn on Auto-accept. The board takes matching supplies from dimensional storage while the board and linked controller are loaded.");
    }

    private static void postboxDelivery(SceneBuilder scene, SceneBuildingUtil util) {
        showBoard(scene, util, "postbox_delivery", "MineColonies Courier Delivery");
        showModBlock(scene, util, BOARD_INPUT, "minecolonies", "blockpostbox");
        explain(scene, 115, BOARD_INPUT, "Put your colony's Postbox between the fences in place of the barrel.");
        explain(scene, 150, BOARD_CENTER, "Turn on Auto-accept, then choose Request supplies. Couriers fill the missing supplies through native Postbox requests.");
    }

    private static void createDelivery(SceneBuilder scene, SceneBuildingUtil util) {
        showBoard(scene, util, "create_delivery", "Create Logistics Delivery");
        showInput(scene, util);
        showItem(scene, HOPPER, "create", "stock_link");
        explain(scene, 135, BOARD_INPUT, "Turn on Auto-accept. Place a Stock Link connected to your logistics network next to the input barrel.");
        showItem(scene, HOPPER.north(), "create", "package_frogport");
        explain(scene, 145, HOPPER.north(), "Route a package receiver and unpackager into the barrel. Keep that barrel out of the stock advertised by the network.");
        explain(scene, 160, BOARD_CENTER, "Set the receiver address to bounty-X-Y-Z. Use the coordinates of the lower middle board block.");
        showItem(scene, HOPPER, "create", "stock_ticker");
        explain(scene, 135, BOARD_CENTER, "Check Repeatable Bounties for the items and quantities required. Use a Stock Ticker on the same network to check what's in stock.");
        explain(scene, 125, BOARD_CENTER, "Choose Request supplies to order the missing items. The board sends at most one Create order per Minecraft day.");
    }

    // Shared scene setup and overlays

    private static void start(SceneBuilder scene, String id, String title) {
        scene.title(id, title);
        scene.configureBasePlate(0, 0, 5);
        scene.showBasePlate();
        scene.idle(15);
    }

    private static void showKiosk(SceneBuilder scene, SceneBuildingUtil util, String id, String title) {
        start(scene, id, title);
        scene.world().showSection(util.select().fromTo(2, 1, 2, 3, 3, 2), Direction.DOWN);
        scene.idle(15);
    }

    private static void showBoard(SceneBuilder scene, SceneBuildingUtil util, String id, String title) {
        start(scene, id, title);
        scene.world().showSection(util.select().fromTo(1, 2, 2, 3, 3, 2), Direction.DOWN);
        scene.world().showSection(util.select().position(1, 1, 2), Direction.DOWN);
        scene.world().showSection(util.select().position(3, 1, 2), Direction.DOWN);
        scene.idle(15);
    }

    private static void showInput(SceneBuilder scene, SceneBuildingUtil util) {
        scene.world().showSection(util.select().position(BOARD_INPUT), Direction.DOWN);
    }

    private static void showModBlock(SceneBuilder scene, SceneBuildingUtil util, BlockPos pos,
                                     String modId, String blockId) {
        BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(modId, blockId)).ifPresent(block -> {
            scene.world().setBlock(pos, block.defaultBlockState(), false);
            scene.world().showSection(util.select().position(pos), Direction.DOWN);
        });
    }

    private static void showItem(SceneBuilder scene, BlockPos pos, String modId, String itemId) {
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(modId, itemId)).ifPresent(item ->
                scene.overlay().showControls(Vec3.atCenterOf(pos), Pointing.DOWN, 75).withItem(new ItemStack(item)));
    }

    private static void explain(SceneBuilder scene, int ticks, BlockPos pos, String text) {
        scene.overlay().showText(ticks).pointAt(Vec3.atCenterOf(pos)).placeNearTarget().attachKeyFrame().text(text);
        scene.idle(ticks + 10);
    }
}
