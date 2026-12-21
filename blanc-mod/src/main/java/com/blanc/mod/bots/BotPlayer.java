package com.blanc.mod.bots;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/** A fake player the world treats like a real one: follows you, fights mobs, duels when asked, talks. */
public final class BotPlayer extends ServerPlayer {
    enum Mode { FOLLOW, STAY, DUEL }

    final FakeConnection fake;
    final String lang;
    final String level; // easy | pro | god
    String forcedStyle = "mix";
    private final Random rnd = new Random();
    Mode mode = Mode.FOLLOW;
    UUID duelTarget;
    private int strafeDir = 1, strafeLeft = 0, age = 0, idleAt = 1800, healCool = 0, hitCool = 0, wasHurtTick = -100;

    BotPlayer(MinecraftServer server, ServerLevel world, GameProfile profile, String lang, String level) {
        super(server, world, profile, ClientInformation.createDefault());
        this.fake = new FakeConnection();
        this.lang = lang;
        this.level = level;
    }

    FakeConnection connectionStub() { return fake; }

    private record Line(String text, String emo) {}
    private final java.util.ArrayDeque<Line> outbox = new java.util.ArrayDeque<>();
    private int outDelay = 0;
    private static int speechSeq = 0;

    /** Queues a line; it goes out after a typing pause so it does not appear at the speed of a machine. */
    void say(String key) {
        if (key == null || outbox.size() > 3) return;
        outbox.add(new Line(BotChat.say(lang, key), BotChat.emotion(key)));
    }

