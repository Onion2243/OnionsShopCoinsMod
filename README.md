# Onion's Shop Coins


Build a Kiosk Machine, deposit your coins, and browse a vending-style shop. Pick
how many sets you want, add them to your cart, and collect your purchases from the
output chute. Each player has a private balance shared across kiosks in the same
world.

## What you can do

- **Use six coin denominations** from $1 to $200. Deposit physical coins or
  withdraw them from your balance.
- **Build a six-block Kiosk Machine** with four bases, a terminal, and an output
  chute. Ponder walks through assembly, purchases, and colony deliveries.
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

Ponder 1.0.81 or newer is required on the client. Create, JEI, and the other
integration mods are optional. If your pack doesn't already bundle a compatible
Ponder version, install [Ponder for NeoForge 1.21.1](https://maven.createmod.net/net/createmod/ponder/ponder-neoforge/1.0.81%2Bmc1.21.1/)
and [Flywheel for NeoForge 1.21.1](https://maven.createmod.net/dev/engine-room/flywheel/flywheel-neoforge-1.21.1/1.0.4/).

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
    { "Item": "minecraft:torch", "Items per Purchase": 16, "Coin Price": 8, "Daily Purchase Limit": 64 },
    { "Item": "ars_nouveau:source_gem", "Items per Purchase": 4, "Coin Price": 12, "Daily Purchase Limit": 0 }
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

**Coin Price** is the total for one shop purchase. **Daily Purchase Limit** counts
individual items bought by each player across Kiosks in an overworld day. Use `0`
for unlimited purchases. The torch example allows four sets of 16 per day.
Set **Daily Shop Purchase Limit** at the top level to cap the total items each
player buys across all regular Shop offers in one overworld day. Both limits
apply when set. A Shop-wide limit of `0` is unlimited.
**Price per Item** sets
colony material prices individually. Defaults are priced at about 40% of
their previous values, with a one-coin minimum. Explicit overrides use the
configured price. Zero removes a material from sale.
Reopen the Kiosk after editing. The mod keeps the last valid settings if a
manual edit contains errors.

## Traveling Merchants

Open **Merchant** at an assembled Kiosk to see the current visitor and their
stock. The Trail Supplier and Arcane Trader alternate every three overworld days
by default. Stock is shared across Kiosks and players, and it resets when a new
visit begins. Merchant offers use the regular cart and output chute. If a visit
ends while items are in the cart, remove the expired offers before checking out.

Pack makers can edit **Mods → Onion's Shop Coins → Config → Merchants** or the
**Traveling Merchants** section of `config/onionsshopcoins/settings.json`.
The example config includes both merchant profiles. **Days per Visit** controls
the duration. **Stock per Visit** counts individual items, with `0` for
unlimited stock. Set **Rotation** to `[]` to disable merchant offers.

## Kiosk Buyback

Add entries under **Buyback Offers** in `config/onionsshopcoins/settings.json`,
or open **Mods → Onion's Shop Coins → Config → Buyback** and paste the array.
The default file includes the two offers below. Use an empty array to disable Buyback.

```json
[
  { "Item": "minecraft:wheat", "Coins per Item": 2, "Daily Sell Limit": 32 },
  { "Item": "minecraft:rotten_flesh", "Coins per Item": 1, "Daily Sell Limit": 0 }
]
```

Players select an item and quantity in the Kiosk's **Buyback** tab. The Kiosk
takes matching items from the main inventory, deposits coins into the player's
balance, and adds a wallet history entry. Offers accept the item's default
components. Sell limits count individual items per player across Kiosks, reset
each overworld day, and are unlimited at `0`.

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
The default daily rotation includes six single-item contracts and two higher-paying
bundles. To make a bundle, replace `"Item"` and `"Quantity"` with a `"Requirements"`
array containing up to six distinct items. Add an entry like this to **Repeatable Bounties**.

```json
{
  "ID": "onionsshopcoins:camp_supplies",
  "Title": "Camp Supplies",
  "Requirements": [
    { "Item": "minecraft:torch", "Quantity": 32 },
    { "Item": "minecraft:bread", "Quantity": 12 }
  ],
  "Coin Rewards": 120
}
```

Use the pin button next to a bounty to track up to two at a time. The HUD shows
what you have in your inventory and how much is already deposited or delivered.
Hover over an item icon on the board to see its name and quantity. The board
puts item rewards into the player's inventory. If the full
reward won't fit after handing over the supplies, the player keeps the supplies.
You can use `"Coin Rewards": 40` to deposit 40 coins directly into the player's
Kiosk balance. A quest may specify item rewards, coin rewards, or both.

### Automating daily bounties

In **Repeatable Bounties**, turn on **Auto-accept** at the board you want to
use. Put a barrel directly below the middle block of the lower board row,
between the two fence posts, and feed it with hoppers. The board accepts its
daily supply requests and takes each complete batch from the barrel while
the board is loaded. One player can run automation at each board.

For Ars Nouveau, set an assembled Bounty Board block as the Starbuncle's
delivery destination with the Dominion Wand. With **Auto-accept** on and an
input container below the board, it accepts only the items and quantities
still needed. You can also have the Starbuncle deliver straight to the barrel.

For Occultism, put a linked **Stable Wormhole** between the fence posts in
place of the barrel. The board pulls matching supplies from the linked
dimensional storage while its controller is loaded. Use a storage network
you intend to supply bounties from.

For couriers, put a MineColonies **Postbox** in that same spot, then click
**Request supplies**. The board submits the missing quantities as native
Postbox requests, allowing couriers to deliver them through MineColonies.
Existing matching Postbox requests count toward the total.

For Create, put a Stock Link connected to your logistics network adjacent to
the input container. Set up a package receiver and unpackager feeding that
container, using address `bounty-X-Y-Z`, where X, Y, and Z are the coordinates
of the middle block in the board's lower row. Keep the receiving container
off the network's advertised stock. Click **Request supplies** to dispatch
the missing items. The board sends at most one Create order per Minecraft day
to avoid repeating shipments that are still in transit.

Hold **W** over a Stock Link or Stock Ticker to open the Create bounty setup
guide. Check required items and quantities in **Repeatable Bounties** and use
a Stock Ticker on the same network to check available stock.

Automated turn-ins deposit coin rewards and the face value of physical coin
rewards into your Kiosk balance. Use **Rewards** at that board to collect
other items. Requests posted by players and by individual colonists still
use their own delivery rules.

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

To enable PvP bounties, turn on **Enable PvP Bounties** under **Bounty Board**
in the Mods config or in the server's settings JSON. Open **Player Jobs →
PvP Bounties**, select a player from the online list, and set a coin reward. The
board holds that reward until a different player defeats the target in PvP.
The poster and target cannot collect the payout. After payout, the target
cannot receive a new bounty for 30 real-time minutes. Unfilled listings
can be canceled for a refund, even after the feature is switched off.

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

Hover over a Bounty Board or any Kiosk part and hold **W** (the default Ponder
key) to watch its assembly and setup. Integration scenes appear when their
respective mods are installed.
