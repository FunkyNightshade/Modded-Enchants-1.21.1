package net.funky_nightshade.funkysenchants.gui;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/**
 * The card shown when right-clicking a mod. The card itself is drawn by {@link ModCardRenderer}.
 * <p>
 * A tainted mod's card, the first time it's revealed, comes out with the Ender Dragon's roar: it spins out flat from a
 * speck in the middle of the screen, throwing off sparks, growing a little bigger than it ends up as it slows to
 * upright, and with no pause slams down into place, spraying sparks and shaking.
 */
public class ModScreen extends AbstractContainerScreen<ModMenu> {
    private static final int W = ModCardRenderer.WIDTH, H = ModCardRenderer.HEIGHT;

    // The reveal, in ticks: spinning out as the roar starts, slamming down well inside it, then shaking
    private static final int SPIN_TICKS = 22, SLAM_TICKS = 2, SHAKE_TICKS = 4;
    private static final int LANDED_AT = SPIN_TICKS + SLAM_TICKS;
    private static final int DONE_AT = LANDED_AT + SHAKE_TICKS;
    /** Whole turns it spins coming out, slowing to a stop upright. */
    private static final float SPIN_TURNS = 4.0F;
    /** Its size as it starts out, a speck, and at the end of the spin, the top of the slam. */
    private static final float START_SCALE = 0.03F, PEAK_SCALE = 1.2F;
    /** How far the card shakes as it lands, easing off to nothing. */
    private static final float SHAKE_PX = 3.0F;
    /** Sparks off its edges each tick while it spins, and all at once when it lands. */
    private static final int TRAIL_SPARKS = 3, BURST_SPARKS = 70;
    /** How much of the spinning card's own speed its sparks are flung off with, and the most (px a tick). */
    private static final float FLING = 0.6F, MAX_FLING = 4.0F;
    private static final float ROAR_VOLUME = 0.8F, SLAM_VOLUME = 0.8F;
    /** The tainted card's purples and end stone. */
    private static final int[] SPARK_COLORS = {0xFF55FF, 0xBE78BE, 0x9C649C, 0xF6FABD, 0xDEE6A4};

    private final ModCard card;
    private final boolean revealing;
    private int revealTicks;
    private float shakeX, shakeY;
    private final List<Spark> sparks = new ArrayList<>();
    private final RandomSource random = RandomSource.create();

    public ModScreen(ModMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = W;
        this.imageHeight = H;
        this.card = new ModCard(title, menu.art(), menu.level(), menu.maxLevel(), menu.drain(),
                menu.settings().cardDescription(menu.settings().description()), menu.settings().overlays(),
                menu.cardLines(), menu.targetKey());
        this.revealing = menu.reveal();
    }

    @Override
    protected void init() {
        super.init();
        // Once, as the card starts to come out (init runs again if the window is resized)
        if (revealing && revealTicks == 0) playSound(SoundEvents.ENDER_DRAGON_GROWL, 1.0F, ROAR_VOLUME);
    }

    /** How the card is scaled, and turned (radians, flat in the screen), {@code t} ticks into the reveal. */
    private record CardPose(float scale, float angle) {}

    private static CardPose poseAt(float t) {
        if (t < SPIN_TICKS) {
            // All through the roar: spinning out from nothing very fast, slowing to a stop upright at full size just as
            // the roar ends, ready to slam. The turning eases off harder (cubic) than the growth (quadratic), so it whips
            // round at the start and creeps the last little way
            float left = 1.0F - t / SPIN_TICKS;
            float grown = 1.0F - left * left;
            float turned = 1.0F - left * left * left;
            return new CardPose(Mth.lerp(grown, START_SCALE, PEAK_SCALE), -SPIN_TURNS * Mth.TWO_PI * (1.0F - turned));
        }
        if (t < LANDED_AT) {
            // From a standstill at the top, gathering speed as it comes down
            float p = (t - SPIN_TICKS) / SLAM_TICKS;
            return new CardPose(Mth.lerp(p * p, PEAK_SCALE, 1.0F), 0.0F);
        }
        return new CardPose(1.0F, 0.0F);
    }

    /** The card's middle on screen. */
    private float centerX() {
        return leftPos + W / 2.0F;
    }

    private float centerY() {
        return topPos + H / 2.0F;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        sparks.removeIf(Spark::tick);
        if (!revealing || revealTicks >= DONE_AT) return;
        revealTicks++;
        if (revealTicks <= SPIN_TICKS) trail();
        if (revealTicks == LANDED_AT) {
            burst();
            playSound(SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, SLAM_VOLUME);
        }
        if (revealTicks >= LANDED_AT && revealTicks < DONE_AT) {
            float amount = SHAKE_PX * (1.0F - (float) (revealTicks - LANDED_AT) / SHAKE_TICKS);
            shakeX = (random.nextFloat() * 2.0F - 1.0F) * amount;
            shakeY = (random.nextFloat() * 2.0F - 1.0F) * amount;
        } else {
            shakeX = shakeY = 0.0F;
        }
    }