    private void flushSpeech() {
        if (outbox.isEmpty()) return;
        if (outDelay <= 0) outDelay = 12 + rnd.nextInt(25) + outbox.peek().text().length() / 2;
        if (--outDelay > 0) return;
        Line line = outbox.poll();
        var server = this.level().getServer();
        if (server == null) return;
        String name = getGameProfile().name();
        server.getPlayerList().broadcastSystemMessage(Component.literal("<" + name + "> " + line.text()), false);
        try {
            java.io.File f = new java.io.File(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toFile(), "blanc_bot_speech.txt");
            String out = (++speechSeq) + "|" + name + "|" + lang + "|" + line.emo() + "|" + line.text().replace('\n', ' ') + "\n";
            java.nio.file.Files.write(f.toPath(), out.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    // ---- mood: it gets heated when it is losing and cocky when it is winning ----
    private int hitsTaken, moodDecay, kills;

    void giveGear() {
        ItemStack sword, head, chest, legs, feet;
        switch (level) {
            case "easy" -> { sword = new ItemStack(Items.STONE_SWORD); head = new ItemStack(Items.LEATHER_HELMET); chest = new ItemStack(Items.LEATHER_CHESTPLATE); legs = ItemStack.EMPTY; feet = new ItemStack(Items.LEATHER_BOOTS); }
            case "god" -> { sword = new ItemStack(Items.NETHERITE_SWORD); head = new ItemStack(Items.NETHERITE_HELMET); chest = new ItemStack(Items.NETHERITE_CHESTPLATE); legs = new ItemStack(Items.NETHERITE_LEGGINGS); feet = new ItemStack(Items.NETHERITE_BOOTS); }
            default -> { sword = new ItemStack(Items.DIAMOND_SWORD); head = new ItemStack(Items.IRON_HELMET); chest = new ItemStack(Items.IRON_CHESTPLATE); legs = new ItemStack(Items.IRON_LEGGINGS); feet = new ItemStack(Items.IRON_BOOTS); }
        }
        setItemSlot(EquipmentSlot.MAINHAND, sword);
        setItemSlot(EquipmentSlot.HEAD, head);
        setItemSlot(EquipmentSlot.CHEST, chest);
        setItemSlot(EquipmentSlot.LEGS, legs);
        setItemSlot(EquipmentSlot.FEET, feet);
        if (!level.equals("easy")) setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
    }

    @Override
    public void tick() {
        try { flushSpeech(); } catch (Throwable t) { fails++; }
        try { think(); } catch (Throwable t) { fails++; }
        try { super.tick(); } catch (Throwable t) { fails++; }
        try { this.doTick(); } catch (Throwable t) { fails++; }
        try { fake.drain(); } catch (Throwable t) { fails++; }
        if (fails > 200 && !this.isRemoved()) {
            // Too many errors: drop this bot quietly so the game never goes down with it.
            fails = 0;
            try { this.level().getServer().getPlayerList().remove(this); } catch (Throwable t) { }
        }
    }
    private int fails;

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        boolean r = super.hurtServer(world, source, amount);
        if (r) try {
            hitsTaken++; moodDecay = 400;
            if (age - wasHurtTick > 100 && rnd.nextInt(3) == 0) { wasHurtTick = age; say(hitsTaken >= 4 && rnd.nextBoolean() ? "angry" : "hurt"); }
        } catch (Throwable t) { }
        return r;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        try { say("death"); } catch (Throwable t) { }
        mode = Mode.FOLLOW;
        duelTarget = null;
    }

    private ServerPlayer owner() {
        ServerPlayer best = null;
        double bd = Double.MAX_VALUE;
        List<ServerPlayer> all = this.level().getServer().getPlayerList().getPlayers();
        for (ServerPlayer p : all) {
            if (p instanceof BotPlayer || p.isDeadOrDying() || p.level() != this.level()) continue;
            double d = p.distanceToSqr(this);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    private void walkToward(Vec3 to, double keep, boolean sprint) {
        Vec3 d = to.subtract(position());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        this.lookAt(EntityAnchorArgument.Anchor.FEET, new Vec3(to.x, getY(), to.z));
        if (flat > keep) {
            this.zza = 1.0f;
            setSprinting(sprint && flat > keep + 3);
            if (horizontalCollision && onGround()) jumpFromGround();
        } else {
            this.zza = 0f;
            setSprinting(false);
        }
    }

    private void think() {
        age++;
        this.xxa = 0f;
        this.zza = 0f;
        if (isDeadOrDying()) return;
        if (healCool > 0) healCool--;
        if (moodDecay > 0 && --moodDecay == 0) hitsTaken = 0;
        if (hitCool > 0) hitCool--;
        ServerPlayer owner = owner();
        if (owner == null) return;

        if (age == idleAt) { say("idle"); idleAt = age + 2400 + rnd.nextInt(3600); }

        if (mode == Mode.DUEL) {
            ServerPlayer t = null;
            for (ServerPlayer p : this.level().getServer().getPlayerList().getPlayers())
                if (p.getUUID().equals(duelTarget)) t = p;
            if (t == null || t.isDeadOrDying()) {
                if (t != null) say("kill");
                mode = Mode.FOLLOW; duelTarget = null;
            } else { duel(t); return; }
        }

        // Mobs first: a bot with a sword does not let a zombie walk by.
        List<Monster> mobs = this.level().getEntitiesOfClass(Monster.class, getBoundingBox().inflate(9.0, 3.0, 9.0), m -> !m.isDeadOrDying());
        Monster near = null;
        double bd = Double.MAX_VALUE;
        for (Monster m : mobs) { double d = m.distanceToSqr(this); if (d < bd) { bd = d; near = m; } }
        if (near != null && mode != Mode.STAY) { fight(near, false); return; }
        if (near != null && bd < 16.0) { fight(near, false); return; }

        if (mode == Mode.FOLLOW && owner.distanceToSqr(this) < 20 * 20 && work(owner)) return;
        if (mode == Mode.FOLLOW) {
            double d = owner.distanceToSqr(this);
            if (d > 1600) this.connection.teleport(owner.getX(), owner.getY(), owner.getZ(), getYRot(), getXRot());
            else walkToward(owner.position(), 3.5, true);
            if (d < 36 && rnd.nextInt(60) == 0) this.lookAt(EntityAnchorArgument.Anchor.EYES, owner.getEyePosition());
        }
    }


    // ---- survival: wood, then stone, then tools (crafting is done straight in the inventory) ----
    private BlockPos digTarget;
    private int digTicks, stuck, scanCool;

    private int countWhere(java.util.function.Predicate<ItemStack> f) {
        int n = 0;
        for (int i = 0; i < getInventory().getContainerSize(); i++) { ItemStack st = getInventory().getItem(i); if (!st.isEmpty() && f.test(st)) n += st.getCount(); }
        return n;
    }

    private void takeWhere(java.util.function.Predicate<ItemStack> f, int n) {
        for (int i = 0; i < getInventory().getContainerSize() && n > 0; i++) {
            ItemStack st = getInventory().getItem(i);
            if (st.isEmpty() || !f.test(st)) continue;
            int t = Math.min(n, st.getCount());
            st.shrink(t);
            n -= t;
        }
    }

    private boolean has(Item item) { return countWhere(s -> s.is(item)) > 0; }

    private void give(Item item) { getInventory().add(new ItemStack(item)); }

    private static boolean isLog(net.minecraft.world.level.block.state.BlockState b) { return b.is(BlockTags.LOGS); }
    private static boolean isStone(net.minecraft.world.level.block.state.BlockState b) { return b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(net.minecraft.world.level.block.Blocks.COBBLESTONE); }

    /** What the bot works on next, or null when it has everything it knows how to make. */
    private String goal() {
        if (!has(Items.WOODEN_PICKAXE) && !has(Items.STONE_PICKAXE)) return "wood";
        if (!has(Items.STONE_PICKAXE)) return "stone";
        if (!houseDone && building() < 71) return "house";
        return null;
    }

    private BlockPos find(boolean logs, BlockPos around) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = 14;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int dy = -4; dy <= 6; dy++) {
            m.set(around.getX() + dx, around.getY() + dy, around.getZ() + dz);
            var st = this.level().getBlockState(m);
            if (logs ? !isLog(st) : !isStone(st)) continue;
            double d = m.distSqr(blockPosition());
            if (d < bd) { bd = d; best = m.immutable(); }
        }
        return best;
    }

    private void craft(String goal) {
        if (goal.equals("wood") && countWhere(s -> s.is(net.minecraft.tags.ItemTags.LOGS)) >= 4) {
            takeWhere(s -> s.is(net.minecraft.tags.ItemTags.LOGS), 4);
            give(Items.WOODEN_PICKAXE); give(Items.WOODEN_AXE); give(Items.WOODEN_SWORD);
            say("idle");
        } else if (goal.equals("stone") && countWhere(s -> s.is(Items.COBBLESTONE)) >= 8) {
            takeWhere(s -> s.is(Items.COBBLESTONE), 8);
            give(Items.STONE_PICKAXE); give(Items.STONE_AXE); give(Items.STONE_SWORD);
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        }
    }

    /** Returns true while it is busy gathering. */
    private boolean work(ServerPlayer owner) {
        String g = goal();
        if (g == null) return buildHouse(owner);
        craft(g);
        if (goal() == null) return buildHouse(owner);
        if (owner.distanceToSqr(this) > 30 * 30) return false; // stay near the player
        boolean logs = g.equals("wood");
        if (g.equals("house") && find(false, blockPosition()) == null) logs = true;
        if (digTarget != null) {
            var st = this.level().getBlockState(digTarget);
            if (st.isAir() || (logs ? !isLog(st) : !isStone(st))) { digTarget = null; digTicks = 0; }
        }
        if (digTarget == null) {
            if (scanCool-- > 0) return false;
            scanCool = 40;
            digTarget = find(logs, blockPosition());
            digTicks = 0; stuck = 0;
            if (digTarget == null) return false;
        }
        Vec3 c = Vec3.atCenterOf(digTarget);
        double d = Math.sqrt(c.distanceToSqr(getEyePosition()));
        if (d > 4.2) {
            walkToward(c, 0.8, true);
            if (++stuck > 160) { digTarget = null; scanCool = 0; }
            return true;
        }
        this.lookAt(EntityAnchorArgument.Anchor.EYES, c);
        this.zza = 0f;
        setSprinting(false);
        if (digTicks++ % 6 == 0) this.swing(InteractionHand.MAIN_HAND);
        if (digTicks > (logs ? 22 : 30)) {
            ((ServerLevel) this.level()).destroyBlock(digTarget, true, this);
            digTarget = null; digTicks = 0;
        }
        return true;
    }


    // ---- house: a small walled hut next to the player, built from cobblestone (or planks from logs) ----
    private BlockPos houseBase;
    private int houseStep;
    private boolean houseDone;

    private int building() { return countWhere(s -> s.is(Items.COBBLESTONE)) + countWhere(s -> s.is(net.minecraft.tags.ItemTags.LOGS)); }

    private net.minecraft.world.level.block.state.BlockState takeBlock() {
        if (countWhere(s -> s.is(Items.COBBLESTONE)) > 0) { takeWhere(s -> s.is(Items.COBBLESTONE), 1); return net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(); }
        if (countWhere(s -> s.is(net.minecraft.tags.ItemTags.LOGS)) > 0) { takeWhere(s -> s.is(net.minecraft.tags.ItemTags.LOGS), 1); return net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(); }
        return null;
    }

    private final java.util.ArrayList<BlockPos> plan = new java.util.ArrayList<>();

    /** Builds one block every few ticks; true while the house is still going up. */
    private boolean buildHouse(ServerPlayer owner) {
        if (houseDone || building() < 71) return false;
        if (houseBase == null) {
            int bx = (int) owner.getX() + 6, bz = (int) owner.getZ() + 6;
            int by = this.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, bx, bz);
            houseBase = new BlockPos(bx, by, bz);
            // 5x5 footprint: walls three high with a two-high doorway on the south side, then the roof.
            for (int y = 0; y < 3; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
                boolean wall = x == 0 || x == 4 || z == 0 || z == 4;
                if (wall && !(z == 4 && x == 2 && y < 2)) plan.add(houseBase.offset(x, y, z));
            }
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) plan.add(houseBase.offset(x, 3, z));
            houseStep = 0;
        }
        walkToward(Vec3.atCenterOf(houseBase.offset(2, 0, 6)), 1.5, true);
        if (age % 3 != 0) return true;
        if (houseStep >= plan.size()) { houseDone = true; say("idle"); return false; }
        var state = takeBlock();
        if (state == null) return false;
        ((ServerLevel) this.level()).setBlock(plan.get(houseStep++), state, 3);
        return true;
    }

