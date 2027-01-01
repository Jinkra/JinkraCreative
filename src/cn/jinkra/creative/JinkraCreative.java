package cn.jinkra.creative;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryCreativeEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.vehicle.VehicleCreateEvent;
import org.bukkit.event.weather.LightningStrikeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class JinkraCreative extends JavaPlugin implements Listener {
    private final Set<Material> bannedItems = EnumSet.noneOf(Material.class);
    private final Set<EntityType> bannedEntities = EnumSet.noneOf(EntityType.class);
    private final Set<String> commands = new HashSet<>(), plugins = new HashSet<>();
    private int maxMobs, maxDecorations, maxVehicles, maxOthers, maxWorldMobs, maxRedstone;
    /** 每个区块这一秒的红石次数，每秒清零 */
    private final Map<Long, Integer> redstone = new HashMap<>();
    private final Map<Long, Long> warned = new HashMap<>();
    private final Map<UUID, Integer> worldMobs = new HashMap<>();
    /** 现在只能参观的人，拿到建造权限后换回创造模式 */
    private final Set<UUID> visitors = new HashSet<>();

    @Override public void onEnable() {
        saveDefaultConfig();
        load();
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, () -> {
            redstone.clear();
            for (World w : Bukkit.getWorlds()) worldMobs.put(w.getUID(), w.getEntitiesByClass(Mob.class).size());
            Bukkit.getOnlinePlayers().forEach(this::checkMode);
        }, 20, 20);
    }

    private void load() {
        reloadConfig();
        var c = getConfig();
        bannedItems.clear(); bannedEntities.clear(); commands.clear(); plugins.clear();
        for (String s : c.getStringList("banned-items")) {
            Material m = Material.matchMaterial(s);
            if (m == null) getLogger().warning("banned-items 里没有这个物品：" + s); else bannedItems.add(m);
        }
        for (String s : c.getStringList("banned-entities")) {
            try { bannedEntities.add(EntityType.valueOf(s.toUpperCase(Locale.ROOT))); } catch (IllegalArgumentException e) { getLogger().warning("banned-entities 里没有这个实体：" + s); }
        }
        for (String s : c.getStringList("allowed-commands")) commands.add(s.toLowerCase(Locale.ROOT));
        plugins.addAll(c.getStringList("allowed-plugins"));
        maxMobs = c.getInt("per-chunk.mobs"); maxDecorations = c.getInt("per-chunk.decorations");
        maxVehicles = c.getInt("per-chunk.vehicles"); maxOthers = c.getInt("per-chunk.others");
        maxWorldMobs = c.getInt("world-mobs"); maxRedstone = c.getInt("redstone-per-second");
    }

    private static void tip(Player p, String text) { p.sendActionBar(Component.text(text, NamedTextColor.RED)); }

    // ---------- 防火和爆炸 ----------
    @EventHandler(ignoreCancelled = true) public void onIgnite(BlockIgniteEvent e) {
        String at = e.getBlock().getType().name();
        if (at.endsWith("CAMPFIRE") || at.endsWith("CANDLE") || at.endsWith("CANDLE_CAKE")) return; // 点营火和蜡烛不算放火
        e.setCancelled(true);
        if (e.getPlayer() != null) tip(e.getPlayer(), "这里不能放火");
    }
    @EventHandler(ignoreCancelled = true) public void onBurn(BlockBurnEvent e) { e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onSpread(BlockSpreadEvent e) { if (Tag.FIRE.isTagged(e.getNewState().getType())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPrime(TNTPrimeEvent e) { e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPrime(ExplosionPrimeEvent e) { e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onExplode(EntityExplodeEvent e) { e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onExplode(BlockExplodeEvent e) { e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onLightning(LightningStrikeEvent e) { e.setCancelled(true); }

    // ---------- 禁用的物品 ----------
    private boolean banned(ItemStack i) { return i != null && bannedItems.contains(i.getType()); }

    @EventHandler(ignoreCancelled = true) public void onCreative(InventoryCreativeEvent e) {
        if (!banned(e.getCursor())) return;
        e.setCancelled(true);
        if (e.getWhoClicked() instanceof Player p) { tip(p, "这个物品在这里不能用"); getServer().getScheduler().runTask(this, p::updateInventory); }
    }
    @EventHandler(priority = EventPriority.LOWEST) public void onUse(PlayerInteractEvent e) {
        if (banned(e.getItem())) { e.setCancelled(true); tip(e.getPlayer(), "这个物品在这里不能用"); }
    }
    @EventHandler(ignoreCancelled = true) public void onPlace(BlockPlaceEvent e) {
        Material m = e.getBlockPlaced().getType();
        if (Tag.FIRE.isTagged(m) || bannedItems.contains(m)) { e.setCancelled(true); tip(e.getPlayer(), "这个方块在这里不能放"); }
    }
    @EventHandler(ignoreCancelled = true) public void onDispense(BlockDispenseEvent e) { if (banned(e.getItem())) e.setCancelled(true); }

    // ---------- 实体上限 ----------
    @EventHandler(ignoreCancelled = true) public void onSpawn(EntitySpawnEvent e) {
        Entity n = e.getEntity();
        if (bannedEntities.contains(n.getType())) { e.setCancelled(true); return; }
        int kind = kind(n), max = switch (kind) { case 0 -> maxMobs; case 1 -> maxDecorations; case 2 -> maxVehicles; default -> maxOthers; };
        if (kind == 0) {
            int all = worldMobs.getOrDefault(n.getWorld().getUID(), 0);
            if (all >= maxWorldMobs) { e.setCancelled(true); return; }
            worldMobs.put(n.getWorld().getUID(), all + 1);
        }
        Chunk c = e.getLocation().getChunk();
        if (!c.isEntitiesLoaded()) return;
        int same = 0;
        for (Entity o : c.getEntities()) if (o != n && !(o instanceof Player) && kind(o) == kind && ++same >= max) { e.setCancelled(true); return; }
    }
    /** 船和矿车不触发 EntitySpawnEvent，单独数 */
    @EventHandler(ignoreCancelled = true) public void onVehicle(VehicleCreateEvent e) {
        Vehicle n = e.getVehicle();
        if (bannedEntities.contains(n.getType())) { e.setCancelled(true); return; }
        if (n instanceof LivingEntity) return;
        Chunk c = n.getLocation().getChunk();
        if (!c.isEntitiesLoaded()) return;
        int same = 0;
        for (Entity o : c.getEntities()) if (o != n && kind(o) == 2 && ++same >= maxVehicles) { e.setCancelled(true); return; }
    }
    private static int kind(Entity e) {
        if (e instanceof ArmorStand || e instanceof Hanging || e instanceof Display || e instanceof Interaction) return 1;
        if (e instanceof Vehicle && !(e instanceof LivingEntity)) return 2;
        return e instanceof LivingEntity ? 0 : 3;
    }

    // ---------- 红石上限 ----------
    /** 这个区块这一秒是否已经超过上限 */
    private boolean busy(Block b) {
        long key = Chunk.getChunkKey(b.getX() >> 4, b.getZ() >> 4);
        int n = redstone.merge(key, 1, Integer::sum);
        if (n <= maxRedstone) return false;
        long now = System.currentTimeMillis();
        if (n == maxRedstone + 1 && now - warned.getOrDefault(key, 0L) > 30_000) {
            warned.put(key, now);
            getLogger().info("红石太频繁，已限制：" + b.getWorld().getName() + " " + b.getX() + " " + b.getY() + " " + b.getZ());
            for (Player p : b.getLocation().getNearbyPlayers(48)) p.sendMessage(Component.text("附近的红石动得太快，已自动限速", NamedTextColor.YELLOW));
        }
        return true;
    }
    @EventHandler public void onRedstone(BlockRedstoneEvent e) { if (busy(e.getBlock())) e.setNewCurrent(e.getOldCurrent()); }
    @EventHandler(ignoreCancelled = true) public void onPiston(BlockPistonExtendEvent e) { if (busy(e.getBlock())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true) public void onPiston(BlockPistonRetractEvent e) { if (busy(e.getBlock())) e.setCancelled(true); }

    // ---------- 指令白名单 ----------
    private boolean allowed(String label) {
        if (label.indexOf(':') >= 0) return false; // minecraft:xx 这类写法可以绕过，一律不放行
        if (commands.contains(label)) return true;
        return Bukkit.getCommandMap().getCommand(label) instanceof PluginIdentifiableCommand c && plugins.contains(c.getPlugin().getName());
    }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true) public void onCommand(PlayerCommandPreprocessEvent e) {
        if (e.getPlayer().hasPermission("jinkracreative.anycommand")) return;
        String label = e.getMessage().substring(1).split("\\s", 2)[0].toLowerCase(Locale.ROOT);
        if (allowed(label)) return;
        e.setCancelled(true);
        e.getPlayer().sendMessage(Component.text("创造服里不能用这个指令", NamedTextColor.RED));
    }
    @EventHandler public void onCommandList(PlayerCommandSendEvent e) {
        if (!e.getPlayer().hasPermission("jinkracreative.anycommand")) e.getCommands().removeIf(s -> !allowed(s));
    }

    // ---------- 游客只能用冒险模式 ----------
    private static boolean builder(Player p) { return p.hasPermission("jinkracreative.build"); }

    /** 每秒看一次：中途改了权限组不用重进 */
    private void checkMode(Player p) {
        if (builder(p)) { if (visitors.remove(p.getUniqueId())) p.setGameMode(GameMode.CREATIVE); return; }
        if (p.getGameMode() != GameMode.ADVENTURE) p.setGameMode(GameMode.ADVENTURE);
        String tip = String.valueOf(getConfig().getString("visitor-message")); // 不写默认值，旧配置里没有这项时才会用 jar 里的
        if (visitors.add(p.getUniqueId()) && !tip.isEmpty()) // 晚一秒，排在进服提示后面
            getServer().getScheduler().runTaskLater(this, () -> { if (p.isOnline() && !builder(p)) p.sendMessage(Component.text(tip, NamedTextColor.RED)); }, 20);
    }
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onMode(PlayerGameModeChangeEvent e) {
        if (e.getNewGameMode() != GameMode.ADVENTURE && !builder(e.getPlayer())) e.setCancelled(true);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { visitors.remove(e.getPlayer().getUniqueId()); }

    // ---------- 进服和指令 ----------
    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        GameMode mode = builder(p) ? GameMode.CREATIVE : GameMode.ADVENTURE;
        if (p.getGameMode() != mode) p.setGameMode(mode);
        if (p.isOp()) { noPacketLimit(p); noViaLimit(p); }
    }

    /** Paper 每秒 500 个数据包的上限没有“OP 除外”，投影粘贴会超。只对 OP 去掉；刷屏踢出本来就不管 OP */
    private void noPacketLimit(Player p) {
        try {
            Object c = p.getClass().getMethod("getHandle").invoke(p);
            for (int i = 0; i < 2; i++) c = c.getClass().getField("connection").get(c); // 玩家 → 监听器 → 连接
            var lock = c.getClass().getDeclaredField("PACKET_LIMIT_LOCK"); lock.setAccessible(true);
            var count = c.getClass().getDeclaredField("allPacketCounts"); count.setAccessible(true);
            synchronized (lock.get(c)) { count.set(c, null); } // 空着就是不限
        } catch (ReflectiveOperationException | RuntimeException x) { getLogger().warning("没能给 OP " + p.getName() + " 去掉数据包上限：" + x); }
    }

    /** ViaVersion 另有一道：7 秒里有 4 秒超过每秒 200 个包就踢，它自带按玩家关闭的接口 */
    private void noViaLimit(Player p) {
        var via = getServer().getPluginManager().getPlugin("ViaVersion");
        if (via == null) return;
        try {
            var l = via.getClass().getClassLoader();
            Object api = l.loadClass("com.viaversion.viaversion.api.Via").getMethod("getAPI").invoke(null);
            Object c = l.loadClass("com.viaversion.viaversion.api.ViaAPI").getMethod("getConnection", UUID.class).invoke(api, p.getUniqueId());
            if (c != null) {
                Object t = l.loadClass("com.viaversion.viaversion.api.connection.UserConnection").getMethod("getPacketTracker").invoke(c);
                t.getClass().getMethod("setPacketLimiterEnabled", boolean.class).invoke(t, false);
            }
            else getLogger().warning("ViaVersion 里找不到 OP " + p.getName() + " 的连接，它的数据包上限没有去掉");
        } catch (ReflectiveOperationException | RuntimeException x) { getLogger().warning("没能给 OP " + p.getName() + " 去掉 ViaVersion 的数据包上限：" + x); }
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (c.getName().equals("jcreative")) {
            if (a.length != 1 || !a[0].equalsIgnoreCase("reload")) return false;
            load(); Bukkit.getOnlinePlayers().forEach(Player::updateCommands);
            s.sendMessage(Component.text("已重新读取配置", NamedTextColor.GREEN)); return true;
        }
        if (!(s instanceof Player p)) { s.sendMessage("只能在游戏里用"); return true; }
        switch (c.getName()) {
            case "spawn" -> p.teleportAsync(p.getWorld().getSpawnLocation().toCenterLocation());
            case "goto" -> {
                if (a.length != 1) return false;
                Player to = Bukkit.getPlayerExact(a[0]);
                if (to == null || !p.canSee(to)) p.sendMessage(Component.text("创造服里没有这个玩家", NamedTextColor.RED));
                else p.teleportAsync(to.getLocation());
            }
            default -> { return false; }
        }
        return true;
    }
}
