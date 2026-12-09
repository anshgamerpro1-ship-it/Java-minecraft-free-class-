package com.example.villagertalk;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mod(VillagerTalkMod.MODID)
public class VillagerTalkMod {
    public static final String MODID = "villagertalk";
    private static final Random RANDOM = new Random();
    public static boolean isVillagerMicOn = false;

    private static final String EMBEDDED_GEMINI_API_KEY = "";
    private static final String GEMINI_MODEL = "gemini-2.5-flash";

    private static final Map<UUID, String> VILLAGER_NAMES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> VILLAGER_VOICE_INDEX = new ConcurrentHashMap<>();
    private static final Map<UUID, SimpleContainer> VILLAGER_INVENTORIES = new ConcurrentHashMap<>();
    private static final Map<UUID, SteveCommand> STEVE_COMMANDS = new ConcurrentHashMap<>();

    public enum SteveActionMode {
        IDLE,
        FOLLOW,
        CHOP_WOOD,
        SPRINT_PATROL,
        BUILD_HOUSE,
        SLEEP_IN_BED,
        EAT_FOOD
    }

    public record SteveCommand(SteveActionMode mode, UUID targetPlayerId, String note) {}

    private static final List<String> VILLAGER_NAME_POOL = List.of(
            "Ramesh", "Suresh", "Mohan", "Sohan", "Gopal",
            "Kishan", "Bhola", "Chotu", "Dinesh", "Mahesh",
            "Harish", "Jagdish", "Lallan", "Munna", "Pappu",
            "Raju", "Shyam", "Tilak", "Umesh", "Vinod"
    );

    private record VillagerSoundProfile(String label, SoundEvent chatSound, SoundEvent hurtSound, float basePitch) {}

    private static final List<VillagerSoundProfile> SOUND_PROFILES = List.of(
            new VillagerSoundProfile("Voice A", SoundEvents.VILLAGER_YES, SoundEvents.VILLAGER_HURT, 0.85F),
            new VillagerSoundProfile("Voice B", SoundEvents.VILLAGER_AMBIENT, SoundEvents.VILLAGER_HURT, 1.05F),
            new VillagerSoundProfile("Voice C", SoundEvents.VILLAGER_TRADE, SoundEvents.VILLAGER_HURT, 1.24F),
            new VillagerSoundProfile("Voice D", SoundEvents.VILLAGER_CELEBRATE, SoundEvents.VILLAGER_HURT, 0.92F)
    );

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    public static final DeferredBlock<Block> TALK_STATION_BLOCK = BLOCKS.register(
            "talk_station",
            () -> new TalkStationBlock(BlockBehaviour.Properties.of()
                    .strength(2.5F)
                    .sound(SoundType.WOOD))
    );

    public static final DeferredItem<BlockItem> TALK_STATION_ITEM = ITEMS.register(
            "talk_station",
            () -> new BlockItem(TALK_STATION_BLOCK.get(), new Item.Properties())
    );

    public static final DeferredHolder<EntityType<?>, EntityType<SteveCompanionEntity>> STEVE_COMPANION = ENTITY_TYPES.register(
            "steve_companion",
            () -> EntityType.Builder.<SteveCompanionEntity>of(SteveCompanionEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(10)
                    .build("steve_companion")
    );

    private static final List<String> GENERAL_DIALOGUES = List.of(
            "Namaste! Aaj gaon mein mausam kaafi badhiya hai.",
            "Hrmm... emeralds hain kya? Trading karni ho toh normal right-click karna!",
            "Raat ko bahar mat ghoomna, zombies aas-paas bhatakte rehte hain.",
            "Iron Golem humari raksha karta hai, usse kabhi mat maarna!",
            "Aaj ka din kaafi mehnat bhara raha, par sab badhiya hai."
    );

    public VillagerTalkMod(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(this::addCreative);
        modEventBus.addListener(this::onRegisterAttributes);
        NeoForge.EVENT_BUS.register(this);
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(TALK_STATION_ITEM.get());
        }
    }

    private void onRegisterAttributes(EntityAttributeCreationEvent event) {
        event.put(STEVE_COMPANION.get(), SteveCompanionEntity.createAttributes().build());
    }

    private static String resolveGeminiApiKey() {
        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        if (EMBEDDED_GEMINI_API_KEY != null && !EMBEDDED_GEMINI_API_KEY.isBlank()) {
            return EMBEDDED_GEMINI_API_KEY.trim();
        }
        return null;
    }

    public static class SteveCompanionEntity extends PathfinderMob {
        private int actionCooldownTicks = 0;
        private int chewTicksRemaining = 0;
        private ItemStack activeFoodStack = new ItemStack(Items.BREAD);
        private BlockPos houseOrigin = null;
        private int houseBuildStep = 0;
        private boolean sleepingInBed = false;

        public SteveCompanionEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
            super(entityType, level);
            this.setCustomName(Component.literal("Steve (AI Human)"));
            this.setCustomNameVisible(true);
            this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
        }

        public static AttributeSupplier.Builder createAttributes() {
            return Mob.createMobAttributes()
                    .add(Attributes.MAX_HEALTH, 24.0D)
                    .add(Attributes.MOVEMENT_SPEED, 0.34D)
                    .add(Attributes.ATTACK_DAMAGE, 5.0D)
                    .add(Attributes.FOLLOW_RANGE, 24.0D);
        }

