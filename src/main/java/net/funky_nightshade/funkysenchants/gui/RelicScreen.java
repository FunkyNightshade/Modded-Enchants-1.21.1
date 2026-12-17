package net.funky_nightshade.funkysenchants.gui;

import net.funky_nightshade.funkysenchants.FunkysEnchants;
import net.funky_nightshade.funkysenchants.RelicPuzzle;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The relic's puzzle: a square card holding the 3x3 grid, over the player's inventory. Tiles are drawn plainly for
 * now: a dark square with grey tubes, the sources with a gem slot in the middle, and the targets as plain grey rings
 * (nothing hints at the gem they ask for). A target a beam of that gem reaches lights up and gives off coloured dust, like redstone's.
 * Every tile turns a quarter when clicked (a source anywhere but its slot).
 */
public class RelicScreen extends AbstractContainerScreen<RelicMenu> {
    private static final ResourceLocation PANEL =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/relic_gui.png");
    private static final ResourceLocation BEAM =
            ResourceLocation.withDefaultNamespace("textures/entity/beacon_beam.png");
    private static final int PANEL_SIZE = RelicMenu.PANEL_SIZE;

    private static final int TUBE_EDGE = 0xFF5E5E5E;
    /**
     * The tile sprites: a row of {@link #TILE_FRAME}-pixel frames, scaled to each relic's tile size. The tubes face
     * north (rotation 0) and are turned in code.
     */
    private static final ResourceLocation TILES =
            ResourceLocation.fromNamespaceAndPath(FunkysEnchants.MODID, "textures/gui/relic_tiles.png");
    private static final ResourceLocation NETHERITE =
            ResourceLocation.withDefaultNamespace("textures/block/netherite_block.png");
    private static final int TILE_FRAME = 40;
    // Half the width of a crossing's (or double bend's) upper tube, rim and all, in sheet pixels: a beam in the lower tube is hidden this
    // far either side of the middle
    private static final int CROSS_OVER_HALF = 6;
    private static final int TILE_FRAMES = 7;
    private static final int FRAME_BOLTS = 0;
    private static final int FRAME_STRAIGHT = 1;
    private static final int FRAME_BEND = 2;
    private static final int FRAME_DOUBLE_BEND = 3;
    private static final int FRAME_CROSS = 4;
    private static final int FRAME_SOURCE = 5;
    private static final int FRAME_TARGET = 6;
    private static final int BEAM_WIDTH = 4;
    // The faint glow round the beam, like a beacon's outer beam
    private static final int GLOW_WIDTH = 8;
    private static final float GLOW_ALPHA = 0.3F;
    // How fast the beam's texture flows along it, in texture pixels a tick
    private static final float BEAM_SCROLL = 1.5F;

    private static final int SPARKS_PER_TICK = 2;
    // A turn's node: its gem colour, part see-through, round a faint white core
    private static final int TURN_NODE_ALPHA = 0x90 << 24;
    private static final int TURN_NODE_CORE = 0x60FFFFFF;
    // How long a turned tile keeps showing its new rotation while the server catches up, in milliseconds
    private static final int SYNC_GRACE = 1500;
    // How long a tile takes to turn, in milliseconds
    private static final int TURN_LENGTH = RelicMenu.TURN_TICKS * 50;

    // Cracking, in milliseconds from the moment it's solved: after the intro (CRACK_INTRO, below) the chord can swell and the beams brighten (to CRACK_SWELL; no time at all now, so neither happens),
    // the chord can hold at full with the beams at their brightest (to CRACK_CHORD_END; also none now), then the beacon goes
    // out and the beams flicker out with it (to CRACK_FLICKER_END), and in the dark come the
    // knocks on the stone (at CRACK_KNOCKS) building to the crack (CRACK_HOLD), after which the tiles shift loose and
    // fall away (each a little after the last) to reveal the reward
    // First the last gem's respawn-anchor charge plays out, then it unlocks with a vault's insert (about 1.2 s), and
    // the beams flicker out as that ends
    private static final int CRACK_UNLOCK = 1100;
    private static final int CRACK_INTRO = CRACK_UNLOCK + 1200;
    private boolean unlockSounded;
    private static final int CRACK_SWELL = CRACK_INTRO;
    // How far the beams have brightened toward white (0 to 1), for drawBeam
    private float beamBoost;
    private static final int CRACK_CHORD_END = CRACK_SWELL;
    private boolean extinguishSounded;
    private static final int CRACK_FLICKER_END = CRACK_CHORD_END + 400;
    private static final int CRACK_HOLD = CRACK_FLICKER_END + 2100;
    // Two knocks building up, and a third landing with the crack itself
    private static final int[] CRACK_KNOCKS = {CRACK_FLICKER_END + 500, CRACK_FLICKER_END + 1300, CRACK_HOLD};
    // The tiles start shifting loose a moment after the crack
    private static final int CRACK_LOOSE_START = CRACK_HOLD + 400;
    private static final int CRACK_SHIFT_END = CRACK_HOLD + 1100;
    private static final int CRACK_FALL_DELAY = 400;
    // How long the dark hollow takes to fade once the tiles start falling: about as long as the last takes to leave
    private static final int HOLLOW_FADE = 1000;
    private static final int CRACK_REVEAL_START = CRACK_HOLD + 1400;
    private static final int CRACK_REVEAL_LENGTH = 500;
    private static final int CRACK_COLLECT = CRACK_HOLD + 2200;
    // How fast a loose tile falls, in pixels a second squared
    private static final float CRACK_GRAVITY = 700.0F;
    // How long into the curse's reveal the skull lunges at the player (and the curse lands)
    private static final int SKULL_LUNGE = 150;
    private static final ResourceLocation XP_ORB =
            ResourceLocation.withDefaultNamespace("textures/entity/experience_orb.png");

    // When the puzzle was solved (0 until it is), and what's been done of the crack so far
    private long crackStart;
    private boolean crackSounded;
    // How many of the knocks before the crack have sounded
    private int knocksSounded;
    // How far the knocks have jolted each tile out of true (pixels, degrees), and when the last one hit
    private float[] joltX, joltY, joltAngle;
    private long lastKnock;
    private final java.util.Random joltRandom = new java.util.Random();
    private boolean collected;
    // The mod the relic held, as last seen before it was collected
    private net.minecraft.world.item.ItemStack shownMod = net.minecraft.world.item.ItemStack.EMPTY;
    // Each tile's own way of coming loose: where it shifts to, its tilt, how long it waits to fall, its spin and drift
    private float[] looseX, looseY, looseTilt, looseDelay, looseSpin, looseDrift;
    // Which tiles have dropped out of the card (and clattered down), and whether the reveal has sounded
    private boolean[] landed;
    private boolean revealSounded;
    // How far the beam texture has flowed, for this frame
    private float beamShift;
    private Set<Integer> litTargets = Set.of();
    // Where each beam that didn't light a target ends (x, y relative to the screen's corner, colour)
    private List<float[]> deadEnds = List.of();
    // Where beams met head-on and cancelled out (x, y, mixed colour), for the sparks round them
    private List<float[]> meetingNodes = List.of();
    // Each lit source's first beam segment and colour, drawn over its lens after the slots (see drawSourceBeams)
    private List<Object[]> sourceBeams = List.of();
    /** Drawn as a picture in the guide (see {@link #renderPreview}): no lens bank. */
    private boolean preview;
    // The tile last turned: beams meeting along a stretch meet on its edge, where the turn brought them together
    private int lastTurned = -1;
    private final List<Spark> sparks = new ArrayList<>();

    // Tiles turning: when each started (0 if it isn't), how long its sound (and so the turn) lasts, the rotation it
    // turned from, and when the server's rotation stops being waited for
    private final long[] turnStart;
    private final int[] turnLength;
    private final int[] turnFrom;
    // Which way each tile last turned: 1 clockwise, -1 anticlockwise
    private final int[] turnDir;
    private final long[] syncUntil;

    // Rusty tiles: the taps left on each as this screen counts them (-1 until first tapped, going by the server till
    // then), so quick taps don't wait on the server; and the little shift each makes when it won't budge
    private final int[] localStuck;
    private final long[] jiggleStart;
    private final int[] jiggleDir;
    private static final int JIGGLE_LENGTH = 220;
    // Which tiles had cobwebs last tick, to catch the moment one burns away
    private boolean[] lastWebbed;
    // The cobwebs a beam is burning now, each with where the beam meets it (relative to the screen's corner)
    private java.util.Map<Integer, float[]> burningWebs = java.util.Map.of();
    // Ticks until the next crackle of fire from a burning web
    private int crackleIn;
    // The sources whose gem lights its own target, each with the gem's colour, for the glints round the gem
    private java.util.Map<Integer, Integer> linkedGems = java.util.Map.of();
    private static final float JIGGLE_ANGLE = 9.0F;

    // The last stretch of the timer, in ticks: a dispenser's click each second, and tenths on the clock
    private static final int COUNTDOWN_TICKS = 5 * 20;
    // The whole seconds left (rounded up) when last checked, so each one clicks once
    private int lastCountdown = -1;

    // The vault's shutter opening, just after the crack
    private static final int CRACK_SHUTTER = CRACK_HOLD + 250;
    private boolean shutterSounded;
    // The gem last seen in each source, so placing one can ring
    private net.minecraft.world.item.Item[] lastGems;
    // The targets beams reached last frame, so reaching a new one can sound
    private Set<Integer> reachedTargets = Set.of();
    // The targets correctly lit last frame, so locking in a new one can sound
    private Set<Integer> litTargetsHeard = Set.of();
    // The held notes, one for each correctly lit target: a chord that climbs as more are lit
    private final List<ResonanceSound> resonance = new ArrayList<>();
    // The second voices doubling the chord while it's held at full
    private final List<ResonanceSound> doubling = new ArrayList<>();
    private static final float DOUBLING_VOLUME = 0.5F;
    // How steeply the chord rises through the brightening: higher, the more it holds back and then surges
    private static final double SWELL_CURVE = 3.0;
    // Each further note's pitch: the root, a major third, a fifth (and an octave, should there ever be a fourth beam)
    private static final float[] RESONANCE_PITCHES = {0.8F, 1.0F, 1.2F, 1.6F};

