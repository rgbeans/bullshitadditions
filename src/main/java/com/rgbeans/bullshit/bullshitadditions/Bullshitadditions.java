package com.rgbeans.bullshit.bullshitadditions;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.io.FileWriter;
import java.io.IOException;

import com.rgbeans.bullshit.bullshitadditions.GameplaySettings.Setting;
import static com.rgbeans.bullshit.bullshitadditions.GameplaySettings.Setting.*;

public final class Bullshitadditions extends JavaPlugin {

    private RecipeGui recipeGui;
    private PlayerDataManager playerDataManager;
    private TransmutationTable transmutationTable;
    private EnergyCondenser energyCondenser;
    private MinecartListener minecartListener;
    private GameplaySettings settings;
    private ConfigMenu configMenu;
    private GravityGunListener gravityGunListener;
    private HerobrineSightings herobrine;
    private Upper upper;
    private boolean showingEmc;
    private final Map<UUID, int[]> lastAmmoCounts = new HashMap<>();

    @Override
    public void onEnable() {
        registerRecipes();
        EMCEngine.init(getDataFolder());
        EMCEngine.recalculate(getLogger());

        registerTransmutableItems();

        settings = new GameplaySettings(this);
        settings.migrate();
        configMenu = new ConfigMenu(settings, this::settingChanged, getLogger());
        playerDataManager = new PlayerDataManager(this);
        transmutationTable = new TransmutationTable(this, playerDataManager);
        recipeGui = new RecipeGui(this);
        energyCondenser = new EnergyCondenser(this);
        BlockMachines blockMachines = new BlockMachines(this);
        getServer().getPluginManager().registerEvents(blockMachines, this);
        blockMachines.start();
        upper = new Upper(this);
        getServer().getPluginManager().registerEvents(upper, this);
        upper.start();
        getServer().getPluginManager().registerEvents(new Elevator(this), this);
        getServer().getPluginManager().registerEvents(new TransmutationTablet(transmutationTable), this);
        getServer().getPluginManager().registerEvents(new SchematicWand(this, playerDataManager), this);

        getServer().getPluginManager().registerEvents(new GunListener(), this);
        getServer().getPluginManager().registerEvents(new RifleListener(), this);
        getServer().getPluginManager().registerEvents(new MyBlickyListener(), this);
        gravityGunListener = new GravityGunListener(this, settings);
        getServer().getPluginManager().registerEvents(gravityGunListener, this);
        getServer().getPluginManager().registerEvents(configMenu, this);
        herobrine = new HerobrineSightings(this, settings);
        minecartListener = new MinecartListener(MinecartListener.VANILLA_MAX_SPEED * settings.get(MINECART_SPEED));
        getServer().getPluginManager().registerEvents(minecartListener, this);
        minecartListener.applyToLoaded(getServer());
        getServer().getPluginManager().registerEvents(new HeavyStickListener(), this);
        getServer().getPluginManager().registerEvents(new TargetDummyListener(), this);
        getServer().getPluginManager().registerEvents(new AmmoBoxListener(), this);
        getServer().getPluginManager().registerEvents(recipeGui, this);
        getServer().getPluginManager().registerEvents(transmutationTable, this);
        getServer().getPluginManager().registerEvents(new TransmutationBlock(transmutationTable), this);
        getServer().getPluginManager().registerEvents(energyCondenser, this);

        energyCondenser.startProcessing();

        getServer().getScheduler().runTaskTimer(this, this::updateAmmoScoreboards, 0L, 20L);
        getServer().getScheduler().runTaskTimer(this, this::updateEmcTabList, 0L, 100L);

        getLogger().info("Bullshit Additions enabled!");
    }

    @Override
    public void onDisable() {
        if (upper != null) upper.stop();
        if (gravityGunListener != null) gravityGunListener.releaseAll();
        if (herobrine != null) herobrine.clear();
        if (playerDataManager != null) playerDataManager.saveAll();
        getLogger().info("Bullshit Additions disabled!");
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String name = command.getName().toLowerCase();

        if (name.equals("bsconfig")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("This command opens an in-game menu.");
                return true;
            }
            if (!player.hasPermission(ConfigMenu.PERMISSION)) return true;
            configMenu.open(player);
            return true;
        }

        if (name.equals("ironbargun")) {
            return giveItem(sender, Pistol.create(), "Pistol");
        }

        if (name.equals("pistol")) {
            return giveItem(sender, Pistol.create(), "Pistol");
        }

        if (name.equals("targetdummy")) {
            return giveItem(sender, TargetDummyItem.create(), "Target Dummy");
        }

        if (name.equals("heavystick")) {
            return giveItem(sender, HeavyStick.create(), "Heavy Stick");
        }

        if (name.equals("ammobox")) {
            return giveItem(sender, AmmoBox.create(), "Ammo Box");
        }

        if (name.equals("rifle")) {
            return giveItem(sender, Rifle.create(), "Rifle");
        }