    private void duel(ServerPlayer t) { fight(t, true); }


    // ---- fighting styles: sword, mace (wind jump + smash), spear, end crystals, elytra + rockets ----
    private enum Style { SWORD, MACE, SPEAR, CRYSTAL, AXE, NETHPOT, ELYTRAMACE }
    private Style style = Style.SWORD;
    private int potRun;
    private int styleLeft, crystalCool, rocketCool, maceJump, pearlCool, potCool, pots = 16;

    private void pickStyle() {
        java.util.ArrayList<Style> o = new java.util.ArrayList<>();
        o.add(Style.SWORD);
        if (!level.equals("easy")) { o.add(Style.MACE); o.add(Style.SPEAR); o.add(Style.AXE); }
        if (level.equals("god")) { o.add(Style.CRYSTAL); o.add(Style.NETHPOT); o.add(Style.NETHPOT); }
        style = o.get(rnd.nextInt(o.size()));
        switch (forcedStyle) {
            case "sword" -> style = Style.SWORD;
            case "mace" -> style = Style.MACE;
            case "spear" -> style = Style.SPEAR;
            case "axe" -> style = Style.AXE;
            case "crystal" -> style = Style.CRYSTAL;
            case "nethpot" -> style = Style.NETHPOT;
            case "elytramace" -> style = Style.ELYTRAMACE;
            default -> {}
        }
        styleLeft = 500 + rnd.nextInt(600);
        if (!level.equals("easy") && style != Style.NETHPOT && style != Style.CRYSTAL) setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        switch (style) {
            case MACE -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MACE));
            case SPEAR -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.equals("god") ? Items.NETHERITE_SPEAR : Items.DIAMOND_SPEAR));
            case AXE -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.equals("god") ? Items.NETHERITE_AXE : Items.DIAMOND_AXE));
            case NETHPOT -> {
                // Full netherite, an axe or sword, a totem in the off hand and the potion buffs of a pot fighter.
                setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(rnd.nextBoolean() ? Items.NETHERITE_AXE : Items.NETHERITE_SWORD));
                setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, 9000, 1));
                addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SPEED, 9000, 1));
                addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 9000, 0));
                pots = 16;
            }
            case ELYTRAMACE -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MACE));
            case SWORD, CRYSTAL -> setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.equals("god") ? Items.NETHERITE_SWORD : Items.DIAMOND_SWORD));
        }
    }


    /** A real golden apple: its regeneration and absorption, not a number poked into health. */
    private void eatApple() {
        new ItemStack(Items.ENCHANTED_GOLDEN_APPLE).finishUsingItem(this.level(), this);
    }

    /** A real splash potion of healing thrown at its own feet, as a pot fighter does while still moving. */
    private void throwPot() {
        ItemStack st = new ItemStack(Items.SPLASH_POTION);
        st.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.STRONG_HEALING));
        var pot = new net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion(this.level(), this, st);
        pot.shootFromRotation(this, 90.0f, getYRot(), 0.0f, 0.4f, 0.0f);
        this.level().addFreshEntity(pot);
        this.swing(InteractionHand.OFF_HAND);
    }

    private net.minecraft.world.entity.boss.enderdragon.EndCrystal pendingCrystal;
    private int crystalDelay, emPhase, emCool, roam, roamLeft, comboLeft;

    /** Real crystal PvP: obsidian next to the target, a real end crystal on it, then a hit that blows it up. */
    private void placeCrystal(LivingEntity t) {
        ServerLevel lvl = (ServerLevel) this.level();
        int dx = (int) Math.signum(getX() - t.getX()), dz = (int) Math.signum(getZ() - t.getZ());
        BlockPos base = t.blockPosition().below().offset(dx, 0, dz);
        var st = lvl.getBlockState(base);
        if (!st.is(net.minecraft.world.level.block.Blocks.OBSIDIAN) && !st.is(net.minecraft.world.level.block.Blocks.BEDROCK))
            lvl.setBlock(base, net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), 3);
        if (!lvl.getBlockState(base.above()).isAir()) return;
        var c = new net.minecraft.world.entity.boss.enderdragon.EndCrystal(lvl, base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        c.setShowBottom(false);
        lvl.addFreshEntity(c);
        this.swing(InteractionHand.MAIN_HAND);
        pendingCrystal = c;
        crystalDelay = 3 + rnd.nextInt(3);
    }

    private void crystalTick() {
        if (pendingCrystal == null) return;
        if (pendingCrystal.isRemoved()) { pendingCrystal = null; return; }
        if (crystalDelay-- > 0) return;
        aimAt(pendingCrystal.position(), 60f);
        this.attack(pendingCrystal);
        this.swing(InteractionHand.MAIN_HAND);
        pendingCrystal = null;
    }

    /** A real wind charge burst under its feet: the launch a mace player uses to get above a fight. */
    private void windBoost() {
        var w = new net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge(net.minecraft.world.entity.EntityType.WIND_CHARGE, this.level());
        w.setOwner(this);
        w.setPos(getX(), getY() - 0.2, getZ());
        w.setDeltaMovement(0, -1.5, 0);
        setXRot(90f);
        this.level().addFreshEntity(w);
    }

    /** Elytra + rockets up high, drop the wings, fall on the target with the mace. */
    private void elytraMace(LivingEntity t, double dist) {
        if (rocketCool > 0) rocketCool--;
        if (emPhase == 0) {
            if (onGround()) {
                setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.MACE));
                jumpFromGround();
                emPhase = 1;
            }
            return;
        }
        if (emPhase == 1) {
            if (!isFallFlying() && !onGround() && getDeltaMovement().y < 0) startFallFlying();
            aimAt(new Vec3(t.getX(), getY() + 30, t.getZ()), 60f);
            if (isFallFlying() && rocketCool == 0) {
                ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
                rocket.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(2, java.util.List.of()));
                this.level().addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(this.level(), rocket, this));
                rocketCool = 16 + rnd.nextInt(6);
            }
            if (getY() > t.getY() + 16) { emPhase = 2; if (isFallFlying()) stopFallFlying(); }
            if (onGround() && age % 40 == 0) emPhase = 0;
            return;
        }
        // Dive: wings away, steer in the air, smash.
        if (isFallFlying()) stopFallFlying();
        Vec3 d = new Vec3(t.getX() - getX(), 0, t.getZ() - getZ());
        if (d.lengthSqr() > 0.01) { d = d.normalize().scale(0.35); setDeltaMovement(d.x, getDeltaMovement().y - 0.02, d.z); }
        aimAt(t.getEyePosition(), 60f);
        if (dist < 3.8 && this.fallDistance > 1.5) {
            this.attack(t);
            this.swing(InteractionHand.MAIN_HAND);
            if (t.isDeadOrDying()) say("kill");
            endElytraMace();
        } else if (onGround()) endElytraMace();
    }

    private void endElytraMace() {
        emPhase = 0;
        emCool = 140;
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(level.equals("god") ? Items.NETHERITE_CHESTPLATE : Items.IRON_CHESTPLATE));
    }

    private void elytra(LivingEntity t, double dist) {
        if (rocketCool > 0) rocketCool--;
        if (!isFallFlying()) {
            if (onGround() && dist > 20) {
                setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                jumpFromGround();
                startFallFlying();
            }
            return;
        }
        aimAt(t.getEyePosition(), 60f);
        if (rocketCool == 0) {
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(net.minecraft.core.component.DataComponents.FIREWORKS, new net.minecraft.world.item.component.Fireworks(2, java.util.List.of()));
            this.level().addFreshEntity(new net.minecraft.world.entity.projectile.FireworkRocketEntity(this.level(), rocket, this));
            rocketCool = 22 + rnd.nextInt(10);
        }
        if (dist < 8) { stopFallFlying(); setItemSlot(EquipmentSlot.CHEST, new ItemStack(level.equals("god") ? Items.NETHERITE_CHESTPLATE : Items.IRON_CHESTPLATE)); }
    }

    /** Turns toward a point at a limited speed with a little shake, like a hand on a mouse. */
    private void aimAt(Vec3 p, float maxStep) {
        Vec3 e = getEyePosition();
        double dx = p.x - e.x, dy = p.y - e.y, dz = p.z - e.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yawT = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitchT = (float) -Math.toDegrees(Math.atan2(dy, h));
        float dyaw = net.minecraft.util.Mth.wrapDegrees(yawT - getYRot());
        float dpit = pitchT - getXRot();
        float shake = level.equals("god") ? 0.4f : level.equals("easy") ? 3.0f : 1.2f;
        float ny = getYRot() + Math.max(-maxStep, Math.min(maxStep, dyaw)) + (rnd.nextFloat() - 0.5f) * shake;
        float np = Math.max(-89f, Math.min(89f, getXRot() + Math.max(-maxStep, Math.min(maxStep, dpit)) + (rnd.nextFloat() - 0.5f) * shake));
        setYRot(ny);
        setXRot(np);
        setYHeadRot(ny);
        setYBodyRot(ny);
    }

    private int reaction, nextHitIn, retreatTicks, blockTicks;
    private boolean retreating;

    /** Melee like a person: reacts a beat late, aims with a hand's wobble, spaces itself, circles, w-taps,
     *  crits on the way down, blocks with a shield, backs off to heal, and never clicks like a machine. */
    private void fight(LivingEntity t, boolean pvp) {
        boolean god = level.equals("god"), easy = level.equals("easy");
        float turn = god ? 55f : easy ? 12f : 30f;
        // Aims at the chest-to-head, not at one perfect pixel.
        Vec3 aim = t.getEyePosition().subtract(0, 0.25 + rnd.nextDouble() * 0.5, 0).add((rnd.nextDouble() - 0.5) * 0.15, 0, (rnd.nextDouble() - 0.5) * 0.15);
        aimAt(aim, turn);
        double dist = Math.sqrt(t.distanceToSqr(this));

        if (pvp && !easy && styleLeft-- <= 0) pickStyle();
        crystalTick();
        if (emCool > 0) emCool--;
        if (pvp && style == Style.ELYTRAMACE && (emPhase != 0 || (onGround() && emCool == 0 && dist > 6))) { elytraMace(t, dist); return; }
        if (pvp && god && style != Style.ELYTRAMACE && (dist > 20 || isFallFlying())) { elytra(t, dist); return; }
        if (crystalCool > 0) crystalCool--;
        if (maceJump > 0) maceJump--;
        if (pvp && rnd.nextInt(260) == 0) say("taunt");

        // A new fight: a short moment to notice before it reacts.
        if (reaction > 0) { reaction--; return; }
        if (!pvp || dist > 12) reaction = Math.max(reaction, 0);

        // Low on health: back off and heal like someone eating a golden apple.
        if (!easy && style != Style.NETHPOT && getHealth() < 7.0f && healCool == 0 && !retreating) { retreating = true; retreatTicks = 30 + rnd.nextInt(20); }
        if (retreating) {
            this.zza = -1.0f;
            this.xxa = strafeDir * 0.8f;
            setSprinting(true);
            if (--retreatTicks <= 0) {
                retreating = false;
                eatApple();
                healCool = god ? 240 : 500;
            }
            if (horizontalCollision && onGround()) jumpFromGround();
            return;
        }

        double ideal = god ? 2.7 : easy ? 2.2 : 3.0;
        if (strafeLeft-- <= 0) { strafeDir = rnd.nextBoolean() ? 1 : -1; strafeLeft = 6 + rnd.nextInt(easy ? 50 : 26); }
        if (dist > ideal + 0.5) { this.zza = 1.0f; setSprinting(true); }
        else if (dist < ideal - 0.9) { this.zza = -0.7f; setSprinting(false); }
        else { this.zza = rnd.nextInt(6) == 0 ? 0.3f : 0f; setSprinting(false); }
        if (pvp || dist < 6) this.xxa = strafeDir * (easy ? 0.4f : 1.0f);
        if (pvp && style == Style.NETHPOT) {
            // Roams around the fight: circles, dashes through, hops back, bunny-hops in close.
            if (roamLeft-- <= 0) { roam = rnd.nextInt(3); roamLeft = 25 + rnd.nextInt(40); }
            if (roam == 1) { this.zza = 1.0f; setSprinting(true); }
            else if (roam == 2) { this.zza = -0.8f; }
            if (onGround() && dist < 7 && rnd.nextInt(12) == 0) jumpFromGround();
        }
        if (horizontalCollision && onGround()) jumpFromGround();

        // Shield: raised while its own sword is recharging and the other is close, dropped to swing.
        boolean hasShield = getOffhandItem().is(Items.SHIELD);
        if (hasShield) {
            float c = getAttackStrengthScale(0.5f);
            if (dist < 3.6 && c < 0.7f && blockTicks <= 0 && rnd.nextInt(3) == 0) { startUsingItem(InteractionHand.OFF_HAND); blockTicks = 6 + rnd.nextInt(8); }
            if (blockTicks > 0 && --blockTicks == 0 || c >= 0.95f) { if (isUsingItem()) stopUsingItem(); }
        }

        // A jump just before the swing so the hit lands while falling (a crit), not every time.
        float charge = getAttackStrengthScale(0.5f);
        if (!easy && onGround() && dist < 4.0 && charge > 0.75f && rnd.nextInt(god ? 2 : 5) == 0) jumpFromGround();
        boolean falling = !onGround() && getDeltaMovement().y < 0;
        if (pvp && style == Style.NETHPOT) {
            if (potCool > 0) potCool--;
            if (pearlCool > 0) pearlCool--;
            // Quick-pots while still fighting: instant health, no stopping to eat.
            if (getHealth() < 10.0f && pots > 0 && potCool == 0) { throwPot(); pots--; potCool = 16; potRun = 8; }
            if (pots == 0 && potCool == 0) { pots = 12; potCool = 500; } // restock after a lull, like refilling the hotbar
            if (potRun > 0) { potRun--; this.zza = -1.0f; this.xxa = strafeDir; setSprinting(true); }
            // Pearl in when the other player runs.
            if (dist > 10 && dist < 40 && pearlCool == 0 && rnd.nextInt(10) == 0) {
                this.connection.teleport(t.getX() - 2, t.getY(), t.getZ() - 2, getYRot(), getXRot());
                pearlCool = 220;
            }
        }
        if (pvp && style == Style.CRYSTAL && crystalCool == 0 && pendingCrystal == null && dist > 4 && dist < 8 && rnd.nextInt(10) == 0) { placeCrystal(t); crystalCool = 30 + rnd.nextInt(30); }
        if (pvp && style == Style.MACE) {
            // Wind-charge style launch, then come down on the target: the mace's smash does the rest.
            if (onGround() && maceJump == 0 && dist > 2.5 && dist < 7 && rnd.nextInt(6) == 0) {
                windBoost();
                maceJump = 50;
            }
            if (!onGround() && this.fallDistance > 1.5 && dist < 3.6 && hitCool == 0) {
                setSprinting(true);
                this.attack(t);
                this.swing(InteractionHand.MAIN_HAND);
                hitCool = 3;
                if (t.isDeadOrDying()) say("kill");
                return;
            }
        }
        double reach = style == Style.SPEAR ? 3.7 : god ? 3.1 : 2.95;
        double need = easy ? 0.75 : style == Style.AXE ? 1.0 : god ? 0.96 : 0.9;
        if (comboLeft > 0) need = 0.55;
        if (nextHitIn > 0) nextHitIn--;
        boolean canHit = dist < reach && charge >= need && hitCool == 0 && nextHitIn == 0 && !isUsingItem();
        if (canHit && (falling || onGround() || easy || rnd.nextInt(4) == 0)) {
            if (easy && rnd.nextInt(3) == 0) { hitCool = 8; return; }
            // Sprint-tap: let go of forward a moment before the hit so the knockback lands harder.
            setSprinting(true);
            this.attack(t);
            this.swing(InteractionHand.MAIN_HAND);
            hitCool = 2;
            if (style == Style.NETHPOT) {
                comboLeft = comboLeft > 0 ? comboLeft - 1 : 3;
                if (rnd.nextInt(3) == 0) setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(getMainHandItem().is(Items.NETHERITE_AXE) ? Items.NETHERITE_SWORD : Items.NETHERITE_AXE));
            }
            nextHitIn = (god ? 1 : easy ? 6 : 3) + rnd.nextInt(god ? 3 : 6); // not a fixed click rhythm
            if (pvp && t.isDeadOrDying()) say("kill");
        }
        if (pvp && !easy && rnd.nextInt(90) == 0) strafeDir = -strafeDir; // changes direction on a whim
    }

    void onChat(ServerPlayer from, String topic, ServerPlayer victim) {
        if (topic == null) { if (rnd.nextInt(3) == 0) say("default"); return; }
        switch (topic) {
            case "duel" -> { giveGear(); pickStyle(); reaction = level.equals("god") ? 3 : level.equals("easy") ? 14 : 8; mode = Mode.DUEL; duelTarget = (victim != null ? victim : from).getUUID(); say("duel"); }
            case "stop" -> { mode = Mode.FOLLOW; duelTarget = null; say("stop"); }
            case "stay" -> { mode = Mode.STAY; say("stay"); }
            case "follow" -> { mode = Mode.FOLLOW; say("follow"); }
            default -> say(topic);
        }
    }
}
