package com.example.examplemod;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderBlockScreenEffectEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = STapMod.MODID, value = Dist.CLIENT)
public class STapHandler {

    // ---------- S-tap ----------
    private static final int DURATION_TICKS = 2;
    private static final int STAP_FROM_HIT = 2;
    private static final int COMBO_TIMEOUT_TICKS = 40;

    // ---------- эффекты ----------
    private static final boolean PARTICLES = true;
    private static final boolean SOUND = true;

    // Убирать огонь на экране, когда игрок горит
    private static final boolean HIDE_FIRE_OVERLAY = true;

    // Количество частиц взрыва (0 = ничего не спавнить)
    private static final int EXPLOSION_PARTICLES = 2;
    // Размер каждой вспышки (1.0 = стандартный, 0.5 = вдвое меньше)
    private static final double EXPLOSION_SIZE = 0.22;
    // Разброс частиц вокруг цели (множитель от размеров хитбокса)
    private static final double EXPLOSION_SPREAD = 1.2;

    // Громкость и высота звука взрыва
    private static final float SOUND_VOLUME = 4.0f;
    private static final float SOUND_PITCH_MULTIPLIER = 0.7f;

    // ---------- перл ----------
    private static final double PEARL_OFFSET = 1.5;
    private static final double PEARL_MAX_ERROR = 3.0;
    private static final boolean RESTORE_ROTATION = true;

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(
                    Identifier.fromNamespaceAndPath(STapMod.MODID, "main"));

    private static final KeyMapping PEARL_KEY =
            new KeyMapping("key.stap.pearl", InputConstants.KEY_Z, CATEGORY);

    private static final KeyMapping LOCK_KEY =
            new KeyMapping("key.stap.lock", InputConstants.KEY_X, CATEGORY);

    private static final KeyMapping PLACE_KEY =
            new KeyMapping("key.stap.place", InputConstants.KEY_V, CATEGORY);

    // Ставить блоки на двери, люки, сундуки и т.д. без шифта (V — вкл/выкл)
    private static boolean placeWithoutShift = true;

    private static int ticksLeft = 0;

    private static Entity comboTarget = null;
    private static int comboHits = 0;
    private static int comboTimer = 0;