    /** A held note that fades in, loops for as long as it's wanted, and fades out when let go. */
    private static final class ResonanceSound extends net.minecraft.client.resources.sounds.AbstractTickableSoundInstance {
        private static final float MAX_VOLUME = 0.45F;
        private boolean releasing;
        // How far the chord has swelled as the relic cracks (0 to 1): louder
        float swell;
        // A fixed volume in place of the swell, for a doubling voice (negative: follow the swell)
        float level = -1;
        // How fast it fades in, per tick
        float rise = 0.08F;

        ResonanceSound(float pitch) {
            super(SoundEvents.BEACON_AMBIENT, net.minecraft.sounds.SoundSource.MASTER,
                    net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom());
            this.pitch = pitch;
            this.volume = 0.01F;
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE;
        }

        void release() {
            releasing = true;
        }

        @Override
        public void tick() {
            if (releasing) {
                volume -= 0.06F;
                if (volume <= 0) stop();
            } else {
                float target = level >= 0 ? level : MAX_VOLUME + 0.4F * swell;
                volume = volume < target ? Math.min(target, volume + rise) : target;
            }
        }
    }

    /** A speck of coloured dust drifting up off a lit target (or, smaller, off a beam's dead end), in screen space. */
    private static final class Spark {
        float x, y, vx, vy;
        int age;
        final int life;
        final int color;
        final int size;
        // Stays near opaque most of its life, rather than fading the whole way
        boolean solid;