        if (name.equals("myblicky")) {
            return giveItem(sender, MyBlicky.create(), "my blicky");
        }

        if (name.equals("gravitygun")) {
            return giveItem(sender, GravityGun.create(), "Gravity Gun");
        }

        if (name.equals("minecartspeed")) {
            return handleMinecartSpeed(sender, args);
        }

        if (name.equals("recipes")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Only players can use this command.");
                return true;
            }
            recipeGui.open(player);
            return true;
        }

        if (name.equals("transmute")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Only players can use this command.");
                return true;
            }
            transmutationTable.open(player);
            return true;
        }

        if (name.equals("transmutationtable")) {
            return giveItem(sender, TransmutationBlock.createItem(), "Transmutation Table");
        }

        if (name.equals("elevator")) {
            return giveItem(sender, Elevator.createItem(), "Elevator");
        }

        if (name.equals("upper")) {
            return giveItem(sender, Upper.createItem(), "Upper");
        }

        if (name.equals("blockplacer")) {
            return giveItem(sender, BlockMachines.createItem(BlockMachines.Kind.PLACER), "Block Placer");
        }

        if (name.equals("blockbreaker")) {
            return giveItem(sender, BlockMachines.createItem(BlockMachines.Kind.BREAKER), "Block Breaker");
        }

        if (name.equals("energycondenser")) {
            return giveItem(sender, EnergyCondenser.createItem(), "Energy Condenser");
        }

        if (name.equals("graymatter")) {
            return giveItem(sender, GrayMatter.create(), "Gray Matter");
        }

        if (name.equals("emc")) {
            return handleEmc(sender, args);
        }

        return false;
    }

    @Override
    public java.util.List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (command.getName().equalsIgnoreCase("minecartspeed")) {
            if (args.length == 1) {
                return java.util.List.of("1", "2", "4", "8", "16").stream()
                        .filter(s -> s.startsWith(args[0]))
                        .toList();
            }
            return java.util.List.of();
        }

        if (!command.getName().equalsIgnoreCase("emc")) return super.onTabComplete(sender, command, alias, args);

        if (args.length == 1) {
            return java.util.List.of("get", "add", "remove", "reload", "list", "listempty", "set", "trace", "missingroots").stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase()))
                    .toList();
        }
        return java.util.List.of();
    }

    private boolean handleEmc(CommandSender sender, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase() : "";

        switch (sub) {
            case "get" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Only players can use this command.");
                    return true;
                }
                double emc = playerDataManager.get(player.getUniqueId()).emc();
                sender.sendMessage("§6Your EMC: §f" + EMCEngine.formatEmc(emc));
                return true;
            }
            case "add" -> {
                if (!sender.isOp()) {
                    sender.sendMessage("§cYou must be an operator to use this command.");
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Only players can use this command.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /emc add <amount>");
                    return true;
                }
                try {
                    double amount = Double.parseDouble(args[1]);
                    playerDataManager.get(player.getUniqueId()).addEmc(amount);
                    sender.sendMessage("§aAdded " + EMCEngine.formatEmc(amount) + " EMC. Balance: " + EMCEngine.formatEmc(playerDataManager.get(player.getUniqueId()).emc()));
                } catch (NumberFormatException e) {
                    sender.sendMessage("§cInvalid number: " + args[1]);
                }
                return true;
            }
            case "remove" -> {
                if (!sender.isOp()) {
                    sender.sendMessage("§cYou must be an operator to use this command.");
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Only players can use this command.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /emc remove <amount>");
                    return true;
                }
                try {
                    double amount = Double.parseDouble(args[1]);
                    PlayerData data = playerDataManager.get(player.getUniqueId());
                    if (!data.spendEmc(amount)) {
                        sender.sendMessage("§cNot enough EMC! You have " + EMCEngine.formatEmc(data.emc()));
                        return true;
                    }
                    sender.sendMessage("§aRemoved " + EMCEngine.formatEmc(amount) + " EMC. Balance: " + EMCEngine.formatEmc(data.emc()));
                } catch (NumberFormatException e) {
                    sender.sendMessage("§cInvalid number: " + args[1]);
                }
                return true;
            }
            case "reload" -> {
                EMCEngine.recalculate(getLogger());
                sender.sendMessage("§aEMC reloaded. " + EMCEngine.size() + " items mapped.");
                return true;
            }
            case "list" -> {
                java.util.Map<Material, Long> vals = EMCEngine.getAll();
                StringBuilder sb = new StringBuilder("=== EMC Values (").append(vals.size()).append(" items) ===\n");
                vals.entrySet().stream().sorted(Map.Entry.comparingByValue())
                        .forEach(e -> sb.append(e.getKey().name()).append(" = ").append(e.getValue()).append("\n"));
                writeToFile("emc_list.txt", sb.toString());
                sender.sendMessage("§aWrote " + vals.size() + " values to emc_list.txt");
                return true;
            }
            case "trace" -> {
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /emc trace <material>");
                    return true;
                }
                Material mat = Material.getMaterial(args[1].toUpperCase());
                if (mat == null) {
                    sender.sendMessage("§cUnknown material: " + args[1]);
                    return true;
                }
                String result = EMCEngine.traceRecipes(mat);
                sender.sendMessage(result);
                return true;
            }
            case "missingroots" -> {
                String result = EMCEngine.traceMissingRoots();
                writeToFile("emc_missingroots.txt", result);
                sender.sendMessage("§aWrote missing-item root analysis to emc_missingroots.txt");
                return true;
            }
            case "listempty" -> {
                java.util.List<Material> empty = new java.util.ArrayList<>();
                for (Material mat : Material.values()) {
                    if (!mat.isItem() || EMCEngine.has(mat)) continue;
                    String name = mat.name();
                    if (name.contains("SPAWN_EGG") || name.contains("POTTERY_SHERD") || name.contains("BANNER_PATTERN")) continue;
                    empty.add(mat);
                }
                StringBuilder sb = new StringBuilder("=== Missing EMC (").append(empty.size()).append(" items) ===\n");
                empty.forEach(m -> sb.append(m.name()).append("\n"));
                writeToFile("emc_listempty.txt", sb.toString());
                sender.sendMessage("§aWrote " + empty.size() + " items to emc_listempty.txt");
                return true;
            }
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage("Only players can use this command.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("§cUsage: /emc set <value>");
                    return true;
                }
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held.getType().isAir()) {
                    sender.sendMessage("§cYou must hold an item in your hand.");
                    return true;
                }
                try {
                    long value = Long.parseLong(args[1]);
                    EMCEngine.addBaseValue(held.getType(), value);
                    sender.sendMessage("§aSet " + held.getType().name() + " base EMC = " + value + ". Run /emc reload.");
                } catch (NumberFormatException e) {
                    sender.sendMessage("§cInvalid number: " + args[1]);
                }
                return true;
            }
            default -> {
                sender.sendMessage("§cUse /emc get | add <n> | remove <n> | reload | list | listempty | set <value> | trace <mat> | missingroots");
                return true;
            }
        }
    }

    private boolean giveItem(CommandSender sender, ItemStack item, String displayName) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }

        player.getInventory().addItem(item);
        player.sendMessage("§aHere's your " + displayName + "!");
        return true;
    }

    private void registerBlockMachineRecipe(BlockMachines.Kind kind, String key, Material mechanism) {
        ItemStack result = BlockMachines.createItem(kind);
        ShapedRecipe recipe = new ShapedRecipe(new NamespacedKey(this, key), result);
        recipe.shape("IRI", "RMR", "IPI");
        recipe.setIngredient('I', Material.IRON_INGOT);
        recipe.setIngredient('R', Material.REDSTONE);
        recipe.setIngredient('M', kind.material);
        recipe.setIngredient('P', mechanism);
        getServer().addRecipe(recipe);
        RecipeRegistry.register(new RecipeInfo(kind.title, result, new ItemStack[]{
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.REDSTONE), new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.REDSTONE), new ItemStack(kind.material), new ItemStack(Material.REDSTONE),
                new ItemStack(Material.IRON_INGOT), new ItemStack(mechanism), new ItemStack(Material.IRON_INGOT)
        }));
    }

    private void registerRecipes() {
        ItemStack tablet = TransmutationTablet.createItem();
        ItemStack shell = new ItemStack(Material.SHULKER_SHELL);
        ItemStack rod = new ItemStack(Material.BREEZE_ROD);
        ItemStack endRod = new ItemStack(Material.END_ROD);
        ItemStack conduit = new ItemStack(Material.CONDUIT);
        ItemStack grayMatter = GrayMatter.create();

        ShapedRecipe tabletRecipe = new ShapedRecipe(TransmutationTablet.KEY, tablet);
        tabletRecipe.shape("SES", "RGR", "SCS");
        tabletRecipe.setIngredient('S', Material.SHULKER_SHELL);
        tabletRecipe.setIngredient('E', Material.END_ROD);
        tabletRecipe.setIngredient('R', Material.BREEZE_ROD);
        tabletRecipe.setIngredient('G', new RecipeChoice.ExactChoice(grayMatter));
        tabletRecipe.setIngredient('C', Material.CONDUIT);
        getServer().addRecipe(tabletRecipe);
        RecipeRegistry.register(new RecipeInfo("Transmutation Tablet", tablet, new ItemStack[]{
                shell, endRod, shell, rod, grayMatter, rod, shell, conduit, shell
        }));

        ItemStack wand = SchematicWand.createItem();
        ShapedRecipe wandRecipe = new ShapedRecipe(SchematicWand.KEY, wand);
        wandRecipe.shape("  G", " R ", "R  ");
        wandRecipe.setIngredient('G', new RecipeChoice.ExactChoice(grayMatter));
        wandRecipe.setIngredient('R', Material.BREEZE_ROD);
        getServer().addRecipe(wandRecipe);
        RecipeRegistry.register(new RecipeInfo("Schematic Wand", wand, new ItemStack[]{
                null, null, grayMatter, null, rod, null, rod, null, null
        }));

        ItemStack elevatorItem = Elevator.createItem();
        ShapedRecipe elevatorRecipe = new ShapedRecipe(Elevator.KEY, elevatorItem);
        elevatorRecipe.shape("WWW", "WEW", "WWW");
        elevatorRecipe.setIngredient('W', Elevator.MATERIAL);
        elevatorRecipe.setIngredient('E', Material.ENDER_PEARL);
        getServer().addRecipe(elevatorRecipe);
        ItemStack[] elevatorIngredients = new ItemStack[9];
        java.util.Arrays.setAll(elevatorIngredients,
                slot -> new ItemStack(slot == 4 ? Material.ENDER_PEARL : Elevator.MATERIAL));
        RecipeRegistry.register(new RecipeInfo("Elevator", elevatorItem, elevatorIngredients));

        ItemStack upperItem = Upper.createItem();
        ShapedRecipe upperRecipe = new ShapedRecipe(new NamespacedKey(this, "upper"), upperItem);
        upperRecipe.shape(" C ", "CHC", " P ");
        upperRecipe.setIngredient('C', Material.COPPER_INGOT);
        upperRecipe.setIngredient('H', Material.HOPPER);
        upperRecipe.setIngredient('P', Material.PISTON);
        getServer().addRecipe(upperRecipe);
        RecipeRegistry.register(new RecipeInfo("Upper", upperItem, new ItemStack[]{
                null, new ItemStack(Material.COPPER_INGOT), null,
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.HOPPER), new ItemStack(Material.COPPER_INGOT),
                null, new ItemStack(Material.PISTON), null
        }));

        registerBlockMachineRecipe(BlockMachines.Kind.PLACER, "block_placer", Material.PISTON);
        registerBlockMachineRecipe(BlockMachines.Kind.BREAKER, "block_breaker", Material.DIAMOND_PICKAXE);

        ItemStack[] pistolIngredients = new ItemStack[9];
        pistolIngredients[1] = new ItemStack(Material.IRON_NUGGET);
        pistolIngredients[3] = new ItemStack(Material.IRON_NUGGET);
        pistolIngredients[4] = new ItemStack(Material.IRON_HOE);
        pistolIngredients[5] = new ItemStack(Material.IRON_NUGGET);
        pistolIngredients[7] = new ItemStack(Material.IRON_NUGGET);

        ShapedRecipe pistolRecipe = new ShapedRecipe(
                new NamespacedKey(this, "pistol"),
                Pistol.create()
        );
        pistolRecipe.shape(" I ", "IHI", " I ");
        pistolRecipe.setIngredient('I', Material.IRON_NUGGET);
        pistolRecipe.setIngredient('H', Material.IRON_HOE);
        getServer().addRecipe(pistolRecipe);
        RecipeRegistry.register(new RecipeInfo("Pistol", Pistol.create(), pistolIngredients));

        ItemStack[] dummyIngredients = new ItemStack[9];
        dummyIngredients[1] = new ItemStack(Material.HAY_BLOCK);
        dummyIngredients[3] = new ItemStack(Material.HAY_BLOCK);
        dummyIngredients[4] = new ItemStack(Material.TARGET);
        dummyIngredients[5] = new ItemStack(Material.HAY_BLOCK);
        dummyIngredients[7] = new ItemStack(Material.HAY_BLOCK);

        ShapedRecipe dummyRecipe = new ShapedRecipe(
                new NamespacedKey(this, "target_dummy"),
                TargetDummyItem.create()
        );
        dummyRecipe.shape(" H ", "HTH", " H ");
        dummyRecipe.setIngredient('H', Material.HAY_BLOCK);
        dummyRecipe.setIngredient('T', Material.TARGET);
        getServer().addRecipe(dummyRecipe);
        RecipeRegistry.register(new RecipeInfo("Target Dummy", TargetDummyItem.create(), dummyIngredients));

        ItemStack[] heavyStickIngredients = new ItemStack[9];
        heavyStickIngredients[1] = new ItemStack(Material.IRON_INGOT);
        heavyStickIngredients[4] = new ItemStack(Material.IRON_INGOT);

        ShapedRecipe heavyStickRecipe = new ShapedRecipe(
                new NamespacedKey(this, "heavy_stick"),
                HeavyStick.create()
        );
        heavyStickRecipe.shape("I", "I");
        heavyStickRecipe.setIngredient('I', Material.IRON_INGOT);
        getServer().addRecipe(heavyStickRecipe);
        RecipeRegistry.register(new RecipeInfo("Heavy Stick", HeavyStick.create(), heavyStickIngredients));

        ItemStack stickyPiston1 = new ItemStack(Material.STICKY_PISTON);
        ShapelessRecipe honeyBottleRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "sticky_piston_honey_bottle"),
                stickyPiston1
        );
        honeyBottleRecipe.addIngredient(Material.PISTON);
        honeyBottleRecipe.addIngredient(Material.HONEY_BOTTLE);
        getServer().addRecipe(honeyBottleRecipe);

        ItemStack[] honeyBottleDisplay = new ItemStack[9];
        honeyBottleDisplay[0] = new ItemStack(Material.PISTON);
        honeyBottleDisplay[1] = new ItemStack(Material.HONEY_BOTTLE);
        RecipeRegistry.register(new RecipeInfo("Sticky Piston - Honey Bottle", stickyPiston1.clone(), honeyBottleDisplay));

        ItemStack stickyPiston4 = new ItemStack(Material.STICKY_PISTON, 4);
        ShapelessRecipe honeyBlockRecipe = new ShapelessRecipe(
                new NamespacedKey(this, "sticky_piston_honey_block"),
                stickyPiston4
        );
        honeyBlockRecipe.addIngredient(Material.HONEY_BLOCK);
        honeyBlockRecipe.addIngredient(4, Material.PISTON);
        getServer().addRecipe(honeyBlockRecipe);

        ItemStack[] honeyBlockDisplay = new ItemStack[9];
        honeyBlockDisplay[0] = new ItemStack(Material.HONEY_BLOCK);
        honeyBlockDisplay[1] = new ItemStack(Material.PISTON);
        honeyBlockDisplay[2] = new ItemStack(Material.PISTON);
        honeyBlockDisplay[3] = new ItemStack(Material.PISTON);
        honeyBlockDisplay[4] = new ItemStack(Material.PISTON);
        RecipeRegistry.register(new RecipeInfo("Sticky Piston - Honey Block", stickyPiston4.clone(), honeyBlockDisplay));

        ItemStack[] ammoBoxIngredients = new ItemStack[9];
        ammoBoxIngredients[0] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[1] = new ItemStack(Material.BUNDLE);
        ammoBoxIngredients[2] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[3] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[4] = new ItemStack(Material.CHEST);
        ammoBoxIngredients[5] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[6] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[7] = new ItemStack(Material.IRON_BLOCK);
        ammoBoxIngredients[8] = new ItemStack(Material.IRON_BLOCK);

        ShapedRecipe ammoBoxRecipe = new ShapedRecipe(
                new NamespacedKey(this, "ammo_box"),
                AmmoBox.create()
        );
        ammoBoxRecipe.shape("IBI", "ICI", "III");
        ammoBoxRecipe.setIngredient('I', Material.IRON_BLOCK);
        ammoBoxRecipe.setIngredient('B', Material.BUNDLE);
        ammoBoxRecipe.setIngredient('C', Material.CHEST);
        getServer().addRecipe(ammoBoxRecipe);
        RecipeRegistry.register(new RecipeInfo("Ammo Box", AmmoBox.create(), ammoBoxIngredients));

        ItemStack[] rifleIngredients = new ItemStack[9];
        rifleIngredients[0] = new ItemStack(Material.IRON_INGOT);
        rifleIngredients[1] = new ItemStack(Material.IRON_BLOCK);
        rifleIngredients[2] = new ItemStack(Material.IRON_INGOT);
        rifleIngredients[3] = new ItemStack(Material.IRON_BLOCK);
        rifleIngredients[4] = new ItemStack(Material.IRON_HOE);
        rifleIngredients[5] = new ItemStack(Material.IRON_BLOCK);
        rifleIngredients[6] = new ItemStack(Material.IRON_INGOT);
        rifleIngredients[7] = new ItemStack(Material.IRON_BLOCK);
        rifleIngredients[8] = new ItemStack(Material.IRON_INGOT);

        ShapedRecipe rifleRecipe = new ShapedRecipe(
                new NamespacedKey(this, "rifle"),
                Rifle.create()
        );
        rifleRecipe.shape("IBI", "BHB", "IBI");
        rifleRecipe.setIngredient('I', Material.IRON_INGOT);
        rifleRecipe.setIngredient('B', Material.IRON_BLOCK);
        rifleRecipe.setIngredient('H', Material.IRON_HOE);
        getServer().addRecipe(rifleRecipe);
        RecipeRegistry.register(new RecipeInfo("Rifle", Rifle.create(), rifleIngredients));

        ItemStack[] blickyIngredients = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            blickyIngredients[i] = (i == 4)
                    ? new ItemStack(Material.IRON_HOE)
                    : new ItemStack(Material.GOLD_BLOCK);
        }

        ShapedRecipe blickyRecipe = new ShapedRecipe(
                new NamespacedKey(this, "my_blicky"),
                MyBlicky.create()
        );
        blickyRecipe.shape("GGG", "GHG", "GGG");
        blickyRecipe.setIngredient('G', Material.GOLD_BLOCK);
        blickyRecipe.setIngredient('H', Material.IRON_HOE);
        getServer().addRecipe(blickyRecipe);
        RecipeRegistry.register(new RecipeInfo("my blicky", MyBlicky.create(), blickyIngredients));

        ItemStack[] gravityGunIngredients = new ItemStack[9];
        gravityGunIngredients[0] = new ItemStack(Material.NETHERITE_INGOT);
        gravityGunIngredients[1] = new ItemStack(Material.WIND_CHARGE);
        gravityGunIngredients[2] = new ItemStack(Material.NETHERITE_INGOT);
        gravityGunIngredients[3] = new ItemStack(Material.WIND_CHARGE);
        gravityGunIngredients[4] = new ItemStack(Material.IRON_HOE);
        gravityGunIngredients[5] = new ItemStack(Material.WIND_CHARGE);
        gravityGunIngredients[6] = new ItemStack(Material.NETHERITE_INGOT);
        gravityGunIngredients[7] = new ItemStack(Material.WIND_CHARGE);
        gravityGunIngredients[8] = new ItemStack(Material.NETHERITE_INGOT);

        ShapedRecipe gravityGunRecipe = new ShapedRecipe(
                new NamespacedKey(this, "gravity_gun"),
                GravityGun.create()
        );
        gravityGunRecipe.shape("NWN", "WHW", "NWN");
        gravityGunRecipe.setIngredient('N', Material.NETHERITE_INGOT);
        gravityGunRecipe.setIngredient('W', Material.WIND_CHARGE);
        gravityGunRecipe.setIngredient('H', Material.IRON_HOE);
        getServer().addRecipe(gravityGunRecipe);
        RecipeRegistry.register(new RecipeInfo("Gravity Gun", GravityGun.create(), gravityGunIngredients));

        ShapedRecipe transmutationRecipe = new ShapedRecipe(
                new NamespacedKey(this, "transmutation_table"),
                TransmutationBlock.createItem()
        );
        transmutationRecipe.shape("NRN", "RSR", "NRN");
        transmutationRecipe.setIngredient('N', Material.NETHERITE_INGOT);
        transmutationRecipe.setIngredient('R', Material.REDSTONE);
        transmutationRecipe.setIngredient('S', Material.POLISHED_BLACKSTONE_SLAB);
        getServer().addRecipe(transmutationRecipe);

        ItemStack[] transIngredients = new ItemStack[9];
        transIngredients[0] = new ItemStack(Material.NETHERITE_INGOT);
        transIngredients[2] = new ItemStack(Material.NETHERITE_INGOT);
        transIngredients[4] = new ItemStack(Material.POLISHED_BLACKSTONE_SLAB);
        transIngredients[6] = new ItemStack(Material.NETHERITE_INGOT);
        transIngredients[8] = new ItemStack(Material.NETHERITE_INGOT);
        transIngredients[1] = new ItemStack(Material.REDSTONE);
        transIngredients[3] = new ItemStack(Material.REDSTONE);
        transIngredients[5] = new ItemStack(Material.REDSTONE);
        transIngredients[7] = new ItemStack(Material.REDSTONE);
        RecipeRegistry.register(new RecipeInfo("Transmutation Table", TransmutationBlock.createItem(), transIngredients));

        ShapedRecipe condenserRecipe = new ShapedRecipe(
                new NamespacedKey(this, "energy_condenser"),
                EnergyCondenser.createItem()
        );
        condenserRecipe.shape("ODO", "DTD", "ODO");
        condenserRecipe.setIngredient('O', Material.OBSIDIAN);
        condenserRecipe.setIngredient('D', Material.DIAMOND);
        condenserRecipe.setIngredient('T', Material.ENDER_CHEST);
        getServer().addRecipe(condenserRecipe);

        ItemStack[] condenserIngredients = new ItemStack[9];
        condenserIngredients[0] = new ItemStack(Material.OBSIDIAN);
        condenserIngredients[1] = new ItemStack(Material.DIAMOND);
        condenserIngredients[2] = new ItemStack(Material.OBSIDIAN);
        condenserIngredients[3] = new ItemStack(Material.DIAMOND);
        condenserIngredients[4] = new ItemStack(Material.ENDER_CHEST);
        condenserIngredients[5] = new ItemStack(Material.DIAMOND);
        condenserIngredients[6] = new ItemStack(Material.OBSIDIAN);
        condenserIngredients[7] = new ItemStack(Material.DIAMOND);
        condenserIngredients[8] = new ItemStack(Material.OBSIDIAN);
        RecipeRegistry.register(new RecipeInfo("Energy Condenser", EnergyCondenser.createItem(), condenserIngredients));

        ShapedRecipe grayMatterRecipe = new ShapedRecipe(
                new NamespacedKey(this, "gray_matter"),
                GrayMatter.create()
        );
        grayMatterRecipe.shape("NNN", "NSN", "NNN");
        grayMatterRecipe.setIngredient('N', Material.NETHERITE_BLOCK);
        grayMatterRecipe.setIngredient('S', Material.NETHER_STAR);
        getServer().addRecipe(grayMatterRecipe);

        ItemStack[] grayMatterIngredients = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            grayMatterIngredients[i] = (i == 4)
                    ? new ItemStack(Material.NETHER_STAR)
                    : new ItemStack(Material.NETHERITE_BLOCK);
        }
        RecipeRegistry.register(new RecipeInfo("Gray Matter", GrayMatter.create(), grayMatterIngredients));
    }

    private void registerTransmutableItems() {
        registerCraftedTransmutable("elevator", Elevator.MATERIAL, Elevator::createItem, Elevator.KEY);
        registerCraftedTransmutable("upper", Material.BARREL, Upper::createItem, Upper.KEY);
        registerCraftedTransmutable("block_breaker", Material.DISPENSER,
                () -> BlockMachines.createItem(BlockMachines.Kind.BREAKER), BlockMachines.MACHINE);
        registerCraftedTransmutable("block_placer", Material.DROPPER,
                () -> BlockMachines.createItem(BlockMachines.Kind.PLACER), BlockMachines.MACHINE);


        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "energy_condenser",
                Material.BARREL,
                EnergyCondenser::createItem,
                EnergyCondenser.ITEM_KEY,
                EnergyCondenser.EMC_VALUE
        ));

        long ttEmc = EMCEngine.get(Material.NETHERITE_INGOT) * 4
                + EMCEngine.get(Material.REDSTONE) * 4
                + EMCEngine.get(Material.POLISHED_BLACKSTONE_SLAB);
        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "transmutation_table",
                Material.PLAYER_HEAD,
                TransmutationBlock::createItem,
                TransmutationBlock.KEY,
                ttEmc
        ));

        long grayMatterEmc = EMCEngine.get(Material.NETHERITE_BLOCK) * 8
                + EMCEngine.get(Material.NETHER_STAR);
        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "gray_matter",
                Material.CLAY_BALL,
                GrayMatter::create,
                GrayMatter.KEY,
                grayMatterEmc
        ));

        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "ammo_box",
                Material.ENDER_CHEST,
                AmmoBox::create,
                AmmoBox.KEY,
                EMCEngine.get(Material.IRON_BLOCK) * 7
                        + EMCEngine.get(Material.BUNDLE)
                        + EMCEngine.get(Material.CHEST)
        ));

        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "target_dummy",
                Material.TARGET,
                TargetDummyItem::create,
                TargetDummyItem.KEY,
                EMCEngine.get(Material.HAY_BLOCK) * 4
                        + EMCEngine.get(Material.TARGET)
        ));

        TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                "heavy_stick",
                Material.STICK,
                HeavyStick::create,
                HeavyStick.KEY,
                EMCEngine.get(Material.IRON_INGOT) * 2
        ));
    }

    private void registerCraftedTransmutable(String key, Material material,
                                            java.util.function.Supplier<ItemStack> creator, NamespacedKey itemKey) {
        if (!(getServer().getRecipe(new NamespacedKey(this, key)) instanceof ShapedRecipe recipe)) return;
        var ingredients = recipe.getIngredientMap();
        long emc = 0;
        for (String row : recipe.getShape()) {
            for (int slot = 0; slot < row.length(); slot++) {
                ItemStack ingredient = ingredients.get(row.charAt(slot));
                if (ingredient == null) continue;
                Long value = EMCEngine.get(ingredient.getType());
                if (value == null || value <= 0) {
                    getLogger().warning("Cannot register " + key + " for transmutation: no EMC for " + ingredient.getType());
                    return;
                }
                emc += value * ingredient.getAmount();
            }
        }
        if (emc > 0) {
            TransmutationTable.registerTransmutable(new TransmutationTable.TransmutableItem(
                    key, material, creator, itemKey, emc));
        }
    }

    private boolean handleMinecartSpeed(CommandSender sender, String[] args) {
        if (args.length == 0) {
            double multiplier = minecartListener.getMaxSpeed() / MinecartListener.VANILLA_MAX_SPEED;
            sender.sendMessage("§6Minecart speed: §f" + String.format("%.1f", multiplier) + "x §7vanilla "
                    + "§8(" + String.format("%.0f", minecartListener.getMaxSpeed() * 20) + " blocks/sec)");
            sender.sendMessage("§7Usage: /minecartspeed <multiplier>  §8(vanilla = 1, current default = 4)");
            return true;
        }

        double multiplier;
        try {
            multiplier = Double.parseDouble(args[0]);
        } catch (NumberFormatException e) {
            sender.sendMessage("§cInvalid number: " + args[0]);
            return true;
        }
        if (!Double.isFinite(multiplier)) {
            sender.sendMessage("§cMinecart speed must be a finite number.");
            return true;
        }
        multiplier = Math.max(MINECART_SPEED.min, Math.min(MINECART_SPEED.max, multiplier));

        try {
            settings.set(MINECART_SPEED, multiplier);
        } catch (IOException e) {
            getLogger().log(java.util.logging.Level.WARNING, "Could not save minecart speed", e);
            sender.sendMessage("§cCould not save minecart speed. Check the server log.");
            return true;
        }
        int updated = applyMinecartSpeed();
        sender.sendMessage("§aMinecart speed set to §f" + String.format("%.1f", multiplier) + "x §avanilla "
                + "§7(" + String.format("%.0f", minecartListener.getMaxSpeed() * 20) + " blocks/sec)§a. "
                + "Updated " + updated + " loaded minecart(s).");
        return true;
    }

    private void settingChanged(Setting setting) {
        switch (setting) {
            case MINECART_SPEED -> applyMinecartSpeed();
            case AMMO_DISPLAY -> updateAmmoScoreboards();
            case EMC_DISPLAY -> updateEmcTabList();
            case HEROBRINE -> {
                if (!settings.enabled(HEROBRINE)) herobrine.clear();
            }
            default -> { }
        }
    }

    private int applyMinecartSpeed() {
        minecartListener.setMaxSpeed(MinecartListener.VANILLA_MAX_SPEED * settings.get(MINECART_SPEED));
        return minecartListener.applyToLoaded(getServer());
    }

    private void updateAmmoScoreboards() {
        for (Player player : getServer().getOnlinePlayers()) {
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            ItemStack offHand = player.getInventory().getItemInOffHand();
            boolean holdingGun = settings.enabled(AMMO_DISPLAY) && (Pistol.isGun(mainHand) || Pistol.isGun(offHand)
                    || Rifle.isRifle(mainHand) || Rifle.isRifle(offHand)
                    || MyBlicky.isBlicky(mainHand) || MyBlicky.isBlicky(offHand));

            if (holdingGun) {
                int iron = countTotalAmmo(player, Material.IRON_NUGGET);
                int gold = countTotalAmmo(player, Material.GOLD_NUGGET);
                int bars = countTotalAmmo(player, Material.GOLD_INGOT);
                UUID uuid = player.getUniqueId();
                int[] last = lastAmmoCounts.get(uuid);

                if (last != null && last[0] == iron && last[1] == gold && last[2] == bars) continue;
                lastAmmoCounts.put(uuid, new int[]{iron, gold, bars});

                Scoreboard board = player.getScoreboard();
                Objective obj = board.getObjective("ammo");
                if (obj == null) {
                    board = Bukkit.getScoreboardManager().getNewScoreboard();
                    obj = board.registerNewObjective("ammo", Criteria.DUMMY, ChatColor.GOLD + "  Ammo  ");
                    obj.setDisplaySlot(DisplaySlot.SIDEBAR);
                    player.setScoreboard(board);
                    last = null;
                }

                if (last != null) {
                    board.resetScores(ChatColor.GRAY + "Iron: " + last[0]);
                    board.resetScores(ChatColor.YELLOW + "Gold: " + last[1]);
                    board.resetScores(ChatColor.GOLD + "Gold Bars: " + last[2]);
                }

                obj.getScore(ChatColor.GRAY + "Iron: " + iron).setScore(2);
                obj.getScore(ChatColor.YELLOW + "Gold: " + gold).setScore(1);
                obj.getScore(ChatColor.GOLD + "Gold Bars: " + bars).setScore(0);
            } else {
                Scoreboard board = player.getScoreboard();
                if (board.getObjective("ammo") != null) {
                    lastAmmoCounts.remove(player.getUniqueId());
                    player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
                }
            }
        }
    }

    private int countTotalAmmo(Player player, Material type) {
        int count = 0;
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < 36; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == type) {
                count += item.getAmount();
            }
            if (AmmoBox.isAmmoBox(item)) {
                count += AmmoBox.countAmmo(item, type);
            }
        }
        return count;
    }

    private void updateEmcTabList() {
        if (!settings.enabled(EMC_DISPLAY)) {
            if (showingEmc) {
                for (Player player : getServer().getOnlinePlayers()) player.setPlayerListHeader("");
            }
            showingEmc = false;
            return;
        }
        showingEmc = true;
        for (Player player : getServer().getOnlinePlayers()) {
            double emc = playerDataManager.get(player.getUniqueId()).emc();
            player.setPlayerListHeader(ChatColor.GOLD + "EMC: " + ChatColor.WHITE + EMCEngine.formatEmc(emc) + "\n");
        }
    }

    private void writeToFile(String filename, String content) {
        java.io.File file = new java.io.File(getDataFolder(), filename);
        file.getParentFile().mkdirs();
        try (FileWriter fw = new FileWriter(file)) {
            fw.write(content);
        } catch (IOException e) {
            getLogger().warning("Failed to write " + filename + ": " + e.getMessage());
        }
    }
}