    // ---------- блокировка камеры ----------
    private static boolean cameraLocked = false;
    private static float lockYaw = 0f;
    private static float lockPitch = 0f;
    private static LocalPlayer lockOwner = null;

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(PEARL_KEY);
        event.register(LOCK_KEY);
        event.register(PLACE_KEY);
    }

    // ================= удар =================
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null || mc.level == null || event.getEntity() != mc.player) {
            return;
        }

        Entity target = event.getTarget();
        RandomSource rnd = mc.level.getRandom();

        // Эффект взрыва TNT
        if (PARTICLES && EXPLOSION_PARTICLES > 0) {
            double cx = target.getX();
            double cy = target.getY() + target.getBbHeight() * 0.5;
            double cz = target.getZ();

            for (int i = 0; i < EXPLOSION_PARTICLES; i++) {
                double x = cx + (rnd.nextDouble() - 0.5) * target.getBbWidth() * EXPLOSION_SPREAD;
                double y = cy + (rnd.nextDouble() - 0.5) * target.getBbHeight() * 0.5 * EXPLOSION_SPREAD;
                double z = cz + (rnd.nextDouble() - 0.5) * target.getBbWidth() * EXPLOSION_SPREAD;

                mc.level.addParticle(ParticleTypes.EXPLOSION, x, y, z, EXPLOSION_SIZE, 0.0, 0.0);
            }
        }

        // Звук взрыва TNT
        if (SOUND) {
            float pitch = (1.0f + (rnd.nextFloat() - rnd.nextFloat()) * 0.2f) * SOUND_PITCH_MULTIPLIER;

            mc.level.playLocalSound(
                    target.getX(),
                    target.getY(),
                    target.getZ(),
                    SoundEvents.GENERIC_EXPLODE.value(), // если у вас SoundEvent, а не Holder — уберите .value()
                    SoundSource.BLOCKS,
                    SOUND_VOLUME,
                    pitch,
                    false
            );
        }

        // S-tap
        if (isHitSuccessful(target)) {
            if (target == comboTarget && comboTimer > 0) {
                comboHits++;
            } else {
                comboTarget = target;
                comboHits = 1;
            }

            comboTimer = COMBO_TIMEOUT_TICKS;

            if (comboHits >= STAP_FROM_HIT) {
                ticksLeft = DURATION_TICKS;
            }
        }
    }

    private static boolean isHitSuccessful(Entity target) {
        if (!(target instanceof LivingEntity living)) {
            return true;
        }

        return living.isAlive() && living.hurtTime == 0;
    }

    // ================= тик =================
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();

        if (comboTimer > 0 && --comboTimer == 0) {
            comboTarget = null;
            comboHits = 0;
        }

        // Нет игрока
        if (mc.player == null || (cameraLocked && mc.player != lockOwner)) {
            cameraLocked = false;
            lockOwner = null;
        }

        if (mc.player == null) {
            ticksLeft = 0;
            return;
        }

        if (mc.screen != null) {
            ticksLeft = 0;
            return;
        }

        while (LOCK_KEY.consumeClick()) {
            cameraLocked = !cameraLocked;

            if (cameraLocked) {
                lockYaw = mc.player.getYRot();
                lockPitch = mc.player.getXRot();
                lockOwner = mc.player;
            } else {
                lockOwner = null;
            }

            mc.player.displayClientMessage(
                    Component.literal(
                            cameraLocked ? "Камера заблокирована" : "Камера разблокирована"
                    ),
                    true
            );
        }

        while (PLACE_KEY.consumeClick()) {
            placeWithoutShift = !placeWithoutShift;

            mc.player.displayClientMessage(
                    Component.literal(
                            placeWithoutShift
                                    ? "Установка без шифта включена"
                                    : "Установка без шифта выключена"
                    ),
                    true
            );
        }

        while (PEARL_KEY.consumeClick()) {
            throwPearlAtNearestPlayer(mc);
        }

        if (cameraLocked) {
            mc.player.setYRot(lockYaw);
            mc.player.setXRot(lockPitch);
        }

        if (ticksLeft > 0) {
            mc.options.keyDown.setDown(true);
            mc.options.keyUp.setDown(false);

            ticksLeft--;

            if (ticksLeft == 0) {
                KeyMapping.setAll();
            }
        }
    }

    // ================= блокировка камеры =================

    private static void syncLock(LocalPlayer player) {
        if (cameraLocked) {
            lockYaw = player.getYRot();
            lockPitch = player.getXRot();
        }
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!cameraLocked) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null || mc.screen != null) {
            return;
        }

        player.setYRot(lockYaw);
        player.setXRot(lockPitch);

        if (!event.getCamera().isDetached()) {
            event.setYaw(lockYaw);
            event.setPitch(lockPitch);
        }
    }

    // ================= огонь на экране =================

    // true = отменить отрисовку оверлея
    @SubscribeEvent
    public static boolean onScreenEffect(RenderBlockScreenEffectEvent event) {
        return HIDE_FIRE_OVERLAY
                && event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.FIRE;
    }

    // ================= установка блоков без шифта =================

    // true = отменить обычный клик (блок уже поставлен здесь)
    @SubscribeEvent
    public static boolean onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!placeWithoutShift || !event.isUseItem()) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        // Верхом не трогаем: "шифт" ссадил бы игрока
        if (player == null || mc.level == null || mc.gameMode == null
                || player.isSpectator() || player.isPassenger()
                || player.isShiftKeyDown()
                || !(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != BlockHitResult.Type.BLOCK) {
            return false;
        }

        InteractionHand hand = event.getHand();
        ItemStack stack = player.getItemInHand(hand);

        if (!(stack.getItem() instanceof BlockItem blockItem)
                || !stack.isItemEnabled(mc.level.enabledFeatures())
                || !isActivatable(mc, hit.getBlockPos(), blockItem.getBlock())
                || !canPlace(mc, player, hand, stack, blockItem, hit)) {
            return false;
        }

        // Шифт "нажат" только на время этого клика
        Input original = player.input.keyPresses;
        Input sneaking = new Input(
                original.forward(), original.backward(),
                original.left(), original.right(),
                original.jump(), true, original.sprint()
        );

        InteractionResult result;

        player.input.keyPresses = sneaking;
        player.connection.send(new ServerboundPlayerInputPacket(sneaking));

        try {
            result = mc.gameMode.useItemOn(player, hand, hit);
        } finally {
            player.input.keyPresses = original;
            player.connection.send(new ServerboundPlayerInputPacket(original));
        }

        event.setSwingHand(result instanceof InteractionResult.Success success
                && success.swingSource() == InteractionResult.SwingSource.CLIENT);

        return true;
    }

    // Блоки, которые срабатывают от правого клика
    private static boolean isActivatable(Minecraft mc, BlockPos pos, Block placed) {
        BlockState state = mc.level.getBlockState(pos);
        Block block = state.getBlock();

        // Свеча на торт и зарядка якоря светокамнем работают как обычно
        if (block instanceof CakeBlock) {
            return !(placed instanceof CandleBlock);
        }

        if (block instanceof RespawnAnchorBlock) {
            return placed.asItem() != Items.GLOWSTONE;
        }

        return block instanceof DoorBlock
                || block instanceof TrapDoorBlock
                || block instanceof FenceGateBlock
                || block instanceof ButtonBlock
                || block instanceof LeverBlock
                || block instanceof AbstractChestBlock<?>
                || block instanceof BedBlock
                || block instanceof NoteBlock
                || block instanceof JukeboxBlock
                || block instanceof RepeaterBlock
                || block instanceof ComparatorBlock
                || block instanceof DaylightDetectorBlock
                || block instanceof BellBlock
                || block instanceof SignBlock
                || block instanceof DragonEggBlock
                // верстак, печь, бочка, воронка, наковальня и всё остальное с меню
                || state.getMenuProvider(mc.level, pos) != null;
    }

    // Если предмет сюда не поставить (например, морковь на дверь) — обычный клик
    private static boolean canPlace(Minecraft mc, LocalPlayer player, InteractionHand hand,
                                    ItemStack stack, BlockItem item, BlockHitResult hit) {
        BlockPlaceContext context = new BlockPlaceContext(player, hand, stack, hit);

        if (!context.canPlace()) {
            return false;
        }

        // Факелы, головы и т.п.: настенный вариант игра проверит сама
        if (item instanceof StandingAndWallBlockItem) {
            return true;
        }

        BlockState state = item.getBlock().getStateForPlacement(context);

        return state != null && state.canSurvive(mc.level, context.getClickedPos());
    }

    // ================= перл =================

    private static void throwPearlAtNearestPlayer(Minecraft mc) {
        LocalPlayer player = mc.player;

        if (player == null || mc.level == null || mc.gameMode == null) {
            return;
        }

        Inventory inv = player.getInventory();

        int pearlSlot = -1;

        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i).is(Items.ENDER_PEARL)) {
                pearlSlot = i;
                break;
            }
        }

        if (pearlSlot == -1) {
            boolean inBackpack = false;

            for (int i = 9; i < 36; i++) {
                if (inv.getItem(i).is(Items.ENDER_PEARL)) {
                    inBackpack = true;
                    break;
                }
            }

            player.displayClientMessage(
                    Component.literal(
                            inBackpack ? "Перл есть, но не в хотбаре" : "Перлов нет"
                    ),
                    true
            );

            return;
        }

        AbstractClientPlayer nearest = findNearestPlayer(mc);

        if (nearest == null) {
            player.displayClientMessage(
                    Component.literal("Рядом нет игроков"),
                    true
            );
            return;
        }

        float[] aim = computePearlAim(player, nearest);

        if (aim == null) {
            player.displayClientMessage(
                    Component.literal("Игрок слишком далеко для броска"),
                    true
            );
            return;
        }

        int prevSlot = inv.getSelectedSlot();

        float prevYaw = player.getYRot();
        float prevPitch = player.getXRot();

        inv.setSelectedSlot(pearlSlot);

        player.setYRot(aim[0]);
        player.setXRot(aim[1]);

        mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        player.swing(InteractionHand.MAIN_HAND);

        inv.setSelectedSlot(prevSlot);

        if (RESTORE_ROTATION) {
            player.setYRot(prevYaw);
            player.setXRot(prevPitch);
        }

        syncLock(player);
    }

    private static AbstractClientPlayer findNearestPlayer(Minecraft mc) {
        AbstractClientPlayer best = null;
        double bestDist = Double.MAX_VALUE;

        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player || p.isSpectator() || !p.isAlive()) {
                continue;
            }

            double d = mc.player.distanceToSqr(p);

            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }

        return best;
    }

    private static float[] computePearlAim(LocalPlayer player, Entity target) {
        Vec3 start = new Vec3(
                player.getX(),
                player.getEyeY() - 0.1,
                player.getZ()
        );

        double hx = target.getX() - player.getX();
        double hz = target.getZ() - player.getZ();

        double hd = Math.sqrt(hx * hx + hz * hz);

        double destX = target.getX();
        double destZ = target.getZ();

        if (hd > 1.0e-4) {
            destX -= hx / hd * PEARL_OFFSET;
            destZ -= hz / hd * PEARL_OFFSET;
        }

        double destY = target.getY();

        double dx = destX - start.x;
        double dz = destZ - start.z;

        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;

        double yawRad = yaw * (Math.PI / 180.0);

        Vec3 pv = player.getDeltaMovement();

        double vx0 = pv.x;
        double vz0 = pv.z;
        double vy0 = player.onGround() ? 0.0 : pv.y;

        float bestPitch = 0f;
        double bestErr = Double.MAX_VALUE;

        for (float pitch = 45f; pitch >= -89f; pitch -= 0.25f) {
            double pr = pitch * (Math.PI / 180.0);

            double vx = -Math.sin(yawRad) * Math.cos(pr) * 1.5 + vx0;
            double vy = -Math.sin(pr) * 1.5 + vy0;
            double vz = Math.cos(yawRad) * Math.cos(pr) * 1.5 + vz0;

            double x = start.x;
            double y = start.y;
            double z = start.z;

            for (int t = 0; t < 300; t++) {
                double nx = x + vx;
                double ny = y + vy;
                double nz = z + vz;

                if (y >= destY && ny < destY) {
                    double k = (y - destY) / (y - ny);

                    double cx = x + (nx - x) * k;
                    double cz = z + (nz - z) * k;

                    double err = Math.hypot(cx - destX, cz - destZ);

                    if (err < bestErr - 0.01) {
                        bestErr = err;
                        bestPitch = pitch;
                    }

                    break;
                }

                x = nx;
                y = ny;
                z = nz;

                vx *= 0.99;
                vy = vy * 0.99 - 0.03;
                vz *= 0.99;

                if (y < destY - 64) {
                    break;
                }
            }
        }

        if (bestErr > PEARL_MAX_ERROR) {
            return null;
        }

        return new float[]{yaw, bestPitch};
    }
}
