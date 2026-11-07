package com.onion.onionshopcoins;

import com.mojang.logging.LogUtils;
import com.onion.onionshopcoins.item.ModCreativeModeTabs;
import com.onion.onionshopcoins.item.ModItems;
import com.onion.onionshopcoins.item.CoinPouchItem;
import com.onion.onionshopcoins.ticket.TicketBlocks;
import com.onion.onionshopcoins.ticket.BountyBoard;
import com.onion.onionshopcoins.ticket.BountyAutomation;
import com.onion.onionshopcoins.ticket.PvpBounties;
import com.onion.onionshopcoins.ticket.BountyView;
import com.onion.onionshopcoins.ticket.TicketMachine;
import com.onion.onionshopcoins.ticket.TicketView;
import com.onion.onionshopcoins.ticket.VillageBountyBoards;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(OnionsShopCoins.MODID)
public class OnionsShopCoins {
    public static final String MODID = "onionsshopcoins";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OnionsShopCoins(IEventBus modEventBus) {
        TicketBlocks.register(modEventBus);
        modEventBus.addListener(TicketView::register);
        modEventBus.addListener(BountyView::register);
        KioskSettings.initialize();
        ModCreativeModeTabs.register(modEventBus);
        ModItems.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(TicketMachine::registerCommands);
        NeoForge.EVENT_BUS.addListener(BountyBoard::registerCommands);
        NeoForge.EVENT_BUS.addListener(BountyBoard::deliver);
        NeoForge.EVENT_BUS.addListener(BountyAutomation::tick);
        NeoForge.EVENT_BUS.addListener(BountyBoard::syncTracked);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, PvpBounties::onDeath);
        NeoForge.EVENT_BUS.addListener(VillageBountyBoards::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(VillageBountyBoards::onLevelTick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, CoinPouchItem::pickUpCoins);
    }
}
