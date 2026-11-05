# Onion's Shop Coins


Build a Kiosk Machine, deposit your coins, and browse a vending-style shop. Pick
how many sets you want, add them to your cart, and collect your purchases from the
output chute. Each player has a private balance shared across kiosks in the same
world.

## What you can do

- **Use six coin denominations** from $1 to $200. Deposit physical coins or
  withdraw them from your balance.
- **Build a six-block Kiosk Machine** with four bases, a terminal, and an output
  chute. JEI shows the crafting recipes, a rotatable 3D assembly preview, and a
  front-view placement guide.
- **Search and buy in bulk.** Find offers by item name or registry ID, select
  multiple sets, and see the total before buying. Queue several purchases in
  your private chute and collect them when you have room.
- **Supply your MineColonies builders.** Open **Buildings** inside your colony,
  select an active work order, and review its remaining supplies. Buy one
  material at a time or confirm the total to send the entire order to the
  assigned builder's hut. A linked Resource Scroll filters the picker to
  one builder.
- **Store purchases in the chute.** The private queue has no fixed item or
  order limit. Collect orders yourself, or use **Ship** at a Kiosk inside a
  colony to stock a loaded warehouse. MineColonies couriers collect from the
  warehouse and deliver items against open requests.
- **Claim War 'N Taxes revenue as coins.** With the optional add-on configured
  to use Shop Coins, claim colony tax payouts and deposit them at the kiosk.

## For modpack makers

Set up your own shop in JSON. Each offer defines an item, quantity, and coin
price. Sell vanilla items or items from installed mods such as Ars Nouveau,
Iron's Spells 'n Spellbooks, and Occultism. You can also set per-item prices
for MineColonies supplies.

**Minecraft 1.21.1 · NeoForge**
JEI, MineColonies, and War 'N Taxes integrations are optional.

## Using the Kiosk

The **Shop** and **Buildings** tabs list offers in rows. Select an item, set
the quantity, and choose **Add to cart**. The **Cart** tab lets you review the
total, remove individual lines, and pay for the entire cart at once. All
items from checkout go to your private queue in that Kiosk's chute. Use
**Wallet** to deposit, withdraw, or view transaction history.

## Kiosk configuration

In Minecraft, open **Mods → Onion's Shop Coins → Config** to edit the local
settings. Dedicated servers read `config/onionsshopcoins/settings.json` from
the server instance. The mod creates this file on first launch and imports
previous JSON or TOML settings when upgrading. Imported source files are
archived under `config/onionsshopcoins/legacy-backup/`.

**Shop Offers**, **MineColonies**, and **Bounty Board** are grouped in the same
file. Use item IDs for entries from Minecraft or installed mods.

```json
{
  "Shop Offers": [
    { "Item": "minecraft:torch", "Items per Purchase": 16, "Coin Price": 8 },
    { "Item": "ars_nouveau:source_gem", "Items per Purchase": 4, "Coin Price": 12 }
  ],
  "MineColonies": {
    "Enable Building Orders": true,
    "Price per Item": {
      "minecraft:iron_ingot": 5,
      "minecraft:netherite_block": 0
    }
  }
}
```

The [ready-to-copy example config](examples/onionsshopcoins.json) includes Source Gems, Arcane Essence, and Spirit Attuned Gems.

**Coin Price** is the total for one shop purchase. **Price per Item** sets
colony material prices individually. Defaults are priced at about 40% of
their previous values, with a one-coin minimum. Explicit overrides use the
configured price. Zero removes a material from sale.
Reopen the Kiosk after editing. The mod keeps the last valid settings if a
manual edit contains errors.

## Coin Pouch and History

Craft a Coin Pouch from leather and string. Carry it in your main inventory
or offhand to pick up physical coins automatically. **Deposit coins** empties
your pouches into your balance along with loose inventory coins.

**History** shows your 64 most recent Kiosk transactions. New purchases list
their chute location and track how many items are pending, collected, or
stocked at the colony warehouse. Direct builder orders record delivery to
the hut. Warehouse tracking ends when supplies enter the warehouse.

## Bounty Board

Vanilla villages, Epic Structures: Villages replacements, and ChoiceTheorem's
Overhauled Village settlements can get an assembled Bounty Board when nearby
chunks load, including in existing worlds. The mod looks for clear ground
near the town center or in an open courtyard and records successful placements
so broken boards stay broken.

Craft six Bounty Board blocks from planks, sticks, and paper. Place the six
blocks facing the same way and add two wooden fences under the outer columns.

```text
Front view
[Board] [Board] [Board]
[Board] [Board] [Board]
[Fence]         [Fence]
```

Right-click the board to browse its eight daily requests. Any board can
offer these requests. A board inside a MineColonies colony can also show
material requests from loaded builders with active work orders.

The board opens on **One-Time Bounties**. Select **Firewood** and turn in
12 oak logs at any assembled board for eight bread, an iron axe, a compass,
and two 10-value coin items. Each player can complete
each bounty ID once. Daily and colony requests are under **Repeatable Bounties**.

Pack authors can edit **Mods → Onion's Shop Coins → Config → Quests**
or change **One-Time Bounties** and **Repeatable Bounties** under **Bounty Board** in
`config/onionsshopcoins/settings.json`. For example, add this entry after
Firewood to unlock a second quest once the player completes it.

```json
{
  "ID": "onionsshopcoins:carpentry",
  "Title": "Carpentry Supplies",
  "Item": "minecraft:oak_planks",
  "Quantity": 32,
  "Item Rewards": [
    { "Item": "onionsshopcoins:coin_value_ten", "Count": 2 },
    { "Item": "minecraft:bread", "Count": 3 }
  ],
  "Dependencies": ["onionsshopcoins:firewood"]
}
```

Use `"Dependencies": []` for a quest available from the start. If you list
several dependencies, the player must complete all of them. Keep IDs stable
when changing a quest's title or reward so players retain their progress.
Repeatable entries use the same item reward format and rotate through the
daily pool. The board puts rewards into the player's inventory. If the full
reward won't fit after handing over the supplies, the player keeps the supplies.

For daily requests, bring the supplies back to the same board and choose
**Accepted → Turn in**. For a MineColonies request, sneak-right-click the
colonist named on the posting. The materials go into their builder's hut.
The daily list refreshes each Minecraft day. Configured bounties award items.
MineColonies requests credit your Kiosk balance. Both appear in **History**.

To post a request for other players, open the board and select **Player Jobs →
New bounty**, then drag an item from JEI into the item slot. You can also hold
an example in your main hand when opening the board. Set the quantity and total
reward. The sample stays in your inventory, and the reward comes out of your
Kiosk balance immediately.

Players can fill the request at any assembled board using **Turn in items**.
The items must match the sample, including enchantments and other item data.
The supplier gets the coins immediately. Use **Collect items** to pick up the
delivery, or **Cancel and refund** to take back the reward before fulfillment.
Player bounties persist across Minecraft days and server restarts.

Use the **Bounty Board** section in `config/onionsshopcoins/settings.json` to
change the defaults:

```json
{
  "Bounty Board": {
    "Enable MineColonies Requests": true,
    "Deliver Colony Requests to Colonists": true
  }
}
```

Set **Enable MineColonies Requests** to `false` to stop new colony postings.
Set **Deliver Colony Requests to Colonists** to `false` to turn them in at the
board instead. Daily requests use the board in either case.

Left-click a Bounty Board or Kiosk part in JEI, or press **R** while hovering
over it, then select the assembly category to see its rotatable 3D preview.