        @Override
        protected void registerGoals() {
            this.goalSelector.addGoal(0, new FloatGoal(this));
            this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 10.0F));
            this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 1.15D));
            this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
        }

        public void startEatingFood(ItemStack foodStack) {
            this.sleepingInBed = false;
            this.houseOrigin = null;
            this.houseBuildStep = 0;
            this.getNavigation().stop();
            this.setSprinting(false);
            this.activeFoodStack = (foodStack != null && !foodStack.isEmpty()) ? foodStack.copy() : new ItemStack(Items.BREAD);
            this.setItemSlot(EquipmentSlot.MAINHAND, this.activeFoodStack.copy());
            this.chewTicksRemaining = 36;
        }

        private void processChewingStep() {
            if (this.chewTicksRemaining <= 0) {
                return;
            }
            this.setItemSlot(EquipmentSlot.MAINHAND, this.activeFoodStack.copy());
            if (this.chewTicksRemaining % 6 == 0) {
                this.swing(InteractionHand.MAIN_HAND);
                this.level().playSound(
                        null,
                        this.blockPosition(),
                        SoundEvents.GENERIC_EAT,
                        SoundSource.NEUTRAL,
                        0.9F,
                        0.95F + (RANDOM.nextFloat() * 0.15F)
                );
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(
                            new ItemParticleOption(ParticleTypes.ITEM, this.activeFoodStack),
                            this.getX(),
                            this.getEyeY() - 0.1,
                            this.getZ(),
                            5,
                            0.12,
                            0.08,
                            0.12,
                            0.04
                    );
                }
            }
            this.chewTicksRemaining--;
            if (this.chewTicksRemaining == 0) {
                this.level().playSound(
                        null,
                        this.blockPosition(),
                        SoundEvents.PLAYER_BURP,
                        SoundSource.NEUTRAL,
                        0.75F,
                        1.0F
                );
                this.heal(6.0F);
                this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                SteveCommand current = STEVE_COMMANDS.get(this.getUUID());
                if (current != null && current.mode() == SteveActionMode.EAT_FOOD) {
                    STEVE_COMMANDS.put(this.getUUID(), new SteveCommand(SteveActionMode.FOLLOW, current.targetPlayerId(), "finished eating"));
                }
            }
        }

        public void startBuildingHouse() {
            this.sleepingInBed = false;
            this.chewTicksRemaining = 0;
            this.houseOrigin = this.blockPosition().offset(2, 0, 2);
            this.houseBuildStep = 0;
            this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.OAK_PLANKS));
        }

        public void startSleepingInBed() {
            this.houseOrigin = null;
            this.houseBuildStep = 0;
            this.chewTicksRemaining = 0;
            BlockPos bedPos = findNearestBedPos(12);
            if (bedPos == null) {
                bedPos = this.blockPosition().offset(1, 0, 0);
                if (this.level().getBlockState(bedPos).canBeReplaced()) {
                    this.level().setBlockAndUpdate(bedPos, Blocks.RED_BED.defaultBlockState());
                }
            }
            this.getNavigation().moveTo(bedPos.getX() + 0.5, bedPos.getY(), bedPos.getZ() + 0.5, 1.25D);
            if (this.distanceToSqr(bedPos.getX() + 0.5, bedPos.getY(), bedPos.getZ() + 0.5) <= 6.25) {
                this.sleepingInBed = true;
                this.getNavigation().stop();
                this.setSprinting(false);
            }
        }

        @Override
        public void aiStep() {
            super.aiStep();
            if (this.level().isClientSide()) {
                return;
            }
            if (actionCooldownTicks > 0) {
                actionCooldownTicks--;
            }

            SteveCommand cmd = STEVE_COMMANDS.getOrDefault(
                    this.getUUID(),
                    new SteveCommand(SteveActionMode.FOLLOW, null, "human helper")
            );

            if (cmd.mode() == SteveActionMode.EAT_FOOD || this.chewTicksRemaining > 0) {
                if (this.chewTicksRemaining <= 0) {
                    startEatingFood(new ItemStack(Items.BREAD));
                }
                processChewingStep();
                return;
            }

            if (this.getHealth() < this.getMaxHealth() - 4.0F && actionCooldownTicks <= 0) {
                startEatingFood(new ItemStack(Items.COOKED_BEEF));
                actionCooldownTicks = 100;
                return;
            }

            if (cmd.mode() == SteveActionMode.SLEEP_IN_BED) {
                BlockPos bedPos = findNearestBedPos(12);
                if (bedPos != null && this.distanceToSqr(bedPos.getX() + 0.5, bedPos.getY(), bedPos.getZ() + 0.5) > 4.0 && !this.sleepingInBed) {
                    this.getNavigation().moveTo(bedPos.getX() + 0.5, bedPos.getY(), bedPos.getZ() + 0.5, 1.2D);
                } else {
                    this.sleepingInBed = true;
                    this.getNavigation().stop();
                    this.setSprinting(false);
                    if (this.level() instanceof ServerLevel serverLevel && actionCooldownTicks <= 0) {
                        serverLevel.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.2, this.getZ(), 1, 0.1, 0.1, 0.1, 0.01);
                        actionCooldownTicks = 30;
                    }
                }
                return;
            } else {
                this.sleepingInBed = false;
            }

            if (cmd.mode() == SteveActionMode.BUILD_HOUSE) {
                this.setSprinting(false);
                if (this.houseOrigin == null) {
                    startBuildingHouse();
                }
                if (this.houseOrigin != null && actionCooldownTicks <= 0) {
                    stepBuildSmallHouse();
                    actionCooldownTicks = 6;
                }
                return;
            }

            if (cmd.mode() == SteveActionMode.FOLLOW && cmd.targetPlayerId() != null) {
                this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                Player target = this.level().getPlayerByUUID(cmd.targetPlayerId());
                if (target != null && target.isAlive()) {
                    double distSq = this.distanceToSqr(target);
                    if (distSq > 9.0) {
                        this.setSprinting(distSq > 25.0);
                        this.getNavigation().moveTo(target, distSq > 25.0 ? 1.45D : 1.15D);
                    } else {
                        this.setSprinting(false);
                        this.getNavigation().stop();
                    }
                }
            } else if (cmd.mode() == SteveActionMode.SPRINT_PATROL) {
                this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                this.setSprinting(true);
                if (this.getNavigation().isDone()) {
                    double dx = (RANDOM.nextDouble() - 0.5) * 14.0;
                    double dz = (RANDOM.nextDouble() - 0.5) * 14.0;
                    this.getNavigation().moveTo(this.getX() + dx, this.getY(), this.getZ() + dz, 1.45D);
                }
            } else if (cmd.mode() == SteveActionMode.CHOP_WOOD) {
                this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
                this.setSprinting(true);
                BlockPos logPos = findNearestLogPos(8);
                if (logPos != null) {
                    double distSq = this.distanceToSqr(logPos.getX() + 0.5, logPos.getY() + 0.5, logPos.getZ() + 0.5);
                    if (distSq > 6.25) {
                        this.getNavigation().moveTo(logPos.getX() + 0.5, logPos.getY(), logPos.getZ() + 0.5, 1.4D);
                    } else if (actionCooldownTicks <= 0) {
                        this.swing(InteractionHand.MAIN_HAND);
                        this.level().destroyBlock(logPos, true, this);
                        actionCooldownTicks = 12;
                    }
                } else if (this.getNavigation().isDone()) {
                    double dx = (RANDOM.nextDouble() - 0.5) * 12.0;
                    double dz = (RANDOM.nextDouble() - 0.5) * 12.0;
                    this.getNavigation().moveTo(this.getX() + dx, this.getY(), this.getZ() + dz, 1.35D);
                }
            } else {
                this.setSprinting(false);
            }
        }

        private void stepBuildSmallHouse() {
            if (this.houseOrigin == null) {
                return;
            }
            int maxSteps = 44;
            if (houseBuildStep >= maxSteps) {
                STEVE_COMMANDS.put(this.getUUID(), new SteveCommand(SteveActionMode.IDLE, null, "house completed"));
                this.houseOrigin = null;
                this.houseBuildStep = 0;
                return;
            }

            BlockPos targetPos;
            BlockState placeState;

            if (houseBuildStep < 25) {
                int idx = houseBuildStep;
                int x = (idx % 5) - 2;
                int z = (idx / 5) - 2;
                targetPos = houseOrigin.offset(x, -1, z);
                placeState = Blocks.OAK_PLANKS.defaultBlockState();
            } else if (houseBuildStep < 37) {
                int wIdx = houseBuildStep - 25;
                int[][] wallOffsets = {
                        {-2, 0, -2}, {-1, 0, -2}, {0, 0, -2}, {1, 0, -2}, {2, 0, -2},
                        {-2, 0, 2},  {-1, 0, 2},  {0, 0, 2},  {1, 0, 2},  {2, 0, 2},
                        {-2, 0, -1}, {-2, 0, 0}
                };
                int[] off = wallOffsets[wIdx % wallOffsets.length];
                targetPos = houseOrigin.offset(off[0], off[1], off[2]);
                placeState = Blocks.OAK_PLANKS.defaultBlockState();
            } else if (houseBuildStep < 43) {
                int rIdx = houseBuildStep - 37;
                int[][] roofOffsets = {
                        {-2, 2, -2}, {0, 2, -2}, {2, 2, -2},
                        {-2, 2, 2},  {0, 2, 2},  {2, 2, 2}
                };
                int[] off = roofOffsets[rIdx % roofOffsets.length];
                targetPos = houseOrigin.offset(off[0], off[1], off[2]);
                placeState = Blocks.OAK_SLAB.defaultBlockState();
            } else {
                targetPos = houseOrigin.offset(0, 0, 1);
                placeState = Blocks.RED_BED.defaultBlockState();
            }

            this.getNavigation().moveTo(targetPos.getX() + 0.5, targetPos.getY(), targetPos.getZ() + 0.5, 1.2D);
            if (this.level().getBlockState(targetPos).canBeReplaced()) {
                this.swing(InteractionHand.MAIN_HAND);
                this.level().setBlockAndUpdate(targetPos, placeState);
            }
            houseBuildStep++;
        }

        private BlockPos findNearestBedPos(int radius) {
            BlockPos origin = this.blockPosition();
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -2; dy <= 3; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        BlockPos candidate = origin.offset(dx, dy, dz);
                        BlockState state = this.level().getBlockState(candidate);
                        if (state.is(BlockTags.BEDS)) {
                            double d = candidate.distSqr(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = candidate;
                            }
                        }
                    }
                }
            }
            return best;
        }

        private BlockPos findNearestLogPos(int radius) {
            BlockPos origin = this.blockPosition();
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dy = -2; dy <= 6; dy++) {
                    for (int dz = -radius; dz <= radius; dz++) {
                        BlockPos candidate = origin.offset(dx, dy, dz);
                        BlockState state = this.level().getBlockState(candidate);
                        if (state.is(BlockTags.LOGS)) {
                            double d = candidate.distSqr(origin);
                            if (d < bestDist) {
                                bestDist = d;
                                best = candidate;
                            }
                        }
                    }
                }
            }
            return best;
        }

        @Override
        protected InteractionResult mobInteract(Player player, InteractionHand hand) {
            if (!this.level().isClientSide() && hand == InteractionHand.MAIN_HAND) {
                ItemStack held = player.getMainHandItem();
                if (!held.isEmpty() && held.getFoodProperties(this) != null) {
                    ItemStack oneFood = held.copy();
                    oneFood.setCount(1);
                    held.shrink(1);
                    STEVE_COMMANDS.put(this.getUUID(), new SteveCommand(SteveActionMode.EAT_FOOD, player.getUUID(), "eating player food"));
                    this.startEatingFood(oneFood);
                    player.sendSystemMessage(
                            Component.literal("[Steve] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                                    .append(Component.literal("Dhanyavaad! Main abhi " + oneFood.getHoverName().getString() + " chaba kar kha raha hoon.").withStyle(ChatFormatting.WHITE))
                    );
                    return InteractionResult.SUCCESS;
                }
                STEVE_COMMANDS.put(this.getUUID(), new SteveCommand(SteveActionMode.FOLLOW, player.getUUID(), "following player"));
                player.sendSystemMessage(
                        Component.literal("[Steve] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                                .append(Component.literal("Main aa gaya! Bolo: 'lakdi kaato', 'ghar banao', 'bed mein so jao', 'khana khao', ya 'daudo'.").withStyle(ChatFormatting.WHITE))
                );
                return InteractionResult.SUCCESS;
            }
            return super.mobInteract(player, hand);
        }
    }

    private static VillagerSoundProfile getSoundProfileForVillager(Villager villager) {
        int idx = VILLAGER_VOICE_INDEX.computeIfAbsent(villager.getUUID(), id -> {
            int hash = Math.abs((int) (id.getMostSignificantBits() ^ id.getLeastSignificantBits()));
            return hash % SOUND_PROFILES.size();
        });
        return SOUND_PROFILES.get(idx);
    }

    public static String getOrAssignVillagerName(Villager villager) {
        if (villager.hasCustomName() && villager.getCustomName() != null) {
            String custom = villager.getCustomName().getString().trim();
            if (!custom.isEmpty()) {
                VILLAGER_NAMES.putIfAbsent(villager.getUUID(), custom);
                return custom;
            }
        }

        String assigned = VILLAGER_NAMES.computeIfAbsent(villager.getUUID(), id -> {
            int idx = Math.abs((int) (id.getMostSignificantBits() ^ id.getLeastSignificantBits())) % VILLAGER_NAME_POOL.size();
            String baseName = VILLAGER_NAME_POOL.get(idx);
            String shortTag = Integer.toHexString(Math.abs(id.hashCode()) % 0xFFF).toUpperCase(Locale.ROOT);
            return baseName + " #" + shortTag;
        });

        if (!villager.hasCustomName()) {
            villager.setCustomName(Component.literal(assigned));
            villager.setCustomNameVisible(true);
        }
        return assigned;
    }

    private static String getVillagerSpeakerLabel(Villager villager) {
        String name = getOrAssignVillagerName(villager);
        String role = getProfessionTitle(villager.getVillagerData().getProfession());
        VillagerSoundProfile profile = getSoundProfileForVillager(villager);
        return name + " (" + role + " | " + profile.label() + ")";
    }

    private static void playDistinctVillagerSound(Level level, Villager villager, boolean isHurt) {
        VillagerSoundProfile profile = getSoundProfileForVillager(villager);
        float pitch = profile.basePitch() + (RANDOM.nextFloat() - 0.5F) * 0.08F;
        SoundEvent sound = isHurt ? profile.hurtSound() : profile.chatSound();
        level.playSound(null, villager.blockPosition(), sound, SoundSource.NEUTRAL, 1.0F, pitch);
    }

    @SubscribeEvent
    public void onVillagerHit(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Villager villager)) {
            return;
        }
        if (!(villager.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        getOrAssignVillagerName(villager);
        double x = villager.getX() + 0.35;
        double y = villager.getEyeY() + 0.35;
        double z = villager.getZ();

        serverLevel.sendParticles(ParticleTypes.SPLASH, x, y, z, 6, 0.15, 0.20, 0.15, 0.03);
        serverLevel.sendParticles(ParticleTypes.DRIPPING_WATER, x, y, z, 4, 0.12, 0.15, 0.12, 0.01);
        playDistinctVillagerSound(serverLevel, villager, true);
    }

    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Villager villager) {
            getOrAssignVillagerName(villager);
            getSoundProfileForVillager(villager);
            getOrCreateInventory(villager);
        }
    }

    public static SimpleContainer getOrCreateInventory(Villager villager) {
        return VILLAGER_INVENTORIES.computeIfAbsent(villager.getUUID(), id -> {
            SimpleContainer inv = new SimpleContainer(9);
            SimpleContainer vanillaInv = villager.getInventory();
            for (int i = 0; i < Math.min(vanillaInv.getContainerSize(), inv.getContainerSize()); i++) {
                ItemStack existing = vanillaInv.getItem(i);
                if (!existing.isEmpty()) {
                    inv.setItem(i, existing.copy());
                }
            }
            return inv;
        });
    }

    private static boolean giveItemToVillager(Villager villager, ItemStack stackToGive) {
        if (stackToGive.isEmpty()) {
            return false;
        }
        SimpleContainer inv = getOrCreateInventory(villager);
        ItemStack singleOrAll = stackToGive.copy();
        ItemStack remainder = inv.addItem(singleOrAll);
        if (remainder.getCount() >= singleOrAll.getCount()) {
            return false;
        }
        int acceptedCount = singleOrAll.getCount() - remainder.getCount();
        stackToGive.shrink(acceptedCount);

        ItemStack acceptedStack = singleOrAll.copy();
        acceptedStack.setCount(acceptedCount);

        if (acceptedStack.getItem() instanceof SwordItem) {
            villager.setItemSlot(EquipmentSlot.MAINHAND, acceptedStack.copy());
        }
        return true;
    }

    private static boolean equipBestSwordFromInventory(Villager villager) {
        SimpleContainer inv = getOrCreateInventory(villager);
        ItemStack bestSword = ItemStack.EMPTY;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item.getItem() instanceof SwordItem) {
                if (bestSword.isEmpty() || item.getMaxDamage() > bestSword.getMaxDamage()) {
                    bestSword = item;
                }
            }
        }
        if (!bestSword.isEmpty()) {
            villager.setItemSlot(EquipmentSlot.MAINHAND, bestSword.copy());
            return true;
        }
        return false;
    }

    private static SteveCompanionEntity getOrSpawnSteve(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        List<SteveCompanionEntity> nearby = serverLevel.getEntitiesOfClass(
                SteveCompanionEntity.class,
                player.getBoundingBox().inflate(32.0)
        );
        if (!nearby.isEmpty()) {
            return nearby.stream().min(Comparator.comparingDouble(s -> s.distanceToSqr(player))).get();
        }
        SteveCompanionEntity steve = STEVE_COMPANION.get().create(serverLevel);
        if (steve != null) {
            steve.moveTo(player.getX() + 1.5, player.getY(), player.getZ() + 1.5, player.getYRot(), 0.0F);
            serverLevel.addFreshEntity(steve);
            STEVE_COMMANDS.put(steve.getUUID(), new SteveCommand(SteveActionMode.FOLLOW, player.getUUID(), "spawned for player"));
        }
        return steve;
    }

    private static SteveActionMode parseSteveModeFromText(String lower) {
        if (lower.contains("khana") || lower.contains("kha ") || lower.contains("khao") || lower.contains("chaba") || lower.contains("eat") || lower.contains("food") || lower.contains("bhook")) {
            return SteveActionMode.EAT_FOOD;
        }
        if (lower.contains("bed") || lower.contains("so ") || lower.contains("soja") || lower.contains("so jao") || lower.contains("sleep")) {
            return SteveActionMode.SLEEP_IN_BED;
        }
        if (lower.contains("ghar") || lower.contains("house") || lower.contains("home") || lower.contains("banao") || lower.contains("build")) {
            return SteveActionMode.BUILD_HOUSE;
        }
        if (lower.contains("lakdi") || lower.contains("wood") || lower.contains("chop") || lower.contains("tree") || lower.contains("kaat")) {
            return SteveActionMode.CHOP_WOOD;
        }
        if (lower.contains("daud") || lower.contains("run") || lower.contains("bhag") || lower.contains("sprint") || lower.contains("patrol")) {
            return SteveActionMode.SPRINT_PATROL;
        }
        if (lower.contains("ruk") || lower.contains("stop") || lower.contains("idle") || lower.contains("wait")) {
            return SteveActionMode.IDLE;
        }
        if (lower.contains("steve") || lower.contains("follow") || lower.contains("saath") || lower.contains("aao")) {
            return SteveActionMode.FOLLOW;
        }
        return null;
    }

    @SubscribeEvent
    public void onPlayerChat(ServerChatEvent event) {
        if (!isVillagerMicOn) {
            return;
        }

        ServerPlayer player = event.getPlayer();
        String typedText = event.getRawText().trim();
        if (typedText.isEmpty()) {
            return;
        }

        String lower = typedText.toLowerCase(Locale.ROOT);
        SteveActionMode requestedMode = parseSteveModeFromText(lower);
        String apiKey = resolveGeminiApiKey();

        if (requestedMode != null || lower.contains("steve")) {
            SteveCompanionEntity steve = getOrSpawnSteve(player);
            if (steve != null) {
                SteveActionMode finalMode = requestedMode != null ? requestedMode : SteveActionMode.FOLLOW;
                STEVE_COMMANDS.put(steve.getUUID(), new SteveCommand(finalMode, player.getUUID(), typedText));
                if (finalMode == SteveActionMode.EAT_FOOD) {
                    ItemStack held = player.getMainHandItem();
                    ItemStack chosenFood = (!held.isEmpty() && held.getFoodProperties(steve) != null)
                            ? held.copyWithCount(1)
                            : new ItemStack(Items.BREAD);
                    if (!held.isEmpty() && held.getFoodProperties(steve) != null) {
                        held.shrink(1);
                    }
                    steve.startEatingFood(chosenFood);
                } else if (finalMode == SteveActionMode.BUILD_HOUSE) {
                    steve.startBuildingHouse();
                } else if (finalMode == SteveActionMode.SLEEP_IN_BED) {
                    steve.startSleepingInBed();
                }

                String defaultMsg = switch (finalMode) {
                    case EAT_FOOD -> "Haan! Main abhi achhe se chaba kar khana kha raha hoon.";
                    case SLEEP_IN_BED -> "Theek hai, main bed ke paas ja kar aram se so raha hoon.";
                    case BUILD_HOUSE -> "Samajh gaya! Main apne liye ek chhota sa ghar aur bed bana raha hoon.";
                    case CHOP_WOOD -> "Samajh gaya! Main daud kar aas-paas ki lakdiyan kaat raha hoon.";
                    case SPRINT_PATROL -> "Haan! Main tez daud kar aas-paas ghoom raha hoon.";
                    case IDLE -> "Theek hai, main yahin ruk jata hoon.";
                    case FOLLOW -> "Main aa gaya! Batao kya kaam karna hai?";
                };

                if (apiKey != null) {
                    requestGeminiReply(apiKey, "Steve (Human AI Companion)", "Command: " + typedText + ". Confirm action in 1 short Hinglish sentence.").whenComplete((aiText, err) -> {
                        String reply = (aiText != null && !aiText.isBlank()) ? aiText.trim() : defaultMsg;
                        if (player.getServer() != null) {
                            player.getServer().execute(() -> player.sendSystemMessage(
                                    Component.literal("[Steve AI] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                                            .append(Component.literal(reply).withStyle(ChatFormatting.WHITE))
                            ));
                        }
                    });
                } else {
                    player.sendSystemMessage(
                            Component.literal("[Steve AI] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                                    .append(Component.literal(defaultMsg).withStyle(ChatFormatting.WHITE))
                    );
                }
                return;
            }
        }

        List<Villager> nearbyVillagers = player.level().getEntitiesOfClass(
                Villager.class,
                player.getBoundingBox().inflate(8.0)
        );

        if (nearbyVillagers.isEmpty()) {
            return;
        }

        Villager closest = nearbyVillagers.stream()
                .min(Comparator.comparingDouble(v -> v.distanceToSqr(player)))
                .orElse(nearbyVillagers.get(0));

        String speakerLabel = getVillagerSpeakerLabel(closest);

        if (lower.contains("naam") || lower.contains("name") || lower.contains("kaun")) {
            String myName = getOrAssignVillagerName(closest);
            sendVillagerMessage(player, closest, speakerLabel, "Mera naam " + myName + " hai! Tumhara kya naam hai?");
            return;
        }

        if (lower.contains("talwar") || lower.contains("sword")) {
            ItemStack held = player.getMainHandItem();
            if (held.getItem() instanceof SwordItem && giveItemToVillager(closest, held)) {
                String msg = "Dhanyavaad! Maine talwar apni inventory mein rakh li aur haath mein pakad li!";
                sendVillagerMessage(player, closest, speakerLabel, msg);
                return;
            } else if (equipBestSwordFromInventory(closest)) {
                String msg = "Haan, meri inventory mein talwar hai — main tayyar hoon!";
                sendVillagerMessage(player, closest, speakerLabel, msg);
                return;
            }
        }

        if (apiKey != null) {
            requestGeminiReply(apiKey, speakerLabel, typedText).whenComplete((aiText, err) -> {
                String finalReply = (aiText != null && !aiText.isBlank())
                        ? aiText.trim()
                        : getSmartChatReply(closest, typedText);
                if (player.getServer() != null) {
                    player.getServer().execute(() -> sendVillagerMessage(player, closest, speakerLabel, finalReply));
                }
            });
        } else {
            String fallbackReply = getSmartChatReply(closest, typedText);
            sendVillagerMessage(player, closest, speakerLabel, fallbackReply);
        }
    }

    private static void sendVillagerMessage(ServerPlayer player, Villager villager, String speakerLabel, String reply) {
        Component villagerChatMsg = Component.literal("[" + speakerLabel + "] ")
                .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                .append(Component.literal(reply).withStyle(ChatFormatting.WHITE));
        player.sendSystemMessage(villagerChatMsg);
        playDistinctVillagerSound(player.level(), villager, false);
    }

    private static CompletableFuture<String> requestGeminiReply(String apiKey, String speakerLabel, String playerMessage) {
        String prompt = "You are " + speakerLabel + " in Minecraft. Act human-like, helpful, and responsive. "
                + "Reply in short, natural Hinglish or Hindi (max 1-2 short sentences, no markdown). "
                + "Message: " + playerMessage;

        String jsonBody = "{\"contents\":[{\"parts\":[{\"text\":\"" + escapeJson(prompt) + "\"}]}]}";
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + GEMINI_MODEL + ":generateContent";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("x-goog-api-key", apiKey)
                .timeout(Duration.ofSeconds(12))
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        return HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        return null;
                    }
                    return extractTextFromGeminiJson(response.body());
                })
                .exceptionally(ex -> null);
    }

    private static String escapeJson(String text) {
        return text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", " ")
                .replace("\r", " ");
    }

    private static String extractTextFromGeminiJson(String body) {
        if (body == null) return null;
        Matcher matcher = Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(body);
        if (matcher.find()) {
            String raw = matcher.group(1);
            return raw.replace("\\n", " ")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .trim();
        }
        return null;
    }

    private static String getSmartChatReply(Villager villager, String playerMessage) {
        String lower = playerMessage.toLowerCase(Locale.ROOT);
        VillagerProfession prof = villager.getVillagerData().getProfession();

        if (lower.contains("hi") || lower.contains("hello") || lower.contains("namaste")) {
            return "Namaste dost! Kaho, aaj kya baat karni hai?";
        }
        if (lower.contains("inventory") || lower.contains("saman") || lower.contains("item")) {
            SimpleContainer inv = getOrCreateInventory(villager);
            int usedSlots = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (!inv.getItem(i).isEmpty()) usedSlots++;
            }
            return "Meri inventory mein abhi " + usedSlots + "/" + inv.getContainerSize() + " slots bhare hain.";
        }
        if (lower.contains("trade") || lower.contains("emerald") || lower.contains("bhao")) {
            return "Hrmm! Emerald ya saman chahiye toh mere paas aakar normal right-click kar lo.";
        }
        if (lower.contains("book") || lower.contains("mending") || lower.contains("enchant")) {
            return "Mere paas achi kitabein aur trading options hain, hrmm!";
        }
        if (lower.contains("farm") || lower.contains("wheat") || lower.contains("food") || lower.contains("khana")) {
            return "Khet mein fasal tayyar ho rahi hai, gaon mein bhookh nahi rahegi!";
        }
        if (lower.contains("zombie") || lower.contains("raat") || lower.contains("night")) {
            return "Raat hote hi ghar ya roshni ke paas rehna, zombies khatarnak hote hain.";
        }

        if (prof == VillagerProfession.FARMER) {
            return "Khet ki dekhbhal chal rahi hai — " + getDialogueForVillager(villager);
        } else if (prof == VillagerProfession.LIBRARIAN) {
            return "Kitabon ki duniya alag hi hai — " + getDialogueForVillager(villager);
        }
        return getDialogueForVillager(villager);
    }

    public static class TalkStationBlock extends Block {
        public TalkStationBlock(Properties properties) {
            super(properties);
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
            super.onPlace(state, level, pos, oldState, isMoving);
            if (!level.isClientSide()) {
                level.players().forEach(p -> {
                    if (p.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 64.0) {
                        p.sendSystemMessage(
                                Component.literal("[System] ").withStyle(ChatFormatting.GREEN)
                                        .append(Component.literal("Talk Station placed! Chat mein likho ya right-click karo.").withStyle(ChatFormatting.WHITE))
                        );
                    }
                });
            }
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
            if (!level.isClientSide()) {
                if (!isVillagerMicOn) {
                    player.sendSystemMessage(
                            Component.literal("[System] ").withStyle(ChatFormatting.RED)
                                    .append(Component.literal("Villager Mic OFF hai! Pause Menu (ESC) mein Mic ON karo.").withStyle(ChatFormatting.YELLOW))
                    );
                    return InteractionResult.CONSUME;
                }

                List<Villager> nearby = level.getEntitiesOfClass(Villager.class, new AABB(pos).inflate(10.0));
                if (nearby.isEmpty()) {
                    player.sendSystemMessage(
                            Component.literal("[System] ").withStyle(ChatFormatting.YELLOW)
                                    .append(Component.literal("Aas-paas koi villager nahi mila.").withStyle(ChatFormatting.WHITE))
                    );
                } else {
                    for (Villager v : nearby) {
                        String speakerLabel = getVillagerSpeakerLabel(v);
                        String line = "Yeh naya yantra kya hai? " + getDialogueForVillager(v);
                        player.sendSystemMessage(
                                Component.literal("[" + speakerLabel + "] ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                                        .append(Component.literal(line).withStyle(ChatFormatting.WHITE))
                        );
                        playDistinctVillagerSound(level, v, false);
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
    }

    @SubscribeEvent
    public void onVillagerInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !isVillagerMicOn) {
            return;
        }
        if (!(event.getTarget() instanceof Villager villager)) {
            return;
        }
        Player player = event.getEntity();
        if (player.isShiftKeyDown()) {
            if (!event.getLevel().isClientSide()) {
                ItemStack held = player.getMainHandItem();
                String speakerLabel = getVillagerSpeakerLabel(villager);
                if (!held.isEmpty() && giveItemToVillager(villager, held)) {
                    String msg = "Dhanyavaad! Maine " + held.getHoverName().getString() + " apni inventory mein rakh liya.";
                    player.sendSystemMessage(
                            Component.literal("[" + speakerLabel + "] ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                                    .append(Component.literal(msg).withStyle(ChatFormatting.WHITE))
                    );
                } else {
                    String reply = getDialogueForVillager(villager);
                    player.sendSystemMessage(
                            Component.literal("[" + speakerLabel + "] ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                                    .append(Component.literal(reply).withStyle(ChatFormatting.WHITE))
                    );
                }
                playDistinctVillagerSound(event.getLevel(), villager, false);
            }
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    private static String getProfessionTitle(VillagerProfession profession) {
        if (profession == VillagerProfession.FARMER) return "Kisan Villager";
        if (profession == VillagerProfession.LIBRARIAN) return "Librarian Villager";
        if (profession == VillagerProfession.ARMORER) return "Armorer Villager";
        if (profession == VillagerProfession.WEAPONSMITH) return "Weaponsmith Villager";
        if (profession == VillagerProfession.CLERIC) return "Cleric Villager";
        if (profession == VillagerProfession.NITWIT) return "Aalsi Villager";
        return "Gaonwala";
    }

    private static String getDialogueForVillager(Villager villager) {
        VillagerProfession profession = villager.getVillagerData().getProfession();
        if (profession == VillagerProfession.FARMER) {
            List<String> lines = List.of("Khet mein fasal achhi ugi hai! Wheat aur carrots chahiye?", "Baarish ho jaye toh kheti aur bhi achhi hogi.");
            return lines.get(RANDOM.nextInt(lines.size()));
        } else if (profession == VillagerProfession.LIBRARIAN) {
            List<String> lines = List.of("Mending ki enchanted book dhoondh rahe ho kya? Bahut keemti hai!", "Kitabein padhne se dimaag tez hota hai, hrmm.");
            return lines.get(RANDOM.nextInt(lines.size()));
        } else if (profession == VillagerProfession.WEAPONSMITH || profession == VillagerProfession.ARMORER) {
            List<String> lines = List.of("Bhatti kaafi garam hai! Naya armor ya talwar chahiye?", "Bina achhe armor ke Nether mein mat jaana.");
            return lines.get(RANDOM.nextInt(lines.size()));
        } else if (profession == VillagerProfession.NITWIT) {
            return "Hrmm... mujhe kaam karne ka bilkul mann nahi hai, sone do.";
        }
        return GENERAL_DIALOGUES.get(RANDOM.nextInt(GENERAL_DIALOGUES.size()));
    }

    @EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    public static class ClientPauseMenuEvents {
        @SubscribeEvent
        public static void onScreenInit(ScreenEvent.Init.Post event) {
            if (event.getScreen() instanceof PauseScreen pauseScreen) {
                int x = pauseScreen.width / 2 - 102;
                int y = pauseScreen.height / 4 + 128;
                event.addListener(new MicToggleButton(x, y, 204, 20));
            }
        }
    }

    public static class MicToggleButton extends Button {
        public MicToggleButton(int x, int y, int width, int height) {
            super(x, y, width, height, getButtonLabel(), button -> {
                isVillagerMicOn = !isVillagerMicOn;
                button.setMessage(getButtonLabel());
                button.setTooltip(Tooltip.create(getButtonTooltip()));
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.player.displayClientMessage(
                            isVillagerMicOn
                                    ? Component.literal("Villager Mic: ON (Chat mein likhein ya Shift + Right-Click karein)").withStyle(ChatFormatting.GREEN)
                                    : Component.literal("Villager Mic: OFF (Villagers baat nahi karenge)").withStyle(ChatFormatting.RED),
                            true
                    );
                }
            }, DEFAULT_NARRATION);
            this.setTooltip(Tooltip.create(getButtonTooltip()));
        }

        private static Component getButtonLabel() {
            return isVillagerMicOn
                    ? Component.literal("    Villager Mic: ON").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                    : Component.literal("    Villager Mic: OFF").withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        }

        private static Component getButtonTooltip() {
            return isVillagerMicOn
                    ? Component.literal("Mic ON hai: Chat mein likh kar ya Shift + Right-Click se baat karein")
                    : Component.literal("Mic OFF hai: Villagers se baat karne ke liye click karke ON karein");
        }

        @Override
        protected void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
            int iconX = this.getX() + 10;
            int iconY = this.getY() + 4;
            int micColor = isVillagerMicOn ? 0xFF55FF55 : 0xFFFF5555;
            guiGraphics.fill(iconX + 2, iconY, iconX + 6, iconY + 6, micColor);
            guiGraphics.fill(iconX, iconY + 4, iconX + 1, iconY + 8, micColor);
            guiGraphics.fill(iconX + 7, iconY + 4, iconX + 8, iconY + 8, micColor);
            guiGraphics.fill(iconX, iconY + 7, iconX + 8, iconY + 8, micColor);
            guiGraphics.fill(iconX + 3, iconY + 8, iconX + 5, iconY + 11, micColor);
            guiGraphics.fill(iconX + 1, iconY + 11, iconX + 7, iconY + 12, micColor);
            if (!isVillagerMicOn) {
                guiGraphics.fill(iconX - 1, iconY + 5, iconX + 9, iconY + 6, 0xFFFF3333);
            }
        }
    }
}