    /** A sound only this player hears, as the game's own menu sounds are. */
    private static void playSound(SoundEvent sound, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    /** Sparks flung off the spinning card's edges: out from it, and along the way its edge is moving. */
    private void trail() {
        CardPose now = poseAt(revealTicks);
        float spin = now.angle() - poseAt(revealTicks - 1).angle();
        float cos = Mth.cos(now.angle()), sin = Mth.sin(now.angle());
        for (int i = 0; i < TRAIL_SPARKS; i++) {
            float[] edge = randomEdge();
            // The point on the card, and the way out, turned as the card is
            float px = edge[0] * W / 2.0F * now.scale(), py = edge[1] * H / 2.0F * now.scale();
            float rx = px * cos - py * sin, ry = px * sin + py * cos;
            float ox = edge[2] * cos - edge[3] * sin, oy = edge[2] * sin + edge[3] * cos;
            float speed = 0.6F + random.nextFloat() * 1.0F;
            // Flung along the way the edge is moving, but no faster than MAX_FLING, or a fast spin would throw them
            // clean off the screen
            float fx = -ry * spin * FLING, fy = rx * spin * FLING;
            float fling = Mth.sqrt(fx * fx + fy * fy);
            if (fling > MAX_FLING) {
                fx *= MAX_FLING / fling;
                fy *= MAX_FLING / fling;
            }
            sparks.add(new Spark(centerX() + rx, centerY() + ry, ox * speed + fx, oy * speed + fy, 0.88F,
                    10 + random.nextInt(9), 1 + random.nextInt(2), randomColor(), false));
        }
    }

    /** The slam: sparks spray out all round the card's edges. */
    private void burst() {
        for (int i = 0; i < BURST_SPARKS; i++) {
            float[] edge = randomEdge();
            float speed = 2.5F + random.nextFloat() * 3.5F;
            sparks.add(new Spark(centerX() + edge[0] * W / 2.0F, centerY() + edge[1] * H / 2.0F,
                    edge[2] * speed, edge[3] * speed, 0.82F,
                    10 + random.nextInt(11), 2 + random.nextInt(2), randomColor(), true));
        }
    }

    /**
     * A random point on the card's edge, as {x, y} from -1 to 1 across and down it, then the way straight out from the
     * card's middle through it, {dx, dy}, a little scattered.
     */
    private float[] randomEdge() {
        float along = random.nextFloat() * 2.0F - 1.0F;
        float ex, ey;
        // Long sides come up as often as they are long
        if (random.nextFloat() < (float) H / (W + H)) {
            ex = random.nextBoolean() ? 1.0F : -1.0F;
            ey = along;
        } else {
            ex = along;
            ey = random.nextBoolean() ? 1.0F : -1.0F;
        }
        float dx = ex * W + (random.nextFloat() - 0.5F) * 40.0F;
        float dy = ey * H + (random.nextFloat() - 0.5F) * 40.0F;
        float length = Mth.sqrt(dx * dx + dy * dy);
        return new float[] {ex, ey, dx / length, dy / length};
    }

    private int randomColor() {
        return SPARK_COLORS[random.nextInt(SPARK_COLORS.length)];
    }

    @Override
    protected void renderBg(GuiGraphics g, float frameDelta, int mouseX, int mouseY) {
        // What a screen is handed is the time since the last frame, not how far into this tick it is, which moving
        // things need to move smoothly between ticks
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        // The trail goes behind the card, the slam's spray over it
        renderSparks(g, partialTick, false);
        if (!revealing || revealTicks >= DONE_AT) {
            ModCardRenderer.render(g, font, card, leftPos, topPos);
        } else {
            CardPose pose = poseAt(revealTicks + partialTick);
            if (pose.scale() > 0.0F) {
                g.pose().pushPose();
                g.pose().translate(centerX() + shakeX, centerY() + shakeY, 0.0F);
                g.pose().mulPose(Axis.ZP.rotation(pose.angle()));
                g.pose().scale(pose.scale(), pose.scale(), 1.0F);
                ModCardRenderer.render(g, font, card, -W / 2, -H / 2);
                g.pose().popPose();
            }
        }
        renderSparks(g, partialTick, true);
    }

    private void renderSparks(GuiGraphics g, float partialTick, boolean front) {
        for (Spark spark : sparks) {
            if (spark.front != front) continue;
            float life = (spark.age + partialTick) / spark.life;
            int alpha = (int) (255.0F * Mth.clamp(1.0F - life, 0.0F, 1.0F));
            if (alpha <= 0) continue;
            float x = Mth.lerp(partialTick, spark.xo, spark.x);
            float y = Mth.lerp(partialTick, spark.yo, spark.y);
            g.pose().pushPose();
            g.pose().translate(x - spark.size / 2.0F, y - spark.size / 2.0F, 0.0F);
            g.fill(0, 0, spark.size, spark.size, alpha << 24 | spark.color);
            g.pose().popPose();
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Everything is on the card
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    /** A spark: flies out, slowing, and fades. */
    private static final class Spark {
        float x, y, xo, yo, vx, vy;
        final float drag;
        final int life, size, color;
        final boolean front;
        int age;

        Spark(float x, float y, float vx, float vy, float drag, int life, int size, int color, boolean front) {
            this.x = this.xo = x;
            this.y = this.yo = y;
            this.vx = vx;
            this.vy = vy;
            this.drag = drag;
            this.life = life;
            this.size = size;
            this.color = color;
            this.front = front;
        }

        /** Moves it on a tick; true once it's gone. */
        boolean tick() {
            xo = x;
            yo = y;
            x += vx;
            y += vy;
            vx *= drag;
            vy *= drag;
            return ++age >= life;
        }
    }
}
