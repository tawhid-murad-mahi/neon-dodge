package com.neondodge.game;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

public class GameView extends View {
    private static final int READY = 0, PLAYING = 1, PAUSED = 2, OVER = 3;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final ArrayList<Obstacle> obstacles = new ArrayList<>();
    private final ArrayList<Star> stars = new ArrayList<>();
    private final ArrayList<Particle> particles = new ArrayList<>();
    private final SharedPreferences prefs;

    private int state = READY;
    private int score, best, lives, combo;
    private float shipX, shipY, targetX, targetY, shipRadius;
    private float spawnTimer, shieldTimer, elapsed, shake, flash, bannerTime;
    private boolean shieldActive, pointerDown;
    private String banner = "";
    private long lastTime;
    private final RectF pauseRect = new RectF();

    private static class Obstacle {
        float x, y, r, speed, rot, spin;
        boolean pickup;
        int sides;
    }

    private static class Star {
        float x, y, size, speed;
    }

    private static class Particle {
        float x, y, vx, vy, life, max, size;
        int color;
    }

    public GameView(Context context) {
        super(context);
        setFocusable(true);
        prefs = context.getSharedPreferences("neon_dodge", Context.MODE_PRIVATE);
        best = prefs.getInt("best", 0);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        resetWorld();
        lastTime = SystemClock.uptimeMillis();
    }

    private void resetWorld() {
        obstacles.clear();
        particles.clear();
        stars.clear();
        for (int i = 0; i < 75; i++) {
            Star s = new Star();
            s.x = random.nextFloat() * Math.max(1, getWidth());
            s.y = random.nextFloat() * Math.max(1, getHeight());
            s.size = 1 + random.nextFloat() * 2.5f;
            s.speed = 25 + random.nextFloat() * 80;
            stars.add(s);
        }
        shipRadius = 28;
        shipX = targetX = getWidth() / 2f;
        shipY = targetY = getHeight() * 0.8f;
        lives = 3;
        score = combo = 0;
        elapsed = spawnTimer = shieldTimer = 0;
        shieldActive = false;
        bannerTime = 0;
    }

    private void startGame() {
        resetWorld();
        state = PLAYING;
        banner = "DODGE THE NEON";
        bannerTime = 1.6f;
        invalidate();
    }

    public void pauseGame() {
        if (state == PLAYING) state = PAUSED;
        lastTime = SystemClock.uptimeMillis();
        invalidate();
    }