        Spark(float x, float y, float vx, float vy, int life, int color, int size) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.color = color;
            this.size = size;
        }
    }

    public RelicScreen(RelicMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = RelicMenu.BANK_Y + RelicMenu.BANK_H;
        this.titleLabelX = 9;
        this.turnStart = new long[menu.cells()];
        this.turnLength = new int[menu.cells()];
        this.turnFrom = new int[menu.cells()];
        this.turnDir = new int[menu.cells()];
        this.syncUntil = new long[menu.cells()];
        this.localStuck = new int[menu.cells()];
        java.util.Arrays.fill(localStuck, -1);
        this.jiggleStart = new long[menu.cells()];
        this.jiggleDir = new int[menu.cells()];
    }

    /** The relic's name sits centred in the frame between the card's border and its grid. */
    @Override
    protected void init() {
        super.init();
        titleLabelX = (imageWidth - font.width(title)) / 2;
        // Above the card
        titleLabelY = 1;
    }

    /** Only the relic's name: there's no inventory here to label. */
    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Shadowed, to stand out against the world behind it
        g.drawString(font, title, titleLabelX, titleLabelY, 0xFFFFFF, true);
        drawTimer(g);
    }

    /**
     * The seconds left, in the card's top-right corner: green with all the time left, through yellow, to red as it
     * runs out (the same scale as the modding bench's drain), outlined in black like the experience level.
     */
    private void drawTimer(GuiGraphics g) {
        if (crackStart != 0) return;
        int ticks = menu.timeLeft();
        float left = net.minecraft.util.Mth.clamp(ticks / (float) menu.timeLimit, 0.0F, 1.0F);
        // Fully red for the last sixth of the time
        float hue = net.minecraft.util.Mth.clamp((left - 1 / 6.0F) / (5 / 6.0F), 0.0F, 1.0F) / 3.0F;
        int color = net.minecraft.util.Mth.hsvToRgb(hue, 0.85F, 1.0F);
        // Whole seconds, then tenths for the last five
        Component text = Component.literal(ticks <= COUNTDOWN_TICKS
                ? String.format(java.util.Locale.ROOT, "%.1f", (ticks / 2) / 10.0F)
                : String.valueOf((ticks + 19) / 20));
        int x = RelicMenu.PANEL_X + PANEL_SIZE - 9 - font.width(text), y = titleLabelY;
        g.drawString(font, text, x + 1, y, 0x000000, false);
        g.drawString(font, text, x - 1, y, 0x000000, false);
        g.drawString(font, text, x, y + 1, 0x000000, false);
        g.drawString(font, text, x, y - 1, 0x000000, false);
        g.drawString(font, text, x, y, color, false);
    }

    /**
     * The lens bank under the card: a panel in the style of vanilla's, with nine plain slots, each taking any lens.
     */
    private void drawBank(GuiGraphics g) {
        int x = leftPos + RelicMenu.BANK_X, y = topPos + RelicMenu.BANK_Y;
        int w = RelicMenu.BANK_W, h = RelicMenu.BANK_H;
        // Black outline, white top-left edge, grey bottom-right edge, light grey face
        g.fill(x + 1, y, x + w - 1, y + h, 0xFF000000);
        g.fill(x, y + 1, x + w, y + h - 1, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFFFFFFFF);
        g.fill(x + 2, y + 2, x + w - 1, y + h - 1, 0xFF555555);
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFC6C6C6);
        for (int i = 0; i < RelicMenu.BANK_SLOTS; i++) {
            int sx = x + 7 + i * 18, sy = y + 7;
            // A sunken slot: dark top-left, white bottom-right
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF373737);
            g.fill(sx + 1, sy + 1, sx + 18, sy + 18, 0xFFFFFFFF);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF8B8B8B);
        }
    }

    /** Taps left before this rusty tile budges, as far as this screen knows (0 for a free one). */
    private int stuck(int cell) {
        int server = menu.stuck(cell);
        return localStuck[cell] < 0 ? server : Math.min(localStuck[cell], server);
    }

    /** How far through shifting against its rust this tile is (0 to 1), or -1 if it isn't. */
    private float jiggleProgress(int cell) {
        if (jiggleStart[cell] == 0) return -1;
        long elapsed = net.minecraft.Util.getMillis() - jiggleStart[cell];
        if (elapsed >= JIGGLE_LENGTH) {
            jiggleStart[cell] = 0;
            return -1;
        }
        return elapsed / (float) JIGGLE_LENGTH;
    }

    /** Flakes of rust off a tile that's just worked free, scattering from its middle. */
    private void shedRust(int cell, net.minecraft.util.RandomSource random) {
        float cx = menu.gridX + (cell % menu.size()) * menu.tile + menu.tile / 2.0F;
        float cy = menu.gridY + (cell / menu.size()) * menu.tile + menu.tile / 2.0F;
        for (int i = 0; i < 14; i++) {
            float angle = random.nextFloat() * (float) (Math.PI * 2);
            float speed = 0.6F + random.nextFloat() * 1.2F;
            int color = random.nextBoolean() ? 0xFF8B4A1E : 0xFFB5652B;
            sparks.add(new Spark(cx + (random.nextFloat() - 0.5F) * menu.tile * 0.6F,
                    cy + (random.nextFloat() - 0.5F) * menu.tile * 0.6F,
                    (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed,
                    8 + random.nextInt(8), color, random.nextInt(3) == 0 ? 2 : 1));
        }
    }

    /** How far through its turn this tile is (eased, 0 to 1), or -1 if it isn't turning. */
    private float turnProgress(int cell) {
        if (turnStart[cell] == 0) return -1;
        long elapsed = net.minecraft.Util.getMillis() - turnStart[cell];
        if (elapsed >= turnLength[cell]) {
            turnStart[cell] = 0;
            return -1;
        }
        float t = elapsed / (float) turnLength[cell];
        return t * t * (3 - 2 * t);
    }

    /**
     * The rotation a tile shows: the one it's turning from while it turns, then the one it turned to until the server's
     * rotation (a moment behind) agrees.
     */
    private int shownRotation(int cell) {
        if (turnProgress(cell) >= 0) return turnFrom[cell];
        int turned = (turnFrom[cell] + turnDir[cell] + 4) % 4;
        if (syncUntil[cell] > net.minecraft.Util.getMillis() && menu.rotation(cell) != turned) return turned;
        return menu.rotation(cell);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        drawSourceBeams(g);
        renderTooltip(g, mouseX, mouseY);
    }

    /**
     * Each lit source's beam leaving it, drawn over its lens (after the slots), from a node in the middle shaped like
     * the one where two beams meet, in the lens's colour.
     */
    private void drawSourceBeams(GuiGraphics g) {
        for (Object[] source : sourceBeams) {
            RelicPuzzle.Segment segment = (RelicPuzzle.Segment) source[0];
            int color = (int) source[1];
            g.pose().pushPose();
            // Over the lens in its slot (items draw at about 150 to 250)
            g.pose().translate(0, 0, 300);
            pushJolt(g, segment.cell());
            drawBeam(g, segment, color);
            drawNode(g, tileX(segment.cell()) + menu.tile / 2, tileY(segment.cell()) + menu.tile / 2, color & 0xFFFFFF, 1, 1);
            popJolt(g);
            g.pose().popPose();
        }
    }

    /**
     * The puzzle as a picture, for the guide: the card with its tiles, the lenses in their sources and the beams, its
     * corner at (0, 0) less {@link RelicMenu#PANEL_X} across. Never opened, the screen has no Minecraft to play sounds
     * or send anything through, so a solved puzzle stays as it is rather than cracking.
     */
    public void renderPreview(GuiGraphics g) {
        preview = true;
        renderBg(g, 0, -10000, -10000);
        for (int i = 0; i < menu.beams(); i++) {
            net.minecraft.world.inventory.Slot slot = menu.getSlot(i);
            if (slot.hasItem()) g.renderFakeItem(slot.getItem(), slot.x, slot.y);
        }
        drawSourceBeams(g);
    }

    /** A node, as where two beams meet head-on: a breathing glow round a solid square with a white core. */
    private static void drawNode(GuiGraphics g, int gx, int gy, int rgb) {
        drawNode(g, gx, gy, rgb, 0, 0);
    }

    /**
     * The node with every layer {@code inset} pixels in on each side, and its breathing glow {@code glowInset} more (a
     * source's is inset 1, its glow 1 more: 2 px smaller, its glow 4).
     */
    private static void drawNode(GuiGraphics g, int gx, int gy, int rgb, int inset, int glowInset) {
        long now = net.minecraft.Util.getMillis();
        float breath = 0.5F + 0.5F * (float) Math.sin(now / 180.0);
        int glow = Math.round(0x30 + breath * 0x30) << 24;
        int glowR = 6 - inset - glowInset, outerR = 4 - inset, solidR = 3 - inset, coreR = 2 - inset;
        g.fill(gx - glowR, gy - glowR, gx + glowR, gy + glowR, glow | rgb);
        g.fill(gx - outerR, gy - outerR, gx + outerR, gy + outerR, 0x90000000 | rgb);
        g.fill(gx - solidR, gy - solidR, gx + solidR, gy + solidR, 0xFF000000 | rgb);
        g.fill(gx - coreR, gy - coreR, gx + coreR, gy + coreR, 0xFFFFFFFF);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        // The card for this relic's grid size, with a dark square where the grid sits: common, epic, legendary in a row
        sourceBeams = new ArrayList<>();
        int card = Math.max(0, Math.min(2, menu.size() - 3));
        g.blit(PANEL, leftPos + (imageWidth - PANEL_SIZE) / 2, topPos + RelicMenu.PANEL_Y, card * PANEL_SIZE, 0, PANEL_SIZE, PANEL_SIZE, 512, 256);
        if (!preview) drawBank(g);

        long crackAge = crackStart == 0 ? -1 : net.minecraft.Util.getMillis() - crackStart;
        // The vault's shutter opening, right after the egg cracks
        if (crackAge >= CRACK_SHUTTER && !shutterSounded && minecraft != null) {
            shutterSounded = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VAULT_OPEN_SHUTTER, 1.0F, 1.0F));
        }
        if (crackAge >= CRACK_CHORD_END) {
            resonate(0);
            if (!extinguishSounded && minecraft != null) {
                extinguishSounded = true;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BEACON_DEACTIVATE, 1.0F, 1.0F));
            }
        }
        if (crackAge >= CRACK_LOOSE_START) {
            drawCrack(g, crackAge);
            return;
        }
        // Knocks building to the crack: a heavy bang (a zombie at an iron door, pitched down, a little different each time) over the stone being hit,
        // and each one jolts every tile a little further out of true
        if (crackAge >= 0 && knocksSounded < CRACK_KNOCKS.length && crackAge >= CRACK_KNOCKS[knocksSounded] && minecraft != null) {
            knocksSounded++;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ZOMBIE_ATTACK_IRON_DOOR,
                    0.7F + joltRandom.nextFloat() * 0.15F, 0.6F));
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_HIT, 0.8F, 1.0F));
            jolt();
        }
        int hovered = menu.cracked() ? -1 : cellAt(mouseX, mouseY);
        // Once it's cracking, the dark hollow is behind the tiles, so nothing of the card shows as the knocks jolt them
        if (crackAge >= 0) drawHollow(g, 1.0F);
        for (int cell = 0; cell < menu.cells(); cell++) {
            pushJolt(g, cell);
            drawTile(g, cell, cell == hovered);
            popJolt(g);
        }
        // Sealed the moment it's solved, the sources' slots stop drawing their gems: draw them here until the tiles
        // come loose (then they go with their tiles)
        if (menu.cracked()) {
            List<Integer> sourceCells = RelicPuzzle.sources(menu.types());
            for (int i = 0; i < sourceCells.size(); i++) {
                net.minecraft.world.item.ItemStack gem = menu.getSlot(i).getItem();
                int cell = sourceCells.get(i);
                if (gem.isEmpty()) continue;
                pushJolt(g, cell);
                g.renderFakeItem(gem, tileX(cell) + (menu.tile - 16) / 2, tileY(cell) + (menu.tile - 16) / 2);
                popJolt(g);
            }
        }

        // Each source with a gem in it beams in that gem's colour (flickering out as the relic cracks)
        if (minecraft != null && minecraft.level != null) {
            beamShift = ((minecraft.level.getGameTime() % 4096) + partialTick) * BEAM_SCROLL;
        }
        if (crackAge >= CRACK_HOLD && !crackSounded && minecraft != null) {
            crackSounded = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SNIFFER_EGG_CRACK, 0.9F, 1.0F));
            // The stone of the relic cracking with it
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_BREAK, 0.8F, 1.0F));
            // And glass shattering over it all
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GLASS_BREAK, 1.0F, 0.8F));
        }
        // Once solved and unlocked: the beams brighten and the chord swells for CRACK_SWELL - CRACK_INTRO (none now), then they flicker out
        beamBoost = CRACK_SWELL <= CRACK_INTRO || crackAge < CRACK_INTRO ? 0
                : Math.min(1.0F, (crackAge - CRACK_INTRO) / (float) (CRACK_SWELL - CRACK_INTRO));
        // Unlocking, with a vault's insert, once the last gem's charge has played out
        if (crackAge >= CRACK_UNLOCK && !unlockSounded && minecraft != null) {
            unlockSounded = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VAULT_INSERT_ITEM, 1.0F, 1.0F));
        }
        // The chord: louder with the brightening, then quickly to full, held there till the beacon goes out
        // Rising exponentially through the brightening: slow at first, surging at the end
        float swell = crackAge < CRACK_SWELL
                ? (float) ((Math.exp(SWELL_CURVE * beamBoost) - 1) / (Math.exp(SWELL_CURVE) - 1))
                : 1 + 0.375F * Math.min(1.0F, (crackAge - CRACK_SWELL) / 150.0F);
        for (ResonanceSound note : resonance) note.swell = swell;
        // Each note's already at full volume once it jumps, so a second voice under each makes it louder still
        doubleChord(crackAge >= CRACK_SWELL && crackAge < CRACK_CHORD_END);
        boolean beamsOn = crackAge < CRACK_CHORD_END
                || crackAge < CRACK_FLICKER_END && ((crackAge - CRACK_CHORD_END) / 70) % 2 == 1;
        RelicPuzzle puzzle = menu.puzzle();
        List<RelicPuzzle.Beam> beams = settledBeams();
        List<Integer> gems = new ArrayList<>();
        Set<Integer> lit = new HashSet<>();
        List<float[]> ends = new ArrayList<>();
        Set<Integer> reached = new HashSet<>();
        java.util.Map<Integer, float[]> burning = new java.util.HashMap<>();
        // Where beams met head-on: x, y and their mixed colour
        List<float[]> meetings = new ArrayList<>();
        // The sources whose gem lights its target, with that gem's colour
        java.util.Map<Integer, Integer> litSources = new java.util.HashMap<>();
        List<Integer> sourceCells = RelicPuzzle.sources(menu.types());
        for (int i = 0; i < beams.size(); i++) {
            int gem = menu.gem(i);
            gems.add(gem);
            if (gem == RelicPuzzle.NO_GEM) continue;
            RelicPuzzle.Beam beam = beams.get(i);
            if (beam.reached()) reached.add(beam.target());
            int color = RelicPuzzle.gemColor(gem);
            if (beamsOn) {
                for (RelicPuzzle.Segment segment : beam.segments()) {
                    // Its first stretch, out of the source, goes over the lens: drawn after the slots
                    if (segment.in() < 0) {
                        sourceBeams.add(new Object[]{segment, color});
                        continue;
                    }
                    pushJolt(g, segment.cell());
                    drawBeam(g, segment, color);
                    popJolt(g);
                }
            }
            if (puzzle.lights(beam, gem)) {
                lit.add(beam.target());
                litSources.put(sourceCells.get(i), color);
            } else if (beam.met() >= 0 && !beam.segments().isEmpty()) {
                // Run head-on into another beam: both cancel out in a node on the edge between their last tiles, in
                // their colours mixed
                RelicPuzzle.Segment last = beam.segments().get(beam.segments().size() - 1);
                float ex = menu.gridX + (last.cell() % menu.size()) * menu.tile + menu.tile / 2.0F;
                float ey = menu.gridY + (last.cell() / menu.size()) * menu.tile + menu.tile / 2.0F;
                if (last.out() >= 0) {
                    ex += (last.out() == 1 ? 1 : last.out() == 3 ? -1 : 0) * menu.tile / 2.0F;
                    ey += (last.out() == 2 ? 1 : last.out() == 0 ? -1 : 0) * menu.tile / 2.0F;
                }
                // Once for the pair
                if (i < beam.met()) {
                    // Without its alpha, so a float holds it exactly
                    int mixed = mix(color, RelicPuzzle.gemColor(menu.gem(beam.met()))) & 0xFFFFFF;
                    meetings.add(new float[]{ex, ey, mixed});
                }
            } else if (!beam.segments().isEmpty()) {
                // Where it runs into a tile that won't take it (or a target asking for another gem)
                RelicPuzzle.Segment last = beam.segments().get(beam.segments().size() - 1);
                float ex = menu.gridX + (last.cell() % menu.size()) * menu.tile + menu.tile / 2.0F;
                float ey = menu.gridY + (last.cell() / menu.size()) * menu.tile + menu.tile / 2.0F;
                int next = neighbour(last.cell(), last.out());
                if (next >= 0 && menu.webbed(next)) {
                    // Into a cobweb: the beam reaches the middle of its tile and burns there, held till it's gone
                    if (beamsOn) {
                        RelicPuzzle.Segment into = new RelicPuzzle.Segment(next, (last.out() + 2) % 4, -1);
                        pushJolt(g, next);
                        drawBeam(g, into, color);
                        popJolt(g);
                    }
                    ex = menu.gridX + (next % menu.size()) * menu.tile + menu.tile / 2.0F;
                    ey = menu.gridY + (next / menu.size()) * menu.tile + menu.tile / 2.0F;
                    burning.put(next, new float[]{ex, ey});
                } else if (last.out() >= 0) {
                    ex += (last.out() == 1 ? 1 : last.out() == 3 ? -1 : 0) * menu.tile / 2.0F;
                    ey += (last.out() == 2 ? 1 : last.out() == 0 ? -1 : 0) * menu.tile / 2.0F;
                }
                ends.add(new float[]{ex, ey, color});
                // A small glow where it stops
                int gx = leftPos + Math.round(ex), gy = topPos + Math.round(ey);
                g.fill(gx - 2, gy - 2, gx + 2, gy + 2, color);
                g.fill(gx - 1, gy - 1, gx + 1, gy + 1, 0xFFFFFFFF);
            }
        }
        // Where beams met head-on and cancelled out: a node in their mixed colours, over both beams
        if (beamsOn) {
            for (float[] meeting : meetings) {
                int gx = leftPos + Math.round(meeting[0]), gy = topPos + Math.round(meeting[1]);
                int mixed = (int) meeting[2] & 0xFFFFFF;
                g.pose().pushPose();
                g.pose().translate(0, 0, 10);
                drawNode(g, gx, gy, mixed);
                g.pose().popPose();
            }
        }
        // The right gem reaching its target charges up like a respawn anchor (the last one too, as it solves); a beam
        // reaching a target with the wrong gem only sounds the vault waking. Each correctly lit one holds a note in the
        // chord
        if (minecraft != null) {
            boolean locked = false, woke = false;
            for (int target : lit) {
                if (!litTargetsHeard.contains(target)) locked = true;
            }
            if (crackAge < 0) {
                for (int target : reached) {
                    if (!reachedTargets.contains(target) && !lit.contains(target)) woke = true;
                }
                reachedTargets = reached;
            }
            if (locked) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0F, 1.0F));
            } else if (woke) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VAULT_ACTIVATE, 1.0F, 0.8F));
            }
            litTargetsHeard = lit;
        }
        if (crackAge < CRACK_CHORD_END) resonate(lit.size());
        // Once it's cracking, no new dust
        litTargets = crackAge >= CRACK_FLICKER_END ? Set.of() : lit;
        deadEnds = crackAge >= 0 ? List.of() : ends;
        meetingNodes = crackAge >= 0 ? List.of() : meetings;
        burningWebs = crackAge >= 0 ? java.util.Map.of() : burning;
        linkedGems = crackAge >= CRACK_FLICKER_END ? java.util.Map.of() : litSources;
        if (beamsOn) {
            for (int target : lit) {
                int cx = tileX(target) + menu.tile / 2, cy = tileY(target) + menu.tile / 2;
                pushJolt(g, target);
                g.fill(cx - 7, cy - 7, cx + 7, cy + 7, RelicPuzzle.gemColor(puzzle.gem(target)));
                g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFFFFFFFF);
                popJolt(g);
            }
        }
        for (Spark spark : sparks) {
            float fade = 1.0F - (spark.age + partialTick) / spark.life;
            // Solid specks stay near opaque till close to the end, then go quickly
            if (spark.solid) fade = Math.min(1.0F, fade * 2.5F);
            if (fade <= 0) continue;
            int alpha = (int) (fade * 255) << 24;
            int sx = leftPos + Math.round(spark.x + spark.vx * partialTick);
            int sy = topPos + Math.round(spark.y + spark.vy * partialTick);
            g.fill(sx, sy, sx + spark.size, sy + spark.size, alpha | (spark.color & 0xFFFFFF));
        }

        // Solved: the relic cracks. The server checks it's really solved, uses the relic up and rolls the reward
        if (crackStart == 0 && !menu.cracked() && puzzle.solved(beams, gems) && minecraft != null && minecraft.gameMode != null) {
            startCrack();
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RelicMenu.CRACK_BUTTON);
        }
    }

    /** Seals the puzzle and works out how each tile will come loose. */
    private void startCrack() {
        crackStart = net.minecraft.Util.getMillis();
        menu.startCracking();
        java.util.Random random = new java.util.Random();
        int cells = menu.cells();
        looseX = new float[cells];
        looseY = new float[cells];
        looseTilt = new float[cells];
        looseDelay = new float[cells];
        looseSpin = new float[cells];
        looseDrift = new float[cells];
        joltX = new float[cells];
        joltY = new float[cells];
        joltAngle = new float[cells];
        landed = new boolean[cells];
        for (int cell = 0; cell < cells; cell++) {
            looseX[cell] = (random.nextFloat() - 0.5F) * 6;
            looseY[cell] = (random.nextFloat() - 0.5F) * 6;
            looseTilt[cell] = (random.nextFloat() - 0.5F) * 16;
            looseDelay[cell] = random.nextFloat() * CRACK_FALL_DELAY;
            looseSpin[cell] = (random.nextFloat() - 0.5F) * 240;
            looseDrift[cell] = (random.nextFloat() - 0.5F) * 60;
        }
    }

    /** Holds one note for each of the first {@code notes} in the chord, starting or letting go of notes to match. */
    /** A second voice under each held note (a hair sharp, so they shimmer rather than cancel), faded in quickly. */
    private void doubleChord(boolean on) {
        if (minecraft == null) return;
        int wanted = on ? resonance.size() : 0;
        while (doubling.size() < wanted) {
            ResonanceSound voice = new ResonanceSound(RESONANCE_PITCHES[doubling.size()] * 1.004F);
            voice.level = DOUBLING_VOLUME;
            voice.rise = 0.15F;
            doubling.add(voice);
            minecraft.getSoundManager().play(voice);
        }
        while (doubling.size() > wanted) {
            doubling.remove(doubling.size() - 1).release();
        }
    }

    private void resonate(int notes) {
        if (minecraft == null) return;
        notes = Math.min(notes, RESONANCE_PITCHES.length);
        while (resonance.size() < notes) {
            ResonanceSound note = new ResonanceSound(RESONANCE_PITCHES[resonance.size()]);
            resonance.add(note);
            minecraft.getSoundManager().play(note);
        }
        while (resonance.size() > notes) {
            resonance.remove(resonance.size() - 1).release();
        }
    }

    /** With five seconds or less left, a dispenser's click as each whole second is reached: at 5, 4, 3, 2 and 1. */
    private void countdown() {
        int ticks = menu.timeLeft();
        int seconds = (ticks + 19) / 20;
        if (crackStart == 0 && lastCountdown >= 0 && seconds != lastCountdown && ticks <= COUNTDOWN_TICKS
                && seconds >= 1 && minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.DISPENSER_FAIL, 1.0F));
        }
        lastCountdown = seconds;
    }

    /**
     * A gem set in a source rings like amethyst (swapping one for another just rings); one taken out, leaving it
     * empty, sounds the crafter's clunk.
     */
    private void ringPlacedGems() {
        int sources = menu.beams();
        if (lastGems == null) {
            // Whatever's in them when the screen opens isn't news
            lastGems = new net.minecraft.world.item.Item[sources];
            for (int i = 0; i < sources; i++) {
                net.minecraft.world.item.ItemStack stack = menu.getSlot(i).getItem();
                lastGems[i] = stack.isEmpty() ? null : stack.getItem();
            }
        }
        if (crackStart != 0) return;
        for (int i = 0; i < sources; i++) {
            net.minecraft.world.item.ItemStack stack = menu.getSlot(i).getItem();
            net.minecraft.world.item.Item gem = stack.isEmpty() ? null : stack.getItem();
            if (gem != lastGems[i] && minecraft != null) {
                minecraft.getSoundManager().play(gem != null
                        ? SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 1.0F)
                        : SimpleSoundInstance.forUI(SoundEvents.CRAFTER_CRAFT, 1.0F, 0.8F));
            }
            lastGems[i] = gem;
        }
    }

    /** Closing lets every held note go. */
    @Override
    public void removed() {
        resonate(0);
        doubleChord(false);
        super.removed();
    }

    /** A knock: every tile is knocked a little further out of true, by a small random angle and nudge. */
    private void jolt() {
        if (joltX == null) return;
        lastKnock = net.minecraft.Util.getMillis();
        for (int cell = 0; cell < menu.cells(); cell++) {
            joltAngle[cell] += (joltRandom.nextFloat() - 0.5F) * 6;
            joltX[cell] += (joltRandom.nextFloat() - 0.5F) * 1.5F;
            joltY[cell] += (joltRandom.nextFloat() - 0.5F) * 1.5F;
        }
    }

    /**
     * Moves what's drawn next for this cell to where the knocks have jolted its tile (with a quick shudder just after
     * each knock). Does nothing before the relic starts cracking; always pair with {@link #popJolt}.
     */
    private void pushJolt(GuiGraphics g, int cell) {
        g.pose().pushPose();
        if (joltX == null || crackStart == 0) return;
        float shudder = Math.max(0, 1 - (net.minecraft.Util.getMillis() - lastKnock) / 160.0F);
        float sx = (float) Math.sin(lastKnock * 0.01 + cell * 2.3 + net.minecraft.Util.getMillis() * 0.12) * shudder * 1.5F;
        float cx = tileX(cell) + menu.tile / 2.0F, cy = tileY(cell) + menu.tile / 2.0F;
        g.pose().translate(cx + joltX[cell] + sx, cy + joltY[cell], 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(joltAngle[cell]));
        g.pose().translate(-cx, -cy, 0);
    }

    private void popJolt(GuiGraphics g) {
        g.pose().popPose();
    }

    /**
     * The relic cracking, past its beams going out: the hollow inside it with the reward, under the tiles as they shift
     * loose (shaking as they go), then fall away, tumbling and shrinking as they drop out of the card.
     */
    private void drawCrack(GuiGraphics g, long age) {
        int left = leftPos + menu.gridX, top = topPos + menu.gridY;
        int span = menu.tile * menu.size();
        // The hollow: dark, with a shadowed rim, behind the tiles as they crack loose; it fades as they fall away (gone
        // as the last leaves the card), showing the card's own face under the reward
        drawHollow(g, 1 - Math.min(1.0F, Math.max(0, age - CRACK_SHIFT_END) / (float) HOLLOW_FADE));
        drawReward(g, left + span / 2, top + span / 2, age);

        float shift = Math.min(1.0F, (age - CRACK_LOOSE_START) / (float) (CRACK_SHIFT_END - CRACK_LOOSE_START));
        float eased = shift * shift * (3 - 2 * shift);
        // A shake that dies down as the tiles settle loose
        float shake = age < CRACK_SHIFT_END ? (1 - shift) * 1.2F : 0;
        List<Integer> sources = RelicPuzzle.sources(menu.types());
        int cardX = leftPos + RelicMenu.PANEL_X;
        int cardY = topPos + RelicMenu.PANEL_Y;
        g.enableScissor(cardX, cardY, cardX + PANEL_SIZE, cardY + PANEL_SIZE);
        for (int cell = 0; cell < menu.cells(); cell++) {
            float fall = Math.max(0, (age - CRACK_SHIFT_END - looseDelay[cell]) / 1000.0F);
            float dy = joltY[cell] + looseY[cell] * eased + 0.5F * CRACK_GRAVITY * fall * fall;
            // Past the card's bottom edge it's gone: it lands somewhere below with a clatter, each a little different
            if (!landed[cell] && tileY(cell) + dy > cardY + PANEL_SIZE && minecraft != null) {
                landed[cell] = true;
                float pitch = 0.8F + (cell * 0.37F % 1.0F) * 0.5F;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.DEEPSLATE_TILES_PLACE, pitch, 0.6F));
            }
            if (dy > PANEL_SIZE + menu.tile) continue;
            float dx = joltX[cell] + looseX[cell] * eased + looseDrift[cell] * fall
                    + (float) Math.sin(age * 0.09 + cell * 1.7) * shake;
            float angle = joltAngle[cell] + looseTilt[cell] * eased + looseSpin[cell] * fall;
            float scale = 1 - Math.min(0.5F, fall * 0.6F);
            float cx = tileX(cell) + menu.tile / 2.0F, cy = tileY(cell) + menu.tile / 2.0F;
            g.pose().pushPose();
            g.pose().translate(cx + dx, cy + dy, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(angle));
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-cx, -cy, 0);
            drawTile(g, cell, false);
            // A source takes its gem with it
            int source = sources.indexOf(cell);
            if (source >= 0) {
                net.minecraft.world.item.ItemStack gem = menu.getSlot(source).getItem();
                if (!gem.isEmpty()) g.renderFakeItem(gem, Math.round(cx) - 8, Math.round(cy) - 8);
            }
            g.pose().popPose();
        }
        g.disableScissor();
        boolean cursed = menu.rewardKind() == RelicMenu.REWARD_CURSED;
        if (cursed && age >= CRACK_REVEAL_START) drawSkull(g, left + span / 2, top + span / 2, age - CRACK_REVEAL_START);

        // The level-up chime as the experience comes into view
        if (!cursed && age >= CRACK_REVEAL_START && !revealSounded && menu.rewardKind() != RelicMenu.REWARD_NONE && minecraft != null) {
            revealSounded = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0F, 0.8F));
        }
        // A curse lands the moment the skull lunges (the server plays the witch curse's sound with it)
        if (cursed && age >= CRACK_REVEAL_START + SKULL_LUNGE && !collected && minecraft != null && minecraft.gameMode != null) {
            collected = true;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RelicMenu.COLLECT_BUTTON);
        }
        if (age >= CRACK_COLLECT && !collected && menu.rewardKind() != RelicMenu.REWARD_NONE
                && minecraft != null && minecraft.gameMode != null) {
            collected = true;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RelicMenu.COLLECT_BUTTON);
        }
    }

    /** The reward in the relic's hollow: a big, shimmering experience orb over how much it's worth, fading in. */
    private void drawReward(GuiGraphics g, int cx, int cy, long age) {
        int kind = menu.rewardKind();
        if (kind == RelicMenu.REWARD_NONE || age < CRACK_REVEAL_START) return;
        float fade = Math.min(1.0F, (age - CRACK_REVEAL_START) / (float) CRACK_REVEAL_LENGTH);
        // A curse is shown by the skull instead, drawn over the falling tiles
        if (kind == RelicMenu.REWARD_CURSED) return;
        int alpha = Math.max(4, (int) (fade * 255)) << 24;
        drawTimes(g, cx, cy + 24, alpha);
        if (kind == RelicMenu.REWARD_ITEM) {
            drawHeldMod(g, cx, cy, fade, alpha);
            return;
        }
        // The orb's colour shifts between green and yellow, the way a real orb's does
        float t = age / 50.0F;
        float r = ((float) Math.sin(t) + 1) * 0.5F;
        float b = ((float) Math.sin(t + 4.1887903F) + 1) * 0.1F;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(r, 1.0F, b, fade);
        // A pop as it appears: a little larger, settling to size
        int size = Math.round(32 * (1 + 0.25F * (1 - fade)));
        g.blit(XP_ORB, cx - size / 2, cy - size / 2 - 8, size, size, 32, 32, 16, 16, 64, 64);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        Component text = Component.translatable(kind == RelicMenu.REWARD_LEVELS
                        ? (menu.rewardAmount() == 1 ? "gui.funkysenchants.relic.reward_level" : "gui.funkysenchants.relic.reward_levels")
                        : "gui.funkysenchants.relic.reward_points", menu.rewardAmount());
        g.drawCenteredString(font, text, cx, cy + 12, alpha | 0x80FF20);
    }

    /** A mod held in the relic: the mod itself, large, popping in over its name. */
    private void drawHeldMod(GuiGraphics g, int cx, int cy, float fade, int alpha) {
        // Kept once seen: collecting it empties the relic's slot, but it stays on show
        if (!menu.heldMod().isEmpty()) shownMod = menu.heldMod().copy();
        net.minecraft.world.item.ItemStack mod = shownMod;
        if (mod.isEmpty()) return;
        // Settling from a little larger as it appears
        float scale = 2.0F * (1 + 0.25F * (1 - fade));
        g.pose().pushPose();
        g.pose().translate(cx, cy - 8, 100);
        g.pose().scale(scale, scale, 1);
        g.renderItem(mod, -8, -8);
        g.pose().popPose();
        Component name = mod.getCount() > 1
                ? Component.literal(mod.getCount() + "x ").append(mod.getHoverName()) : mod.getHoverName();
        g.drawCenteredString(font, name, cx, cy + 12, alpha | 0xFFFFFF);
    }

    /** The dark hollow over the grid, with a shadowed rim, at this opacity (0 to 1). */
    private void drawHollow(GuiGraphics g, float opacity) {
        if (opacity <= 0) return;
        int left = leftPos + menu.gridX, top = topPos + menu.gridY;
        int span = menu.tile * menu.size();
        int alpha = Math.round(opacity * 255) << 24;
        g.fill(left, top, left + span, top + span, alpha | 0x0E0B09);
        g.fill(left, top, left + span, top + 3, alpha | 0x050403);
        g.fill(left, top + 3, left + 3, top + span, alpha | 0x050403);
    }

    /** For testing: how long the solve took, and the best time on a relic of this size, under the reward. */
    private void drawTimes(GuiGraphics g, int cx, int y, int alpha) {
        int color = 0xFFFFFF;
        g.drawCenteredString(font, String.format(java.util.Locale.ROOT, "Time: %.1fs", menu.ticksTaken() / 20.0F), cx, y, alpha | color);
        g.drawCenteredString(font, String.format(java.util.Locale.ROOT, "Best: %.1fs", menu.bestTicks() / 20.0F), cx, y + 10, alpha | color);
    }

    /**
     * A curse instead of a reward: a wither skeleton skull leaps out of the hollow at the player. It appears small,
     * then lunges (hopping up as it comes) to fill the card, shaking, over a dark red flash that fades to a glow.
     */
    private void drawSkull(GuiGraphics g, int cx, int cy, long ms) {
        float scale, hop = 0, shake = 0;
        if (ms < SKULL_LUNGE) {
            scale = 2.0F * ms / SKULL_LUNGE;
        } else if (ms < 400) {
            float p = (ms - SKULL_LUNGE) / (400.0F - SKULL_LUNGE);
            // Speeding up as it comes, like it's jumping
            p = p * p;
            scale = 2.0F + 7.0F * p;
            hop = -14.0F * (float) Math.sin(p * Math.PI);
        } else {
            scale = 9.0F;
            shake = Math.max(0, 1 - (ms - 400) / 700.0F) * 3.0F;
        }
        if (ms >= SKULL_LUNGE) {
            float flash = Math.max(0.15F, 0.55F - Math.max(0, ms - 400) / 1500.0F);
            g.fill(0, 0, width, height, ((int) (flash * 255) << 24) | 0x5A0000);
        }
        float sx = (float) Math.sin(ms * 0.13) * shake, sy = (float) Math.cos(ms * 0.17) * shake;
        if (minecraft != null) {
            // Drawn the way the inventory draws an item, minus the inventory's turn (30 degrees down, 45 aside), so the
            // skull looks straight out at the player
            net.minecraft.world.item.ItemStack skull = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WITHER_SKELETON_SKULL);
            var itemRenderer = minecraft.getItemRenderer();
            var model = itemRenderer.getModel(skull, minecraft.level, minecraft.player, 0);
            g.pose().pushPose();
            g.pose().translate(cx + sx, cy + hop + sy, 300);
            g.pose().scale(16 * scale, -16 * scale, 16 * scale);
            // The head fills the bottom half of its block (8 of 16 pixels), so lift it by a quarter to centre it on
            // the hollow
            g.pose().translate(0, 4 / 16.0F, 0);
            itemRenderer.render(skull, net.minecraft.world.item.ItemDisplayContext.NONE, false, g.pose(), g.bufferSource(),
                    net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, model);
            g.flush();
            g.pose().popPose();
        }
        // Over the skull, once it's landed
        if (ms >= 400) {
            int alpha = Math.max(4, (int) (Math.min(1.0F, (ms - 400) / 300.0F) * 255)) << 24;
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            drawTimes(g, cx, cy + 46, alpha);
            g.pose().popPose();
        }
    }

    /**
     * The beams as they are now, with a tile that's still turning letting nothing through: a beam stops at its edge,
     * and a turning source doesn't beam at all until it settles.
     */
    private List<RelicPuzzle.Beam> settledBeams() {
        List<Integer> types = new ArrayList<>(menu.types());
        List<Integer> rotations = new ArrayList<>();
        for (int cell = 0; cell < menu.cells(); cell++) {
            rotations.add(shownRotation(cell));
            // No tile type takes a beam in: -1 blocks it
            if (turnProgress(cell) >= 0 && types.get(cell) != RelicPuzzle.SOURCE) types.set(cell, -1);
            // Cobwebs stop a beam at their edge, burning, until they're gone
            if (menu.webbed(cell)) types.set(cell, -1);
        }
        List<RelicPuzzle.Beam> beams = new ArrayList<>(RelicPuzzle.traceAll(types, rotations));
        List<Integer> sources = RelicPuzzle.sources(types);
        List<Integer> beamGems = new ArrayList<>();
        for (int i = 0; i < beams.size(); i++) {
            // A source still turning sends nothing out yet
            boolean turning = turnProgress(sources.get(i)) >= 0;
            if (turning) beams.set(i, new RelicPuzzle.Beam(List.of(), -1));
            beamGems.add(turning ? RelicPuzzle.NO_GEM : menu.gem(i));
        }
        // Beams running head-on into each other cancel out where they meet
        return RelicPuzzle.collide(beams, beamGems, menu.size(), lastTurned);
    }

    /** Lit targets give off dust in their gem's colour, drifting up and fading, like redstone's. */
    @Override
    protected void containerTick() {
        super.containerTick();
        ringPlacedGems();
        countdown();
        burnFlames();
        // A web gone since last tick: a beam has burned it away
        if (lastWebbed == null) lastWebbed = new boolean[menu.cells()];
        for (int cell = 0; cell < menu.cells(); cell++) {
            boolean webbed = menu.webbed(cell);
            if (lastWebbed[cell] && !webbed) burnWeb(cell);
            lastWebbed[cell] = webbed;
        }
        sparks.removeIf(spark -> ++spark.age >= spark.life);
        for (Spark spark : sparks) {
            spark.x += spark.vx;
            spark.y += spark.vy;
            spark.vy -= 0.02F;
        }
        if (minecraft == null) return;
        var random = minecraft.level != null ? minecraft.level.random : net.minecraft.util.RandomSource.create();
        for (int target : litTargets) {
            int color = RelicPuzzle.gemColor(menu.puzzle().gem(target));
            float cx = menu.gridX + (target % menu.size()) * menu.tile + menu.tile / 2.0F;
            float cy = menu.gridY + (target / menu.size()) * menu.tile + menu.tile / 2.0F;
            for (int i = 0; i < SPARKS_PER_TICK; i++) {
                // Brighter or darker specks of the colour, the way redstone dust varies
                float shade = 0.6F + random.nextFloat() * 0.4F;
                int r = (int) (((color >> 16) & 0xFF) * shade), gr = (int) (((color >> 8) & 0xFF) * shade), b = (int) ((color & 0xFF) * shade);
                sparks.add(new Spark(cx + (random.nextFloat() - 0.5F) * 16, cy + (random.nextFloat() - 0.5F) * 16,
                        (random.nextFloat() - 0.5F) * 0.6F, -0.2F - random.nextFloat() * 0.4F,
                        12 + random.nextInt(10), 0xFF000000 | r << 16 | gr << 8 | b, 2));
            }
        }
        // A gem linked to the target that asks for it: small glints in a ring round it, drifting out and up, now and
        // then a white twinkle among them
        for (var entry : linkedGems.entrySet()) {
            if (random.nextInt(3) == 0) continue;
            int cell = entry.getKey(), color = entry.getValue();
            float cx = menu.gridX + (cell % menu.size()) * menu.tile + menu.tile / 2.0F;
            float cy = menu.gridY + (cell / menu.size()) * menu.tile + menu.tile / 2.0F;
            float angle = random.nextFloat() * (float) (Math.PI * 2);
            float radius = 9 + random.nextFloat() * 3;
            float dx = (float) Math.cos(angle), dy = (float) Math.sin(angle);
            float lift = 0.7F + random.nextFloat() * 0.3F;
            int r = Math.min(255, (int) (((color >> 16) & 0xFF) * lift + 40)), gr = Math.min(255, (int) (((color >> 8) & 0xFF) * lift + 40)),
                    b = Math.min(255, (int) ((color & 0xFF) * lift + 40));
            int speck = random.nextInt(5) == 0 ? 0xFFFFFFFF : 0xFF000000 | r << 16 | gr << 8 | b;
            sparks.add(new Spark(cx + dx * radius, cy + dy * radius, dx * 0.15F, dy * 0.15F - 0.05F,
                    8 + random.nextInt(8), speck, 1));
        }
        // Where beams cancel out: white-hot specks bursting out every way, their mixed colour washed most of the way to
        // white (some hotter than others)
        for (float[] meeting : meetingNodes) {
            int color = (int) meeting[2];
            for (int n = 0; n < 3; n++) {
                double angle = random.nextDouble() * Math.PI * 2;
                float speed = 0.5F + random.nextFloat() * 0.7F;
                float heat = 0.55F + random.nextFloat() * 0.3F;
                int r = hot((color >> 16) & 0xFF, heat), gr = hot((color >> 8) & 0xFF, heat), b = hot(color & 0xFF, heat);
                Spark spark = new Spark(meeting[0], meeting[1],
                        (float) Math.cos(angle) * speed, (float) Math.sin(angle) * speed,
                        6 + random.nextInt(7), 0xFF000000 | r << 16 | gr << 8 | b,
                        random.nextInt(3) == 0 ? 2 : 1);
                spark.solid = true;
                sparks.add(spark);
            }
        }
        // A smaller version where a beam stops short: fewer, finer, shorter-lived specks in a tighter spot
        for (float[] end : deadEnds) {
            if (random.nextInt(2) != 0) continue;
            int color = (int) end[2];
            float shade = 0.6F + random.nextFloat() * 0.4F;
            int r = (int) (((color >> 16) & 0xFF) * shade), gr = (int) (((color >> 8) & 0xFF) * shade), b = (int) ((color & 0xFF) * shade);
            sparks.add(new Spark(end[0] + (random.nextFloat() - 0.5F) * 5, end[1] + (random.nextFloat() - 0.5F) * 5,
                    (random.nextFloat() - 0.5F) * 0.4F, -0.1F - random.nextFloat() * 0.25F,
                    6 + random.nextInt(6), 0xFF000000 | r << 16 | gr << 8 | b, 1));
        }
    }

    private int tileX(int cell) {
        return leftPos + menu.gridX + (cell % menu.size()) * menu.tile;
    }

    private int tileY(int cell) {
        return topPos + menu.gridY + (cell / menu.size()) * menu.tile;
    }

    private void drawTile(GuiGraphics g, int cell, boolean hovered) {
        int x = tileX(cell), y = tileY(cell), size = menu.tile;
        int type = menu.type(cell);
        boolean locked = type == RelicPuzzle.SOURCE;
        // Sources are fixed in place, so they don't light up under the mouse like a tile that turns
        // Faced with netherite block edge to edge (vanilla's own texture, so a resource pack's shows here too)
        g.blit(NETHERITE, x, y, size, size, 0, 0, 16, 16, 16, 16);
        if (hovered && !locked) g.fill(x, y, x + size, y + size, 0x28FFFFFF);
        // Bolted down: a rivet in each corner
        if (locked) tileSprite(g, FRAME_BOLTS, x, y, size);
        int rotation = shownRotation(cell);
        int cx = x + size / 2, cy = y + size / 2;
        // A turning tile's tubes swing round its middle, from the rotation it had to the next, over its sound
        float turn = turnProgress(cell);
        // A rusty tile that won't budge: out a few degrees the way it was pushed, and grinding back, with a judder
        float jiggle = jiggleProgress(cell);
        boolean rusty = stuck(cell) > 0;
        if (rusty) {
            // Rust over the tile's face
            g.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x40A0522D);
        }
        boolean posed = turn >= 0 || jiggle >= 0;
        if (posed) {
            float angle = turn >= 0 ? turn * 90 * turnDir[cell]
                    : jiggleDir[cell] * JIGGLE_ANGLE * (float) Math.sin(jiggle * Math.PI)
                    + (float) Math.sin(jiggle * 40) * (1 - jiggle) * 1.2F;
            g.pose().pushPose();
            g.pose().translate(cx, cy, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(angle));
            g.pose().translate(-cx, -cy, 0);
        }
        // The tubes: the sheet's frame for this type, drawn facing north and turned a quarter for each rotation (which
        // also swaps which tube of a double bend or a cross lies over)
        int frame = switch (type) {
            case RelicPuzzle.STRAIGHT -> FRAME_STRAIGHT;
            case RelicPuzzle.BEND -> FRAME_BEND;
            case RelicPuzzle.DOUBLE_BEND -> FRAME_DOUBLE_BEND;
            case RelicPuzzle.CROSS -> FRAME_CROSS;
            case RelicPuzzle.SOURCE -> FRAME_SOURCE;
            default -> FRAME_TARGET;
        };
        g.pose().pushPose();
        g.pose().translate(x + size / 2.0F, y + size / 2.0F, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(rotation * 90));
        tileSprite(g, frame, -size / 2.0F, -size / 2.0F, size);
        g.pose().popPose();
        if (rusty) drawRust(g, cell, x, y, size);
        if (posed) g.pose().popPose();
        if (menu.webbed(cell)) drawWeb(g, x, y, size, menu.webLeft(cell));
        if (type == RelicPuzzle.SOURCE) {
            // A slot in the middle for the gem (drawn here rather than in the sheet, so it always fits the gem)
            g.fill(cx - 11, cy - 11, cx + 11, cy + 11, TUBE_EDGE);
            g.fill(cx - 9, cy - 9, cx + 9, cy + 9, 0xFF373737);
            g.fill(cx - 8, cy - 8, cx + 9, cy + 9, 0xFFFFFFFF);
            g.fill(cx - 8, cy - 8, cx + 8, cy + 8, 0xFF8B8B8B);
        }
    }

    /**
     * One frame of the tile sheet, scaled from its {@link #TILE_FRAME} pixels to {@code size} (40 on a common relic,
     * 32 on an epic, 30 on a legendary), its corner at (x, y).
     */
    private static void tileSprite(GuiGraphics g, int frame, float x, float y, int size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        float scale = size / (float) TILE_FRAME;
        g.pose().scale(scale, scale, 1);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(TILES, 0, 0, frame * TILE_FRAME, 0, TILE_FRAME, TILE_FRAME, TILE_FRAME * TILE_FRAMES, TILE_FRAME);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        g.pose().popPose();
    }

    /**
     * Cobwebs across a tile: threads from its middle out to the corners and the middle of each side, strung together by
     * rings (squares turned on their points) further and further out.
     */
    private void drawWeb(GuiGraphics g, int x, int y, int size, float left) {
        int cx = x + size / 2, cy = y + size / 2, half = size / 2 - 1;
        // Burning, it chars and thins: darker and fainter the less of it is left
        int thread = webColor(0xE8E8E8, 0xB0, left), ring = webColor(0xD0D0D0, 0x90, left);
        // The spokes
        for (int i = 1; i <= half; i++) {
            webDot(g, cx + i, cy + i, thread);
            webDot(g, cx - i, cy + i, thread);
            webDot(g, cx + i, cy - i, thread);
            webDot(g, cx - i, cy - i, thread);
            webDot(g, cx + i, cy, thread);
            webDot(g, cx - i, cy, thread);
            webDot(g, cx, cy + i, thread);
            webDot(g, cx, cy - i, thread);
        }
        // The rings, each a diamond round the middle
        for (int r = 5; r < half; r += 5) {
            for (int i = 0; i <= r; i++) {
                webDot(g, cx + i, cy - r + i, ring);
                webDot(g, cx + r - i, cy + i, ring);
                webDot(g, cx - i, cy + r - i, ring);
                webDot(g, cx - r + i, cy - i, ring);
            }
        }
        // A wisp of white fuzz in the middle
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0x70FFFFFF);
    }

    /** A web's grey, charred toward dark brown and faded as it burns ({@code left} from 1 down to 0). */
    private static int webColor(int rgb, int alpha, float left) {
        int charred = 0x3A2A1E;
        int r = (int) (((charred >> 16) & 0xFF) + (((rgb >> 16) & 0xFF) - ((charred >> 16) & 0xFF)) * left);
        int gr = (int) (((charred >> 8) & 0xFF) + (((rgb >> 8) & 0xFF) - ((charred >> 8) & 0xFF)) * left);
        int b = (int) ((charred & 0xFF) + ((rgb & 0xFF) - (charred & 0xFF)) * left);
        int a = (int) (alpha * (0.35F + 0.65F * left));
        return a << 24 | r << 16 | gr << 8 | b;
    }

    private static void webDot(GuiGraphics g, int x, int y, int color) {
        g.fill(x, y, x + 1, y + 1, color);
    }

    /**
     * Fire on each web a beam is burning: flames licking up where the beam meets it and catching across the web, with
     * the crackle of fire now and then.
     */
    private void burnFlames() {
        if (burningWebs.isEmpty() || minecraft == null) {
            crackleIn = 0;
            return;
        }
        var random = minecraft.level != null ? minecraft.level.random : net.minecraft.util.RandomSource.create();
        if (--crackleIn <= 0) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.FIRE_AMBIENT, 0.9F + random.nextFloat() * 0.3F, 0.7F));
            crackleIn = 12 + random.nextInt(8);
        }
        for (var entry : burningWebs.entrySet()) {
            int cell = entry.getKey();
            float[] edge = entry.getValue();
            // Spreading from the beam's end as it burns: the less web left, the further the fire has caught
            float spread = (1 - menu.webLeft(cell)) * menu.tile * 0.8F + 3;
            float cx = menu.gridX + (cell % menu.size()) * menu.tile + menu.tile / 2.0F;
            float cy = menu.gridY + (cell / menu.size()) * menu.tile + menu.tile / 2.0F;
            for (int i = 0; i < 3; i++) {
                // Between the beam's end and the tile's middle, scattered by how far it's caught
                float along = random.nextFloat();
                float fx = edge[0] + (cx - edge[0]) * along * (spread / menu.tile) + (random.nextFloat() - 0.5F) * spread * 0.6F;
                float fy = edge[1] + (cy - edge[1]) * along * (spread / menu.tile) + (random.nextFloat() - 0.5F) * spread * 0.6F;
                int color = switch (random.nextInt(4)) {
                    case 0 -> 0xFFFFE27A;
                    case 1 -> 0xFFFFA02E;
                    case 2 -> 0xFFFF6A1A;
                    default -> 0xFFE0401A;
                };
                sparks.add(new Spark(fx, fy, (random.nextFloat() - 0.5F) * 0.3F, -0.3F - random.nextFloat() * 0.4F,
                        5 + random.nextInt(6), color, random.nextInt(3) == 0 ? 2 : 1));
            }
        }
    }

    /** The cell next to this one on that side (0 north, 1 east, 2 south, 3 west), or -1 past the edge or for none. */
    private int neighbour(int cell, int side) {
        int size = menu.size(), row = cell / size, col = cell % size;
        return switch (side) {
            case 0 -> row > 0 ? cell - size : -1;
            case 1 -> col < size - 1 ? cell + 1 : -1;
            case 2 -> row < size - 1 ? cell + size : -1;
            case 3 -> col > 0 ? cell - 1 : -1;
            default -> -1;
        };
    }

    /** A tile's web burned away by a beam: a sizzle, and embers and ash drifting up off it. */
    private void burnWeb(int cell) {
        if (minecraft == null) return;
        var random = minecraft.level != null ? minecraft.level.random : net.minecraft.util.RandomSource.create();
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.FIRE_EXTINGUISH, 1.6F + random.nextFloat() * 0.3F, 0.35F));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.COBWEB_BREAK, 1.0F, 0.8F));
        float cx = menu.gridX + (cell % menu.size()) * menu.tile + menu.tile / 2.0F;
        float cy = menu.gridY + (cell / menu.size()) * menu.tile + menu.tile / 2.0F;
        for (int i = 0; i < 16; i++) {
            int color = switch (random.nextInt(3)) {
                case 0 -> 0xFFFF9A2E;
                case 1 -> 0xFFFFD86B;
                default -> 0xFFBDBDBD;
            };
            sparks.add(new Spark(cx + (random.nextFloat() - 0.5F) * menu.tile * 0.8F,
                    cy + (random.nextFloat() - 0.5F) * menu.tile * 0.8F,
                    (random.nextFloat() - 0.5F) * 0.8F, -0.2F - random.nextFloat() * 0.6F,
                    10 + random.nextInt(10), color, 1));
        }
    }

    /**
     * Rust crusted over a tile and its tubes: blotches in browns and orange, the same on a tile each time it's drawn
     * (set by its cell), so they sit still and turn with it.
     */
    private void drawRust(GuiGraphics g, int cell, int x, int y, int size) {
        java.util.Random random = new java.util.Random(cell * 341873128712L + 132897987541L);
        int[] colors = {0xC08B4A1E, 0xB0B5652B, 0xA06E3B1A, 0x90C27A3A};
        for (int i = 0; i < size / 2; i++) {
            int bx = x + 2 + random.nextInt(size - 6), by = y + 2 + random.nextInt(size - 6);
            int bw = 1 + random.nextInt(3), bh = 1 + random.nextInt(3);
            g.fill(bx, by, bx + bw, by + bh, colors[random.nextInt(colors.length)]);
        }
    }


    /**
     * The beam across one tile, as the beacon's beam tinted to the gem and flowing the way the beam travels: in
     * from one side to the middle and out the other. A faint wider glow goes under it.
     */
    private void drawBeam(GuiGraphics g, RelicPuzzle.Segment segment, int color) {
        int x = tileX(segment.cell()), y = tileY(segment.cell());
        float r = ((color >> 16) & 0xFF) / 255.0F, gr = ((color >> 8) & 0xFF) / 255.0F, b = (color & 0xFF) / 255.0F;
        // Brightening toward white as the relic is about to crack, its glow stronger
        float whiten = beamBoost * 0.55F;
        r += (1 - r) * whiten;
        gr += (1 - gr) * whiten;
        b += (1 - b) * whiten;
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(r, gr, b, GLOW_ALPHA + 0.4F * beamBoost);
        beamPass(g, segment, x, y, GLOW_WIDTH);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(r, gr, b, 1.0F);
        beamPass(g, segment, x, y, BEAM_WIDTH);
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        // Where it turns, a node shaped like the one where a beam ends against a closed tile, but softer, so the
        // dead ends stand out from it
        if (isTurn(segment) && hiddenUnder(segment) == 0) {
            int cx = x + menu.tile / 2, cy = y + menu.tile / 2;
            // Up to full brightness as the beams swell
            int nodeAlpha = (TURN_NODE_ALPHA >>> 24) + Math.round((0xFF - (TURN_NODE_ALPHA >>> 24)) * beamBoost);
            int coreAlpha = (TURN_NODE_CORE >>> 24) + Math.round((0xFF - (TURN_NODE_CORE >>> 24)) * beamBoost);
            g.fill(cx - 2, cy - 2, cx + 2, cy + 2, nodeAlpha << 24 | (color & 0xFFFFFF));
            g.fill(cx - 1, cy - 1, cx + 1, cy + 1, coreAlpha << 24 | (TURN_NODE_CORE & 0xFFFFFF));
        }
    }

    /** A colour channel heated toward white: {@code heat} of the way from it to full. */
    private static int hot(int channel, float heat) {
        return Math.min(255, Math.round(channel + (255 - channel) * heat));
    }

    /** Two colours mixed half and half, opaque. */
    private static int mix(int a, int b) {
        int r = (((a >> 16) & 0xFF) + ((b >> 16) & 0xFF)) / 2;
        int gr = (((a >> 8) & 0xFF) + ((b >> 8) & 0xFF)) / 2;
        int bl = ((a & 0xFF) + (b & 0xFF)) / 2;
        return 0xFF000000 | r << 16 | gr << 8 | bl;
    }

    /** Whether the beam changes direction in this tile: in one side and out another that isn't across from it. */
    private static boolean isTurn(RelicPuzzle.Segment segment) {
        return segment.in() >= 0 && segment.out() >= 0 && segment.out() != (segment.in() + 2) % 4;
    }

    /**
     * How far either side of the middle a beam is hidden in this tile: through the lower tube of a 4-way crossing or of
     * a double bend, where the upper tube passes over it (0 in any other tube).
     */
    private int hiddenUnder(RelicPuzzle.Segment segment) {
        int side = segment.in() >= 0 ? segment.in() : segment.out();
        if (side < 0) return 0;
        int type = menu.type(segment.cell()), rotation = shownRotation(segment.cell());
        // A crossing's upper tube runs along its rotation's axis; a double bend's upper bend starts at its rotation
        boolean under = type == RelicPuzzle.CROSS ? (side + rotation) % 2 == 1
                : type == RelicPuzzle.DOUBLE_BEND && (side - rotation + 4) % 4 >= 2;
        return under ? Math.round(CROSS_OVER_HALF * menu.tile / (float) TILE_FRAME) : 0;
    }

    private void beamPass(GuiGraphics g, RelicPuzzle.Segment segment, int x, int y, int width) {
        int cx = x + menu.tile / 2;
        int cy = y + menu.tile / 2;
        int in = segment.in(), out = segment.out();
        int hidden = hiddenUnder(segment);
        // Straight through, the two halves meet end to end in the middle, one unbroken beam
        if (in >= 0) beamArm(g, cx, cy, in, width, false, hidden);
        if (out >= 0) beamArm(g, cx, cy, out, width, true, hidden);
        // The joint in the middle, where a turn's two arms meet (not under another tube)
        if (!isTurn(segment) || hidden > 0) return;
        int half = width / 2;
        texturedStrip(g, cx - half, cy - half, width, width, cy - half - beamShift);
    }

    /**
     * The beam between the middle of a tile and one side: {@code outward} if it travels from the middle out that side,
     * otherwise in from it. The texture scrolls the way it travels. The {@code hidden} pixels nearest the middle aren't
     * drawn (under a crossing's upper tube).
     */
    private void beamArm(GuiGraphics g, int cx, int cy, int side, int width, boolean outward, int hidden) {
        int half = width / 2;
        int reach = menu.tile / 2;
        int length = reach - hidden;
        if (length <= 0) return;
        // +1 if the beam travels toward larger x or y here
        int dir = (side == 1 || side == 2) == outward ? 1 : -1;
        if (side % 2 == 0) {
            int top = side == 0 ? cy - reach : cy + hidden;
            texturedStrip(g, cx - half, top, width, length, top - dir * beamShift);
        } else {
            int left = side == 3 ? cx - reach : cx + hidden;
            // Drawn as a vertical strip turned a quarter, so the texture runs along it
            g.pose().pushPose();
            g.pose().translate(left, cy - half + width, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-90));
            texturedStrip(g, 0, 0, width, length, left - dir * beamShift);
            g.pose().popPose();
        }
    }

    /**
     * A strip of the beacon beam texture, its full width squeezed into {@code width} and one texture pixel per screen
     * pixel along its length, starting {@code v} pixels into the (repeating) texture.
     */
    private static void texturedStrip(GuiGraphics g, int x, int y, int width, int length, float v) {
        int start = Math.floorMod((int) Math.floor(v), 256);
        int drawn = 0;
        // The texture is 256 tall; a strip that runs past its end carries on from the top
        while (drawn < length) {
            int part = Math.min(length - drawn, 256 - start);
            g.blit(BEAM, x, y + drawn, width, part, 0, start, 16, part, 16, 256);
            drawn += part;
            start = 0;
        }
    }

    /** The cell under the mouse, or -1. */
    private int cellAt(double mouseX, double mouseY) {
        int x = (int) Math.floor(mouseX) - leftPos - menu.gridX;
        int y = (int) Math.floor(mouseY) - topPos - menu.gridY;
        int size = menu.tile * menu.size();
        if (x < 0 || y < 0 || x >= size || y >= size) return -1;
        return (y / menu.tile) * menu.size() + x / menu.tile;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int cell = cellAt(mouseX, mouseY);
        // Nothing turns once the relic has cracked
        if (menu.cracked() && cell >= 0) return true;
        // A click on a source's gem slot is for the slot, not for turning the source
        boolean onSlot = hoveredSlot != null && hoveredSlot.index < menu.beams();
        // Sources are locked, so clicking one does nothing
        // Right click turns a tile clockwise, left click anticlockwise
        if ((button == 0 || button == 1) && cell >= 0 && !onSlot && menu.type(cell) != RelicPuzzle.SOURCE && minecraft != null && minecraft.gameMode != null
                && menu.getCarried().isEmpty()) {
            // A tile already turning (or shifting against its rust) finishes first
            if (turnProgress(cell) >= 0 || jiggleProgress(cell) >= 0) return true;
            int from = shownRotation(cell);
            int dir = button == 1 ? 1 : -1;
            if (menu.webbed(cell)) {
                // Held fast by the web: it gives a little, and stays put
                var random = minecraft.level != null ? minecraft.level.random : net.minecraft.util.RandomSource.create();
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.COBWEB_HIT,
                        0.9F + random.nextFloat() * 0.2F, 0.7F));
                return true;
            }
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, dir == 1 ? cell : menu.cells() + cell);
            int stuckLeft = stuck(cell);
            if (stuckLeft > 0) {
                // Rusted in: it shifts a little the way it was pushed and grinds back, with a short scrape of stone
                localStuck[cell] = stuckLeft - 1;
                jiggleDir[cell] = dir;
                jiggleStart[cell] = net.minecraft.Util.getMillis();
                var random = minecraft.level != null ? minecraft.level.random : net.minecraft.util.RandomSource.create();
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BRUSH_GRAVEL,
                        0.6F + random.nextFloat() * 0.15F, 0.8F));
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_HIT, 0.7F, 0.5F));
                if (stuckLeft == 1) {
                    // Worked free: the rust flakes off, and it turns like any other tile from now on
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_BREAK, 1.3F, 0.5F));
                    shedRust(cell, random);
                }
                return true;
            }
            // One of the grindstone's sounds; every turn takes half a second
            int variant = minecraft.level != null ? minecraft.level.random.nextInt(3) : 0;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(FunkysEnchants.RELIC_TURN_SOUNDS.get(variant).get(), 1.0F));
            turnFrom[cell] = from;
            turnDir[cell] = dir;
            turnLength[cell] = TURN_LENGTH;
            turnStart[cell] = net.minecraft.Util.getMillis();
            lastTurned = cell;
            syncUntil[cell] = turnStart[cell] + turnLength[cell] + SYNC_GRACE;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
