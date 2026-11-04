package com.onion.onionshopcoins.ticket;

import com.onion.onionshopcoins.KioskSettings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class TicketCatalog {
    static List<TicketMachine.Offer> offers() {
        List<TicketMachine.Offer> offers = new ArrayList<>();
        for (var entry : KioskSettings.settings().offers()) {
            Item item = BuiltInRegistries.ITEM.get(entry.item());
            if (item != Items.AIR) {
                offers.add(new TicketMachine.Offer("catalog/" + entry.item(), TicketMachine.message("catalog"),
                        new ItemStack(item, entry.quantity()), entry.price(), null, TicketMachine.MAX_SETS,
                        "", entry.quantity()));
            }
        }
        return offers;
    }
}