    public void resumeLoop() { lastTime = SystemClock.uptimeMillis(); invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (oldw == 0) { shipX = targetX = w / 2f; shipY = targetY = h * 0.8f; }
        shipX = Math.min(w, shipX); shipY = Math.min(h, shipY);
        for (Star s : stars) { s.x = random.nextFloat() * w; s.y = random.nextFloat() * h; }
    }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            pointerDown = true;
            if (state == READY || state == OVER) {
                if (state == OVER && y < getHeight() * 0.45f) return true;
                startGame();
            } else if (state == PAUSED) {
                state = PLAYING; lastTime = SystemClock.uptimeMillis();
            } else if (state == PLAYING) {
                float d = dp(56);
                pauseRect.set(getWidth() - d * 1.6f, dp(30), getWidth() - dp(20), dp(30) + d);
                if (pauseRect.contains(x, y)) { state = PAUSED; pointerDown = false; invalidate(); return true; }
            }
            targetX = x; targetY = Math.max(dp(140), Math.min(getHeight() - dp(70), y));
            invalidate();
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pointerDown && state == PLAYING) {
            targetX = x;
            targetY = Math.max(dp(140), Math.min(getHeight() - dp(65), y));
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            pointerDown = false;
        }
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.035f, (now - lastTime) / 1000f);
        lastTime = now;
        if (state == PLAYING) update(dt);
        else updateAmbient(dt);
        drawScene(canvas);
        if (state != PLAYING) drawOverlay(canvas);
        postInvalidateOnAnimation();
    }

    private void updateAmbient(float dt) {
        for (Star s : stars) {
            s.y += s.speed * 0.45f * dt;
            if (s.y > getHeight()) { s.y = -5; s.x = random.nextFloat() * getWidth(); }
        }
        updateParticles(dt);
        flash = Math.max(0, flash - dt * 2);
    }

    private void update(float dt) {
        elapsed += dt;
        score += (int)(dt * 20);
        float difficulty = 1f + Math.min(2.2f, elapsed / 45f);
        for (Star s : stars) {
            s.y += s.speed * difficulty * dt;
            if (s.y > getHeight()) { s.y = -5; s.x = random.nextFloat() * getWidth(); }
        }
        float follow = 1f - (float)Math.exp(-dt * 18f);
        shipX += (targetX - shipX) * follow;
        shipY += (targetY - shipY) * follow;
        shipX = Math.max(shipRadius + 10, Math.min(getWidth() - shipRadius - 10, shipX));
        shipY = Math.max(dp(115), Math.min(getHeight() - dp(65), shipY));

        spawnTimer -= dt;
        if (spawnTimer <= 0) {
            spawnObstacle(false);
            spawnTimer = Math.max(0.22f, 0.72f / difficulty) * (0.8f + random.nextFloat() * 0.45f);
        }
        shieldTimer += dt;
        if (shieldTimer > 16f) { shieldTimer = 0; spawnObstacle(true); }

        Iterator<Obstacle> it = obstacles.iterator();
        while (it.hasNext()) {
            Obstacle o = it.next();
            o.y += o.speed * dt;
            o.rot += o.spin * dt;
            if (o.y - o.r > getHeight()) {
                it.remove();
                if (!o.pickup) { combo = Math.min(combo + 1, 99); score += 10 + Math.min(30, combo); }
                continue;
            }
            float dx = o.x - shipX, dy = o.y - shipY;
            float hitDistance = o.pickup ? (o.r + shipRadius + 6) : (o.r * 0.78f + shipRadius * 0.78f);
            if (dx * dx + dy * dy < hitDistance * hitDistance) {
                it.remove();
                if (o.pickup) {
                    shieldActive = true;
                    score += 50;
                    banner = "SHIELD ONLINE";
                    bannerTime = 1.4f;
                    burst(o.x, o.y, 0xFF38F2FF, 26);
                } else if (shieldActive) {
                    shieldActive = false;
                    shake = 0.25f;
                    burst(o.x, o.y, 0xFF38F2FF, 35);
                } else {
                    lives--;
                    combo = 0;
                    flash = 0.8f;
                    shake = 0.35f;
                    burst(o.x, o.y, 0xFFFF3D9A, 40);
                    if (lives <= 0) gameOver();
                }
            }
        }
        updateParticles(dt);
        shake = Math.max(0, shake - dt);
        flash = Math.max(0, flash - dt * 2.4f);
        bannerTime = Math.max(0, bannerTime - dt);
    }

    private void spawnObstacle(boolean pickup) {
        Obstacle o = new Obstacle();
        o.r = pickup ? dp(18) : dp(17 + random.nextFloat() * 17);
        o.x = o.r + random.nextFloat() * Math.max(1, getWidth() - 2 * o.r);
        o.y = -o.r * 2;
        o.speed = dp(190 + random.nextFloat() * 120 + Math.min(260, elapsed * 4));
        o.spin = (random.nextFloat() - 0.5f) * 4f;
        o.rot = random.nextFloat() * 6.28f;
        o.pickup = pickup;
        o.sides = random.nextBoolean() ? 6 : 4;
        obstacles.add(o);
    }

    private void burst(float x, float y, int color, int count) {
        for (int i = 0; i < count; i++) {
            Particle q = new Particle();
            double a = random.nextFloat() * Math.PI * 2;
            float speed = dp(50 + random.nextFloat() * 220);
            q.x = x; q.y = y; q.vx = (float)Math.cos(a) * speed; q.vy = (float)Math.sin(a) * speed;
            q.life = q.max = 0.35f + random.nextFloat() * 0.45f;
            q.size = dp(2 + random.nextFloat() * 4);
            q.color = color;
            particles.add(q);
        }
    }

    private void updateParticles(float dt) {
        Iterator<Particle> it = particles.iterator();
        while (it.hasNext()) {
            Particle q = it.next(); q.life -= dt;
            if (q.life <= 0) { it.remove(); continue; }
            q.x += q.vx * dt; q.y += q.vy * dt; q.vx *= 0.97f; q.vy *= 0.97f;
        }
    }

    private void gameOver() {
        state = OVER;
        if (score > best) { best = score; prefs.edit().putInt("best", best).apply(); }
        bannerTime = 0;
    }

    private void drawScene(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF070B24, 0xFF11103A, 0xFF080B24}, null, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL); c.drawRect(0, 0, w, h, p); p.setShader(null);
        for (Star s : stars) { p.setColor(0x99B8F6FF); c.drawCircle(s.x, s.y, s.size, p); }
        p.setStrokeWidth(dp(1)); p.setColor(0x1838F2FF);
        float offset = (elapsed * 90) % dp(65);
        for (float y = offset; y < h; y += dp(65)) c.drawLine(0, y, w, y, p);

        c.save();
        if (shake > 0) c.translate((random.nextFloat() - 0.5f) * dp(12), (random.nextFloat() - 0.5f) * dp(12));
        for (Obstacle o : obstacles) drawObstacle(c, o);
        for (Particle q : particles) {
            p.setColor(q.color); p.setAlpha((int)(255 * q.life / q.max));
            c.drawCircle(q.x, q.y, q.size * (q.life / q.max + 0.3f), p);
        }
        p.setAlpha(255);
        drawShip(c);
        c.restore();

        p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.LEFT); p.setTextSize(dp(28)); p.setFakeBoldText(true);
        c.drawText(String.format("%06d", score), dp(24), dp(54), p);
        p.setTextSize(dp(11)); p.setColor(0xFF8FA5D8);
        c.drawText("SCORE  •  BEST " + best, dp(25), dp(73), p);
        p.setFakeBoldText(false);
        for (int i = 0; i < 3; i++) drawHeart(c, dp(29 + i * 24), dp(97), i < lives ? 0xFFFF3D9A : 0x334C557A);

        float d = dp(56);
        pauseRect.set(w - d * 1.6f, dp(30), w - dp(20), dp(30) + d);
        p.setColor(0x5538F2FF); c.drawRoundRect(pauseRect, dp(14), dp(14), p);
        p.setColor(0xFF38F2FF);
        float cx = pauseRect.centerX(), cy = pauseRect.centerY();
        c.drawRect(cx - dp(8), cy - dp(9), cx - dp(3), cy + dp(9), p);
        c.drawRect(cx + dp(3), cy - dp(9), cx + dp(8), cy + dp(9), p);

        if (shieldActive) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2)); p.setColor(0xAA38F2FF);
            c.drawCircle(shipX, shipY, shipRadius + dp(11), p); p.setStyle(Paint.Style.FILL);
        }
        if (bannerTime > 0 && state == PLAYING) {
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(dp(16)); p.setFakeBoldText(true);
            p.setColor(0xFF38F2FF); c.drawText(banner, w / 2f, dp(145), p); p.setFakeBoldText(false);
        }
        if (flash > 0) { p.setColor(0xFFFF3D9A); p.setAlpha((int)(flash * 100)); c.drawRect(0, 0, w, h, p); p.setAlpha(255); }
    }

    private void drawHeart(Canvas c, float x, float y, int color) {
        p.setColor(color); Path path = new Path();
        path.moveTo(x, y + dp(5)); path.cubicTo(x - dp(13), y - dp(4), x - dp(7), y - dp(12), x, y - dp(6));
        path.cubicTo(x + dp(7), y - dp(12), x + dp(13), y - dp(4), x, y + dp(5)); c.drawPath(path, p);
    }

    private void drawShip(Canvas c) {
        c.save(); c.translate(shipX, shipY);
        p.setColor(0x44FF3D9A); Path flame = new Path();
        flame.moveTo(-dp(7), dp(18)); flame.lineTo(0, dp(34 + random.nextFloat() * 9)); flame.lineTo(dp(7), dp(18)); flame.close();
        c.drawPath(flame, p);
        p.setColor(0x4438F2FF); c.drawCircle(0, 0, shipRadius * 1.4f, p);
        p.setColor(0xFF38F2FF); Path body = new Path();
        body.moveTo(0, -shipRadius); body.lineTo(shipRadius * 0.9f, shipRadius * 0.75f);
        body.lineTo(0, shipRadius * 0.42f); body.lineTo(-shipRadius * 0.9f, shipRadius * 0.75f); body.close(); c.drawPath(body, p);
        p.setColor(0xFFFFFFFF); Path core = new Path();
        core.moveTo(0, -shipRadius * 0.55f); core.lineTo(shipRadius * 0.25f, shipRadius * 0.2f);
        core.lineTo(-shipRadius * 0.25f, shipRadius * 0.2f); core.close(); c.drawPath(core, p);
        c.restore();
    }

    private void drawObstacle(Canvas c, Obstacle o) {
        c.save(); c.translate(o.x, o.y); c.rotate(o.rot);
        if (o.pickup) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(3)); p.setColor(0xFF38F2FF);
            c.drawCircle(0, 0, o.r, p); c.drawLine(-o.r * 0.45f, 0, o.r * 0.45f, 0, p);
            c.drawLine(0, -o.r * 0.45f, 0, o.r * 0.45f, p); p.setStyle(Paint.Style.FILL);
        } else {
            Path path = new Path();
            for (int i = 0; i < o.sides; i++) {
                double a = Math.PI * 2 * i / o.sides - Math.PI / 2;
                float x = (float)Math.cos(a) * o.r, y = (float)Math.sin(a) * o.r;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close(); p.setColor(0xAAFF3D9A); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2)); p.setColor(0xFFFF80BE);
            c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF5E164A); c.drawCircle(0, 0, o.r * 0.28f, p);
        }
        c.restore();
    }

    private void drawOverlay(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setColor(0xB9080B24); p.setStyle(Paint.Style.FILL); c.drawRect(0, 0, w, h, p);
        p.setTextAlign(Paint.Align.CENTER);
        if (state == READY) {
            p.setColor(0xFF38F2FF); p.setTextSize(dp(44)); p.setFakeBoldText(true);
            c.drawText("NEON", w / 2f, h * 0.30f, p);
            p.setColor(0xFFFF3D9A); c.drawText("DODGE", w / 2f, h * 0.30f + dp(48), p);
            p.setFakeBoldText(false); p.setColor(0xFFB8C4EC); p.setTextSize(dp(16));
            c.drawText("Survive the geometric storm", w / 2f, h * 0.30f + dp(86), p);
            drawButton(c, h * 0.57f, "PLAY");
            p.setColor(0xFF8FA5D8); p.setTextSize(dp(14));
            c.drawText("Drag anywhere to steer", w / 2f, h * 0.66f, p);
            c.drawText("Dodge pink • Catch cyan shields", w / 2f, h * 0.66f + dp(25), p);
            if (best > 0) { p.setColor(0xFF38F2FF); c.drawText("HIGH SCORE  " + best, w / 2f, h * 0.78f, p); }
        } else if (state == PAUSED) {
            p.setColor(Color.WHITE); p.setFakeBoldText(true); p.setTextSize(dp(38)); c.drawText("PAUSED", w / 2f, h * 0.40f, p);
            p.setFakeBoldText(false); drawButton(c, h * 0.53f, "RESUME");
            p.setColor(0xFFB8C4EC); p.setTextSize(dp(14)); c.drawText("Tap anywhere to continue", w / 2f, h * 0.62f, p);
        } else if (state == OVER) {
            p.setColor(0xFFFF3D9A); p.setFakeBoldText(true); p.setTextSize(dp(42)); c.drawText("GAME OVER", w / 2f, h * 0.34f, p);
            p.setFakeBoldText(false); p.setColor(0xFFB8C4EC); p.setTextSize(dp(15)); c.drawText("FINAL SCORE", w / 2f, h * 0.40f, p);
            p.setColor(Color.WHITE); p.setFakeBoldText(true); p.setTextSize(dp(50)); c.drawText(String.valueOf(score), w / 2f, h * 0.47f, p);
            p.setFakeBoldText(false); p.setColor(0xFF38F2FF); p.setTextSize(dp(15));
            c.drawText(score >= best && score > 0 ? "NEW HIGH SCORE!" : "BEST  " + best, w / 2f, h * 0.515f, p);
            drawButton(c, h * 0.62f, "PLAY AGAIN");
            p.setColor(0xFFB8C4EC); p.setTextSize(dp(14)); c.drawText("Tap to try again", w / 2f, h * 0.71f, p);
        }
    }

    private void drawButton(Canvas c, float centerY, String label) {
        float w = Math.min(getWidth() - dp(80), dp(290)), h = dp(66);
        RectF r = new RectF(getWidth()/2f - w/2, centerY - h/2, getWidth()/2f + w/2, centerY + h/2);
        p.setShader(new LinearGradient(r.left, 0, r.right, 0, 0xFF38F2FF, 0xFFFF3D9A, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, dp(32), dp(32), p); p.setShader(null);
        p.setColor(0xFF080B24); p.setFakeBoldText(true); p.setTextSize(dp(20)); p.setTextAlign(Paint.Align.CENTER);
        c.drawText(label, getWidth()/2f, centerY + dp(7), p); p.setFakeBoldText(false);
    }
}
