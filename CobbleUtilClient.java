package example.cobbleutil;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FarmlandBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class CobbleUtilClient implements ClientModInitializer {
    static boolean fly, autoFarm, pokeEsp;
    static final int REACH = 4;
    private static KeyBinding openGui;
    private int farmCooldown;

    @Override
    public void onInitializeClient() {
        openGui = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.cobbleutil.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, "category.cobbleutil"));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient mc) {
        while (openGui.wasPressed()) mc.setScreen(new ModScreen());
        if (mc.player == null || mc.world == null) return;

        // Fly (client-side; servers with movement checks will correct/flag this)
        if (fly) mc.player.getAbilities().allowFlying = true;
        else if (!mc.player.isCreative() && !mc.player.isSpectator()) {
            mc.player.getAbilities().allowFlying = false;
            mc.player.getAbilities().flying = false;
        }

        // Pokemon ESP: outline entities from the cobblemon namespace
        for (Entity e : mc.world.getEntities()) {
            if (Registries.ENTITY_TYPE.getId(e.getType()).getNamespace().equals("cobblemon"))
                e.setGlowing(pokeEsp);
        }

        AutoGather.tick(mc);

        // Auto farm: one action every few ticks
        if (autoFarm && --farmCooldown <= 0) {
            farmCooldown = 4;
            farmStep(mc);
        }
    }

    private void farmStep(MinecraftClient mc) {
        BlockPos origin = mc.player.getBlockPos();
        for (BlockPos pos : BlockPos.iterateOutwards(origin, REACH, 2, REACH)) {
            BlockState s = mc.world.getBlockState(pos);
            if (s.getBlock() instanceof CropBlock crop && crop.isMature(s)) {
                mc.interactionManager.attackBlock(pos, Direction.UP);
                mc.player.swingHand(Hand.MAIN_HAND);
                return;
            }
            // replant empty farmland if holding seeds
            if (s.isAir() && mc.world.getBlockState(pos.down()).getBlock() instanceof FarmlandBlock
                && mc.player.getMainHandStack().getItem() instanceof BlockItem bi
                && bi.getBlock() instanceof CropBlock) {
                BlockPos soil = pos.down();
                var hit = new BlockHitResult(Vec3d.ofCenter(soil).add(0, 0.5, 0), Direction.UP, soil, false);
                mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
                return;
            }
        }
    }

    static class ModScreen extends Screen {
        ModScreen() { super(Text.literal("CobbleUtil")); }

        @Override
        protected void init() {
            int x = width / 2 - 75, y = height / 2 - 60;
            addToggle(x, y, "Fly", () -> fly, v -> fly = v);
            addToggle(x, y + 25, "Auto Farm", () -> autoFarm, v -> autoFarm = v);
            addToggle(x, y + 50, "Pokemon ESP", () -> pokeEsp, v -> pokeEsp = v);
            addToggle(x, y + 75, "Get Crafting Table", () -> AutoGather.enabled, v -> { if (v) AutoGather.start(); else AutoGather.enabled = false; });
            addToggle(x, y + 100, "Teleport mode", () -> AutoGather.teleport, v -> AutoGather.teleport = v);
        }

        private void addToggle(int x, int y, String name,
                               java.util.function.BooleanSupplier get, java.util.function.Consumer<Boolean> set) {
            addDrawableChild(ButtonWidget.builder(label(name, get.getAsBoolean()), b -> {
                set.accept(!get.getAsBoolean());
                b.setMessage(label(name, get.getAsBoolean()));
            }).dimensions(x, y, 150, 20).build());
        }

        private Text label(String n, boolean on) { return Text.literal(n + ": " + (on ? "ON" : "OFF")); }
    }
}
