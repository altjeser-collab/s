package example.cobbleutil;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.item.Item;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Goal: end up holding a crafting table. Logs -> planks -> table, then prints "Done". */
public class AutoGather {
    static boolean enabled;
    static boolean teleport;          // client-side setPosition hop instead of fast walking
    static final double SPEED = 0.45; // blocks/tick horizontal when "speed" mode is used
    static final double REACH = 4.5;
    private static int wait;
    private static boolean craftPending;

    static void start() { enabled = true; wait = 0; craftPending = false; }

    static void tick(MinecraftClient mc) {
        if (!enabled || mc.player == null || mc.world == null || mc.interactionManager == null) return;
        ClientPlayerEntity p = mc.player;
        if (wait > 0) { wait--; return; }

        // second half of a craft: shift-click the output slot of the 2x2 grid
        if (craftPending) {
            mc.interactionManager.clickSlot(0, 0, 0, SlotActionType.QUICK_MOVE, p);
            craftPending = false;
            wait = 3;
            return;
        }

        if (count(p, Items.CRAFTING_TABLE) > 0) { finish(p, "Done"); return; }

        if (count(p, ItemTags.PLANKS) >= 4) { craft(mc, Identifier.of("minecraft", "crafting_table")); return; }

        Item log = firstLog(p);
        if (log != null) {
            String path = Registries.ITEM.getId(log).getPath()
                .replace("stripped_", "").replace("_log", "_planks").replace("_wood", "_planks");
            craft(mc, Identifier.of("minecraft", path));
            return;
        }
        gather(mc);
    }

    private static void gather(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;

        // 1) pick up dropped logs first
        ItemEntity drop = null;
        double best = Double.MAX_VALUE;
        for (ItemEntity e : mc.world.getEntitiesByClass(ItemEntity.class,
                p.getBoundingBox().expand(24), x -> x.getStack().isIn(ItemTags.LOGS))) {
            double d = e.squaredDistanceTo(p);
            if (d < best) { best = d; drop = e; }
        }
        if (drop != null) { moveTo(p, drop.getPos()); return; }

        // 2) otherwise find and mine the nearest log block
        BlockPos target = null;
        for (BlockPos pos : BlockPos.iterateOutwards(p.getBlockPos(), 32, 16, 32)) {
            if (mc.world.getBlockState(pos).isIn(BlockTags.LOGS)) { target = pos.toImmutable(); break; }
        }
        if (target == null) { finish(p, "No trees within range - stopped."); return; }

        Vec3d center = Vec3d.ofCenter(target);
        if (p.getEyePos().distanceTo(center) <= REACH) {
            mc.interactionManager.updateBlockBreakingProgress(target, Direction.UP);
            p.swingHand(Hand.MAIN_HAND);
        } else {
            moveTo(p, center);
        }
    }

    private static void moveTo(ClientPlayerEntity p, Vec3d target) {
        Vec3d to = target.subtract(p.getPos());
        if (to.length() < 0.5) return;
        Vec3d dir = to.normalize();
        if (teleport && to.length() > 3) {
            Vec3d dest = target.subtract(dir.multiply(2));
            p.setPosition(dest.x, p.getY(), dest.z);   // client-side hop; servers with movement checks will revert it
        } else {
            p.setVelocity(dir.x * SPEED, p.getVelocity().y, dir.z * SPEED);
            if (p.horizontalCollision && p.isOnGround()) p.jump();
        }
    }

    private static void craft(MinecraftClient mc, Identifier recipeId) {
        var entry = mc.world.getRecipeManager().get(recipeId);
        if (entry.isEmpty()) { finish(mc.player, "Missing recipe: " + recipeId); return; }
        mc.interactionManager.clickRecipe(0, entry.get(), true); // 0 = player inventory (2x2 grid)
        craftPending = true;
        wait = 3;
    }

    private static Item firstLog(ClientPlayerEntity p) {
        for (ItemStack s : p.getInventory().main) if (s.isIn(ItemTags.LOGS)) return s.getItem();
        return null;
    }

    private static int count(ClientPlayerEntity p, TagKey<Item> tag) {
        int n = 0;
        for (ItemStack s : p.getInventory().main) if (s.isIn(tag)) n += s.getCount();
        return n;
    }

    private static int count(ClientPlayerEntity p, Item item) {
        int n = 0;
        for (ItemStack s : p.getInventory().main) if (s.isOf(item)) n += s.getCount();
        return n;
    }

    private static void finish(ClientPlayerEntity p, String msg) {
        enabled = false;
        p.sendMessage(Text.literal(msg), false); // local chat only, nothing sent to the server
    }
}
