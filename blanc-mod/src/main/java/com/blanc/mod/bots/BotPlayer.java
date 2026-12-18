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

    void say(String key) {
        if (key == null) return;
        String text = BotChat.say(lang, key);
        var server = this.level().getServer();
        if (server != null) server.getPlayerList().broadcastSystemMessage(Component.literal("<" + getGameProfile().name() + "> " + text), false);
    }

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
    }

    @Override
    public void tick() {
        think();
        super.tick();
        this.doTick();
        fake.drain();
    }

    @Override
    public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
        boolean r = super.hurtServer(world, source, amount);
        if (r && age - wasHurtTick > 100 && rnd.nextInt(3) == 0) { wasHurtTick = age; say("hurt"); }
        return r;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        say("death");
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
        if (g == null) return false;
        craft(g);
        if (goal() == null) return false;
        if (owner.distanceToSqr(this) > 30 * 30) return false; // stay near the player
        boolean logs = g.equals("wood");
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

    private void duel(ServerPlayer t) { fight(t, true); }

    /** Melee: keeps its distance, circles, hits when the sword is charged, crits on the way down. */
    private void fight(LivingEntity t, boolean pvp) {
        boolean god = level.equals("god"), easy = level.equals("easy");
        Vec3 aim = t.getEyePosition().subtract(0, 0.35, 0);
        this.lookAt(EntityAnchorArgument.Anchor.EYES, aim);
        double dist = Math.sqrt(t.distanceToSqr(this));
        double ideal = god ? 2.6 : 3.0;

        if (strafeLeft-- <= 0) { strafeDir = rnd.nextBoolean() ? 1 : -1; strafeLeft = (god ? 8 : 16) + rnd.nextInt(easy ? 40 : 24); }
        if (dist > ideal + 0.4) { this.zza = 1.0f; setSprinting(true); }
        else if (dist < ideal - 0.8) { this.zza = -0.6f; setSprinting(false); }
        else { setSprinting(false); }
        if (pvp || dist < 6) this.xxa = strafeDir * (easy ? 0.4f : 1.0f);
        if (horizontalCollision && onGround()) jumpFromGround();

        // Crit: jump when the sword is nearly charged, strike while falling.
        float charge = getAttackStrengthScale(0.5f);
        if (!easy && onGround() && dist < 4.0 && charge > 0.7f && rnd.nextInt(god ? 2 : 4) == 0) jumpFromGround();
        boolean falling = !onGround() && getDeltaMovement().y < 0;
        double need = easy ? 0.8 : god ? 0.97 : 0.92;
        if (dist < (god ? 3.2 : 3.0) && charge >= need && hitCool == 0 && (falling || onGround() || easy)) {
            if (easy && rnd.nextInt(3) == 0) { hitCool = 6; return; }
            setSprinting(true); // sprint hit = extra knockback
            this.attack(t);
            this.swing(InteractionHand.MAIN_HAND);
            hitCool = 2;
            if (pvp && t.isDeadOrDying()) say("kill");
        }
        // Eats a golden apple's worth when low, pro and god only.
        if (!easy && getHealth() < 8.0f && healCool == 0) { heal(god ? 8.0f : 5.0f); healCool = god ? 200 : 400; }
    }

    void onChat(ServerPlayer from, String topic) {
        if (topic == null) { if (rnd.nextInt(3) == 0) say("default"); return; }
        switch (topic) {
            case "duel" -> { giveGear(); mode = Mode.DUEL; duelTarget = from.getUUID(); say("duel"); }
            case "stop" -> { mode = Mode.FOLLOW; duelTarget = null; say("stop"); }
            case "stay" -> { mode = Mode.STAY; say("stay"); }
            case "follow" -> { mode = Mode.FOLLOW; say("follow"); }
            default -> say(topic);
        }
    }
}
